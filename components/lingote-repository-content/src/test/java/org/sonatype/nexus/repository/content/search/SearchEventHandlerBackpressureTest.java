/*
 * Sonatype Nexus (TM) Open Source Version
 * Copyright (c) 2008-present Sonatype, Inc.
 * All rights reserved. Includes the third-party code listed at http://links.sonatype.com/products/nexus/oss/attributions.
 *
 * This program and the accompanying materials are made available under the terms of the Eclipse Public License Version 1.0,
 * which accompanies this distribution and is available at http://www.eclipse.org/legal/epl-v10.html.
 *
 * Sonatype Nexus (TM) Professional Version is available from Sonatype, Inc. "Sonatype" and "Sonatype Nexus" are trademarks
 * of Sonatype, Inc. Apache Maven is a trademark of the Apache Software Foundation. M2eclipse is a trademark of the
 * Eclipse Foundation. All other trademarks are the property of their respective owners.
 */
package org.sonatype.nexus.repository.content.search;

import java.util.Collection;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.sonatype.goodies.testsupport.TestSupport;
import org.sonatype.nexus.common.entity.EntityId;
import org.sonatype.nexus.common.scheduling.PeriodicJobService;
import org.sonatype.nexus.common.scheduling.PeriodicJobService.PeriodicJob;
import org.sonatype.nexus.repository.Repository;
import org.sonatype.nexus.repository.manager.RepositoryManager;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.Mock;

import static java.util.Optional.of;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.lessThanOrEqualTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;
import static org.sonatype.nexus.repository.content.store.InternalIds.toExternalId;

/**
 * Backpressure contract of {@link SearchEventHandler}: the flush executor backlog is bounded and saturation
 * never loses pending index/purge requests nor throws into the event-publishing thread.
 */
public class SearchEventHandlerBackpressureTest
    extends TestSupport
{
  private static final int EVENTS = 20;

  @Mock
  private RepositoryManager repositoryManager;

  @Mock
  private PeriodicJobService periodicJobService;

  @Mock
  private PeriodicJob periodicJob;

  @Mock
  private Repository repository;

  @Mock
  private SearchFacet searchFacet;

  private final Set<EntityId> indexed = ConcurrentHashMap.newKeySet();

  private final Set<EntityId> purged = ConcurrentHashMap.newKeySet();

  private final CountDownLatch release = new CountDownLatch(1);

  private final AtomicBoolean firstCall = new AtomicBoolean(true);

  private SearchEventHandler underTest;

  @Before
  public void setUp() {
    when(periodicJobService.schedule(any(), anyInt())).thenReturn(periodicJob);
    when(repository.getName()).thenReturn("repo");
    when(repositoryManager.get(anyString())).thenReturn(repository);
    when(repository.optionalFacet(SearchFacet.class)).thenReturn(of(searchFacet));
    doAnswer(i -> record(indexed, i.getArgument(0))).when(searchFacet).index(any());
    doAnswer(i -> record(purged, i.getArgument(0))).when(searchFacet).purge(any());
  }

  @After
  public void tearDown() throws Exception {
    release.countDown();
    if (underTest != null) { // only assigned by handler(), which starts it
      underTest.stop();
    }
  }

  /** Blocks the first delivery so the single worker stays busy and later triggers must queue or be rejected. */
  private Object record(final Set<EntityId> sink, final Collection<EntityId> ids) throws InterruptedException {
    if (firstCall.getAndSet(false)) {
      release.await(10, TimeUnit.SECONDS);
    }
    sink.addAll(ids);
    return null;
  }

  private SearchEventHandler handler(final int flushOnCount, final int queueCapacity) throws Exception {
    underTest = new SearchEventHandler(repositoryManager, periodicJobService, flushOnCount, 1, true, 1, queueCapacity)
    {
    };
    underTest.start();
    return underTest;
  }

  private static Set<EntityId> ids(final int count) {
    Set<EntityId> ids = ConcurrentHashMap.newKeySet();
    for (int i = 1; i <= count; i++) {
      ids.add(toExternalId(i));
    }
    return ids;
  }

  private void drain(final SearchEventHandler handler) throws InterruptedException {
    release.countDown();
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
    while ((!handler.isCalmPeriod() || handler.pendingRequestCount() > 0) && System.nanoTime() < deadline) {
      handler.pollSearchUpdateRequest(); // the periodic job's work, invoked directly
      Thread.sleep(10);
    }
  }

  @Test
  public void indexBacklogIsBoundedAndNoRequestIsLost() throws Exception {
    SearchEventHandler handler = handler(2, 1);

    for (int i = 1; i <= EVENTS; i++) {
      handler.requestIndex("maven2", i, repository);
      assertThat(handler.searchEventQueue(), lessThanOrEqualTo(1));
    }
    assertThat(handler.rejectedFlushCount(), greaterThan(0L));

    drain(handler);

    assertThat(indexed, is(ids(EVENTS)));
    assertThat(handler.pendingRequestCount(), is(0));
  }

  @Test
  public void purgeBacklogIsBoundedAndNoRequestIsLost() throws Exception {
    SearchEventHandler handler = handler(100, 1);

    for (int i = 1; i <= EVENTS; i++) {
      handler.requestPurge("maven2", i, repository);
      assertThat(handler.searchEventQueue(), lessThanOrEqualTo(1));
    }
    assertThat(handler.rejectedFlushCount(), greaterThan(0L));

    drain(handler);

    assertThat(purged, is(ids(EVENTS)));
  }

  @Test
  public void withoutPeriodicFlushRejectedWorkRunsOnCallerSoNothingIsStranded() throws Exception {
    SearchEventHandler handler = handler(1, 1); // flushOnCount=1 schedules no periodic job

    for (int i = 1; i <= EVENTS; i++) {
      handler.requestIndex("maven2", i, repository);
      assertThat(handler.searchEventQueue(), lessThanOrEqualTo(1));
    }
    release.countDown();
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
    while (!handler.isCalmPeriod() && System.nanoTime() < deadline) {
      Thread.sleep(10);
    }

    assertThat(indexed, is(ids(EVENTS)));
    assertThat(handler.callerRunsFlushCount(), greaterThan(0L));
  }

  @Test(expected = IllegalArgumentException.class)
  public void rejectsNegativeQueueCapacity() {
    new SearchEventHandler(repositoryManager, periodicJobService, 2, 1, true, 1, -1)
    {
    };
  }

  @Test
  public void zeroQueueCapacityDerivesFromPoolSize() throws Exception {
    SearchEventHandler handler = new SearchEventHandler(repositoryManager, periodicJobService, 2, 1, true, 3, 0)
    {
    };
    assertThat(handler.flushQueueCapacity(), is(3));
  }
}
