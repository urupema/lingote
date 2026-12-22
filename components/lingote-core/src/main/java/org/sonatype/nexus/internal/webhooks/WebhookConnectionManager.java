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

import java.io.IOException;
import java.net.InetAddress;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import org.apache.http.HttpClientConnection;
import org.apache.http.HttpInetConnection;
import org.apache.http.conn.ConnectionPoolTimeoutException;
import org.apache.http.conn.ConnectionRequest;
import org.apache.http.conn.HttpClientConnectionManager;
import org.apache.http.conn.routing.HttpRoute;
import org.apache.http.protocol.HttpContext;

import static com.google.common.base.Preconditions.checkNotNull;

/**
 * Delegating connection manager that checks the actual peer address of every direct (non-proxied) webhook
 * connection, after DNS resolution and TCP connect, so DNS answers that change between validation and use cannot
 * redirect delivery to a refused address. Proxied routes are left to the configured outbound proxy, which is an
 * administrator-trusted hop; their target host is checked before sending instead.
 *
 * The delegate is shared with the rest of the server, so {@link #shutdown()} is a no-op.
 */
class WebhookConnectionManager
    implements HttpClientConnectionManager
{
  private final HttpClientConnectionManager delegate;

  private final WebhookDestinationPolicy policy;

  WebhookConnectionManager(final HttpClientConnectionManager delegate, final WebhookDestinationPolicy policy) {
    this.delegate = checkNotNull(delegate);
    this.policy = checkNotNull(policy);
  }

  @Override
  public ConnectionRequest requestConnection(final HttpRoute route, final Object state) {
    ConnectionRequest request = delegate.requestConnection(route, state);
    return new ConnectionRequest()
    {
      @Override
      public HttpClientConnection get(final long timeout, final TimeUnit unit)
          throws InterruptedException, ExecutionException, ConnectionPoolTimeoutException
      {
        HttpClientConnection conn = request.get(timeout, unit);
        // pooled connections may already be open; re-check where they actually point
        if (conn.isOpen()) {
          try {
            checkPeer(conn, route);
          }
          catch (IOException e) {
            delegate.releaseConnection(conn, null, 0, TimeUnit.MILLISECONDS);
            throw new ExecutionException(e);
          }
        }
        return conn;
      }

      @Override
      public boolean cancel() {
        return request.cancel();
      }
    };
  }

  @Override
  public void connect(
      final HttpClientConnection conn,
      final HttpRoute route,
      final int connectTimeout,
      final HttpContext context) throws IOException
  {
    delegate.connect(conn, route, connectTimeout, context);
    checkPeer(conn, route);
  }

  private void checkPeer(final HttpClientConnection conn, final HttpRoute route) throws IOException {
    if (route.getProxyHost() != null) {
      return;
    }
    InetAddress peer = conn instanceof HttpInetConnection ? ((HttpInetConnection) conn).getRemoteAddress() : null;
    try {
      if (peer == null) {
        throw new WebhookDestinationPolicy.BlockedDestinationException(
            "Unable to determine webhook peer address for " + route.getTargetHost());
      }
      policy.checkAddress(route.getTargetHost().getHostName(), peer);
    }
    catch (IOException e) {
      conn.shutdown();
      throw e;
    }
  }

  @Override
  public void upgrade(final HttpClientConnection conn, final HttpRoute route, final HttpContext context)
      throws IOException
  {
    delegate.upgrade(conn, route, context);
  }

  @Override
  public void routeComplete(final HttpClientConnection conn, final HttpRoute route, final HttpContext context)
      throws IOException
  {
    delegate.routeComplete(conn, route, context);
  }

  @Override
  public void releaseConnection(
      final HttpClientConnection conn,
      final Object newState,
      final long validDuration,
      final TimeUnit timeUnit)
  {
    delegate.releaseConnection(conn, newState, validDuration, timeUnit);
  }

  @Override
  public void closeIdleConnections(final long idletime, final TimeUnit timeUnit) {
    delegate.closeIdleConnections(idletime, timeUnit);
  }

  @Override
  public void closeExpiredConnections() {
    delegate.closeExpiredConnections();
  }

  @Override
  public void shutdown() {
    // shared delegate; never shut down from a per-request client
  }
}
