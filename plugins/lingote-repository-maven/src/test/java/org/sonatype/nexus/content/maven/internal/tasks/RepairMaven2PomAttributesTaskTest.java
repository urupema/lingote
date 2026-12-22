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
package org.sonatype.nexus.content.maven.internal.tasks;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.sonatype.goodies.testsupport.TestSupport;
import org.sonatype.nexus.common.collect.NestedAttributesMap;
import org.sonatype.nexus.common.entity.Continuation;
import org.sonatype.nexus.repository.Repository;
import org.sonatype.nexus.repository.content.AttributeOperation;
import org.sonatype.nexus.repository.content.facet.ContentFacet;
import org.sonatype.nexus.repository.content.fluent.FluentComponent;
import org.sonatype.nexus.repository.content.fluent.FluentComponents;

import org.sonatype.nexus.formfields.FormField;
import org.sonatype.nexus.formfields.RepositoryCombobox;
import org.sonatype.nexus.repository.Format;
import org.sonatype.nexus.repository.Type;
import org.sonatype.nexus.repository.types.GroupType;
import org.sonatype.nexus.repository.types.HostedType;
import org.sonatype.nexus.repository.types.ProxyType;
import org.sonatype.nexus.scheduling.CancelableHelper;
import org.sonatype.nexus.scheduling.TaskInterruptedException;

import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.After;
import org.junit.Test;
import org.mockito.ArgumentCaptor;

import static org.apache.commons.lang3.StringUtils.repeat;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.Assert.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.sonatype.nexus.repository.maven.internal.Attributes.P_PACKAGING;
import static org.sonatype.nexus.repository.maven.internal.Attributes.P_POM_DESCRIPTION;
import static org.sonatype.nexus.repository.maven.internal.Attributes.P_POM_NAME;
import static org.sonatype.nexus.repository.maven.internal.PomAttributeBounds.MAX_POM_DESCRIPTION_LENGTH;
import static org.sonatype.nexus.repository.maven.internal.PomAttributeBounds.MAX_POM_NAME_LENGTH;
import static org.sonatype.nexus.repository.maven.internal.PomAttributeBounds.MAX_POM_PACKAGING_LENGTH;

/**
 * CVE-2026-77121: repairs oversized POM attributes stored before the write-side fix, which the shared
 * browse/search component listing would otherwise load unbounded.
 */
