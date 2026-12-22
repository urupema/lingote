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
package org.sonatype.nexus.internal.webhooks;

import java.net.InetAddress;
import java.util.concurrent.TimeUnit;

import org.sonatype.goodies.testsupport.TestSupport;
import org.sonatype.nexus.internal.webhooks.WebhookDestinationPolicy.BlockedDestinationException;

import org.apache.http.HttpHost;
import org.apache.http.conn.ConnectionRequest;
import org.apache.http.conn.HttpClientConnectionManager;
import org.apache.http.conn.ManagedHttpClientConnection;
import org.apache.http.conn.routing.HttpRoute;
import org.junit.Before;
import org.junit.Test;
import org.mockito.Mock;

import static org.junit.Assert.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests {@link WebhookConnectionManager}.
 */
public class WebhookConnectionManagerTest
    extends TestSupport
{
  private static final HttpHost TARGET = new HttpHost("hooks.example.test", 443, "https");

  @Mock
  private HttpClientConnectionManager delegate;

  @Mock
  private ManagedHttpClientConnection conn;

  private WebhookConnectionManager underTest;

  @Before
  public void setUp() {
    underTest = new WebhookConnectionManager(delegate, new WebhookDestinationPolicy(false));
  }

  @Test
  public void directConnectionToRefusedPeerIsClosed() throws Exception {
    when(conn.getRemoteAddress()).thenReturn(InetAddress.getByName("169.254.169.254"));
    HttpRoute route = new HttpRoute(TARGET);
    assertThrows(BlockedDestinationException.class, () -> underTest.connect(conn, route, 1000, null));
    verify(conn).shutdown();
  }

  @Test
  public void directConnectionToPublicPeerIsKept() throws Exception {
    when(conn.getRemoteAddress()).thenReturn(InetAddress.getByName("93.184.216.34"));
    underTest.connect(conn, new HttpRoute(TARGET), 1000, null);
    verify(conn, never()).shutdown();
  }

  @Test
  public void proxiedConnectionMayUseInternalProxy() throws Exception {
    when(conn.getRemoteAddress()).thenReturn(InetAddress.getByName("10.0.0.8"));
    HttpRoute route = new HttpRoute(TARGET, null, new HttpHost("proxy.corp", 3128), true);
    underTest.connect(conn, route, 1000, null);
    verify(conn, never()).shutdown();
  }

  @Test
  public void reusedPooledConnectionIsRechecked() throws Exception {
    HttpRoute route = new HttpRoute(TARGET);
    ConnectionRequest pooled = org.mockito.Mockito.mock(ConnectionRequest.class);
    when(delegate.requestConnection(route, null)).thenReturn(pooled);
    when(pooled.get(1, TimeUnit.SECONDS)).thenReturn(conn);
    when(conn.isOpen()).thenReturn(true);
    when(conn.getRemoteAddress()).thenReturn(InetAddress.getByName("127.0.0.1"));
    assertThrows(java.util.concurrent.ExecutionException.class,
        () -> underTest.requestConnection(route, null).get(1, TimeUnit.SECONDS));
    verify(conn).shutdown();
  }

  @Test
  public void shutdownDoesNotStopSharedDelegate() {
    underTest.shutdown();
    verify(delegate, never()).shutdown();
  }
}
