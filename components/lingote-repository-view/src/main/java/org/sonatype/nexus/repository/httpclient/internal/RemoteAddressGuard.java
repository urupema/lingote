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
package org.sonatype.nexus.repository.httpclient.internal;

import java.io.IOException;
import java.net.InetAddress;

import org.sonatype.nexus.repository.httpclient.RemoteBlockedIOException;

import org.apache.http.HttpClientConnection;
import org.apache.http.HttpException;
import org.apache.http.HttpHost;
import org.apache.http.HttpInetConnection;
import org.apache.http.HttpRequest;
import org.apache.http.HttpRequestInterceptor;
import org.apache.http.HttpResponse;
import org.apache.http.client.protocol.HttpClientContext;
import org.apache.http.conn.routing.RouteInfo;
import org.apache.http.impl.client.HttpClientBuilder;
import org.apache.http.protocol.HttpContext;
import org.apache.http.protocol.HttpRequestExecutor;

import static com.google.common.base.Preconditions.checkNotNull;

/**
 * Enforces {@link RemoteAddressPolicy} on proxy repository egress (CVE-2026-0600, CVE-2026-14646) in two stages.
 *
 * <ol>
 * <li><b>Pre-connect</b>: a request interceptor runs in the protocol stage, which the client executes for the first
 * request and again for every redirect hop before the connection for that hop is leased or opened. The target host
 * is checked (literal address, or every address it resolves to), so a refused destination is rejected before any
 * TCP connect or TLS handshake.</li>
 * <li><b>Post-connect</b>: before any request byte is written, the address the socket is really connected to is
 * checked again. This covers DNS rebinding (the connection manager's own lookup returning a different answer than
 * the pre-connect lookup) and reused pooled connections.</li>
 * </ol>
 *
 * When the route goes through a configured HTTP proxy server the connected peer is that proxy, so both stages check
 * the destination host name as resolved by Nexus. Limitation: the proxy server performs its own DNS resolution, which
 * Nexus cannot observe; a destination whose DNS answer differs between Nexus and the proxy (split horizon or
 * rebinding) can therefore still be reached through the proxy. Restricting the proxy server's own egress is the
 * remaining mitigation for that case.
 */
class RemoteAddressGuard
    extends HttpRequestExecutor
{
  private final RemoteAddressPolicy policy;

  RemoteAddressGuard(final RemoteAddressPolicy policy) {
    this.policy = checkNotNull(policy);
  }

  static void install(final HttpClientBuilder builder, final RemoteAddressPolicy policy) {
    RemoteAddressGuard guard = new RemoteAddressGuard(policy);
    builder.addInterceptorFirst(guard.preConnectCheck());
    builder.setRequestExecutor(guard);
  }

  /**
   * Interceptor rejecting the hop's target host before a connection is opened for it.
   */
  HttpRequestInterceptor preConnectCheck() {
    return (request, context) -> {
      HttpHost target = HttpClientContext.adapt(context).getTargetHost();
      String reason = target == null ? "unknown destination" : checkTarget(target);
      if (reason != null) {
        throw blocked(reason);
      }
    };
  }

  private String checkTarget(final HttpHost target) {
    InetAddress literal = target.getAddress();
    if (literal != null) {
      return policy.check(target.getHostName(), literal);
    }
    return policy.checkResolved(target.getHostName());
  }

  private static RemoteBlockedIOException blocked(final String reason) {
    return new RemoteBlockedIOException("Proxy remote blocked: " + reason + ". " + RemoteAddressPolicy.HINT);
  }

  @Override
  public HttpResponse execute(final HttpRequest request, final HttpClientConnection conn, final HttpContext context)
      throws IOException, HttpException
  {
    String reason = evaluate(conn, HttpClientContext.adapt(context));
    if (reason != null) {
      conn.shutdown();
      throw blocked(reason);
    }
    return super.execute(request, conn, context);
  }

  private String evaluate(final HttpClientConnection conn, final HttpClientContext context) {
    HttpHost target = context.getTargetHost();
    RouteInfo route = context.getHttpRoute();
    String host = target != null ? target.getHostName() : null;
    if (route != null && route.getProxyHost() != null) {
      return host == null ? "unknown destination" : policy.checkResolved(host);
    }
    InetAddress peer = conn instanceof HttpInetConnection ? ((HttpInetConnection) conn).getRemoteAddress() : null;
    if (peer == null) {
      return "unable to determine remote address";
    }
    return policy.check(host, peer);
  }
}