public class RepairMaven2PomAttributesTaskTest
    extends TestSupport
{
  static class ListContinuation<E>
      extends ArrayList<E>
      implements Continuation<E>
  {
    ListContinuation(final List<E> items) {
      super(items);
    }

    @Override
    public String nextContinuationToken() {
      return null;
    }
  }

  private static FluentComponent component(final Map<String, Object> raw) {
    FluentComponent component = mock(FluentComponent.class);
    when(component.attributes("maven2")).thenReturn(new NestedAttributesMap("maven2", raw));
    return component;
  }

  @SuppressWarnings("unchecked")
  @Test
  public void repairsOnlyOversizedStoredValues() {
    Map<String, Object> bad = new HashMap<>();
    bad.put(P_POM_NAME, repeat('n', MAX_POM_NAME_LENGTH + 5));
    bad.put(P_POM_DESCRIPTION, repeat('d', MAX_POM_DESCRIPTION_LENGTH + 5));
    bad.put(P_PACKAGING, repeat('p', MAX_POM_PACKAGING_LENGTH + 5));
    FluentComponent oversized = component(bad);

    Map<String, Object> good = new HashMap<>();
    good.put(P_POM_NAME, "ok");
    FluentComponent fine = component(good);

    Repository repository = mock(Repository.class);
    ContentFacet contentFacet = mock(ContentFacet.class);
    FluentComponents components = mock(FluentComponents.class);
    when(repository.facet(ContentFacet.class)).thenReturn(contentFacet);
    when(contentFacet.components()).thenReturn(components);
    when(components.browse(anyInt(), any()))
        .thenReturn(new ListContinuation<>(Arrays.asList(oversized, fine)));

    int repaired = new RepairMaven2PomAttributesTask().repair(repository);

    assertThat(repaired, is(1));
    ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
    verify(oversized).attributes(eq(AttributeOperation.OVERLAY), eq("maven2"), captor.capture());
    Map<String, String> update = (Map<String, String>) captor.getValue();
    assertThat(update.get(P_POM_NAME).length(), is(MAX_POM_NAME_LENGTH));
    assertThat(update.get(P_POM_DESCRIPTION).length(), is(MAX_POM_DESCRIPTION_LENGTH));
    assertThat(update.get(P_PACKAGING).length(), is(MAX_POM_PACKAGING_LENGTH));
    verify(fine, never()).attributes(any(AttributeOperation.class), any(), any());
  }
  private static Repository repositoryOf(final List<FluentComponent> list) {
    Repository repository = mock(Repository.class);
    ContentFacet contentFacet = mock(ContentFacet.class);
    FluentComponents components = mock(FluentComponents.class);
    when(repository.facet(ContentFacet.class)).thenReturn(contentFacet);
    when(contentFacet.components()).thenReturn(components);
    when(components.browse(anyInt(), any())).thenReturn(new ListContinuation<>(list));
    return repository;
  }

  @After
  public void clearCancellation() {
    CancelableHelper.remove();
  }

  @Test
  public void secondRunIsNoOpOnceValuesAreBounded() {
    Map<String, Object> raw = new HashMap<>();
    raw.put(P_POM_NAME, repeat('n', MAX_POM_NAME_LENGTH + 1));
    NestedAttributesMap stored = new NestedAttributesMap("maven2", raw);
    FluentComponent component = mock(FluentComponent.class);
    when(component.attributes("maven2")).thenReturn(stored);
    // simulate the OVERLAY write landing in storage
    when(component.attributes(eq(AttributeOperation.OVERLAY), eq("maven2"), any())).thenAnswer(inv -> {
      ((Map<?, ?>) inv.getArgument(2)).forEach((k, v) -> stored.set((String) k, v));
      return component;
    });
    Repository repository = repositoryOf(Arrays.asList(component));
    RepairMaven2PomAttributesTask task = new RepairMaven2PomAttributesTask();

    assertThat(task.repair(repository), is(1));
    assertThat(task.repair(repository), is(0));
    assertThat(((String) stored.get(P_POM_NAME)).length(), is(MAX_POM_NAME_LENGTH));
  }

  @Test
  public void cancellationStopsBeforeWriting() {
    Map<String, Object> raw = new HashMap<>();
    raw.put(P_POM_NAME, repeat('n', MAX_POM_NAME_LENGTH + 1));
    FluentComponent oversized = component(raw);
    Repository repository = repositoryOf(Arrays.asList(oversized));
    CancelableHelper.set(new AtomicBoolean(true));
    try {
      new RepairMaven2PomAttributesTask().repair(repository);
      fail("expected TaskInterruptedException");
    }
    catch (TaskInterruptedException expected) {
      // expected
    }
    verify(oversized, never()).attributes(any(AttributeOperation.class), any(), any());
  }

  private static Repository typed(final String format, final String type) {
    Repository repository = mock(Repository.class);
    Format f = mock(Format.class);
    when(f.getValue()).thenReturn(format);
    Type t = mock(Type.class);
    when(t.getValue()).thenReturn(type);
    when(repository.getFormat()).thenReturn(f);
    when(repository.getType()).thenReturn(t);
    return repository;
  }

  @Test
  public void appliesToMavenHostedAndProxyButNotGroupOrOtherFormats() {
    RepairMaven2PomAttributesTask task = new RepairMaven2PomAttributesTask();
    assertThat(task.appliesTo(typed("maven2", HostedType.NAME)), is(true));
    assertThat(task.appliesTo(typed("maven2", ProxyType.NAME)), is(true));
    assertThat(task.appliesTo(typed("maven2", GroupType.NAME)), is(false));
    assertThat(task.appliesTo(typed("npm", HostedType.NAME)), is(false));
  }

  @Test
  public void descriptorIsExposedWithAllRepositoriesEntryForMavenHostedAndProxy() {
    RepairMaven2PomAttributesTaskDescriptor descriptor = new RepairMaven2PomAttributesTaskDescriptor();
    assertThat(descriptor.getId(), is(RepairMaven2PomAttributesTaskDescriptor.TYPE_ID));
    assertThat(descriptor.isVisible(), is(true));
    assertThat(descriptor.isExposed(), is(true));
    assertThat(descriptor.getFormFields().size(), is(1));
    RepositoryCombobox field = (RepositoryCombobox) descriptor.getFormFields().get(0);
    assertThat(field.isRequired(), is(FormField.MANDATORY));
    assertThat(field.getStoreApi(), is("coreui_Repository.readReferencesAddingEntryForAll"));
    assertThat(field.getStoreFilters().get("format"), is("maven2"));
    assertThat(field.getStoreFilters().get("type"), is(HostedType.NAME + "," + ProxyType.NAME));
  }
}
