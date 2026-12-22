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
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.concurrent.atomic.AtomicInteger;

import org.sonatype.goodies.testsupport.TestSupport;
import org.sonatype.nexus.repository.httpclient.RemoteBlockedIOException;

import com.sun.net.httpserver.HttpServer;
import org.apache.http.client.methods.CloseableHttpResponse;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.conn.DnsResolver;
import org.apache.http.impl.client.CloseableHttpClient;
import org.apache.http.impl.client.HttpClientBuilder;
import org.apache.http.impl.conn.PoolingHttpClientConnectionManager;
import org.apache.http.config.RegistryBuilder;
import org.apache.http.conn.socket.ConnectionSocketFactory;
import org.apache.http.conn.socket.PlainConnectionSocketFactory;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.Assert.fail;

/**
 * CVE-2026-0600: the guard checks the address actually connected to, on every hop.
 */
public class RemoteAddressGuardTest
    extends TestSupport
{
  private HttpServer server;

  private final AtomicInteger secretHits = new AtomicInteger();

  private int port;

  @Before
  public void startServer() throws IOException {
    server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    port = server.getAddress().getPort();
    server.createContext("/secret", exchange -> {
      secretHits.incrementAndGet();
      exchange.sendResponseHeaders(200, -1);
      exchange.close();
    });
    server.createContext("/redirect", exchange -> {
      exchange.getResponseHeaders().add("Location", "http://127.0.0.1:" + port + "/secret");
      exchange.sendResponseHeaders(302, -1);
      exchange.close();
    });
    server.start();
  }

  @After
  public void stopServer() {
    server.stop(0);
  }

  private CloseableHttpClient client(final RemoteAddressPolicy policy, final DnsResolver dns) {
    PoolingHttpClientConnectionManager connections = new PoolingHttpClientConnectionManager(
        RegistryBuilder.<ConnectionSocketFactory>create()
            .register("http", PlainConnectionSocketFactory.getSocketFactory()).build(),
        null, null, dns, -1, java.util.concurrent.TimeUnit.MILLISECONDS);
    HttpClientBuilder builder = HttpClientBuilder.create().setConnectionManager(connections);
    RemoteAddressGuard.install(builder, policy);
    return builder.build();
  }

  private static RemoteAddressPolicy restricted(final String domains) {
    return new RemoteAddressPolicy(false, "", domains, InetAddress::getAllByName);
  }

  private void assertBlocked(final CloseableHttpClient client, final String url) throws IOException {
    try (CloseableHttpResponse response = client.execute(new HttpGet(url))) {
      fail("expected block, got " + response.getStatusLine());
    }
    catch (RemoteBlockedIOException expected) {
      // blocked before any request byte was sent
    }
    assertThat(secretHits.get(), is(0));
  }

  /** Connection manager whose plain socket factory counts every TCP connect attempt. */
  private final AtomicInteger connects = new AtomicInteger();

  private CloseableHttpClient countingClient(final RemoteAddressPolicy policy, final DnsResolver dns) {
    PlainConnectionSocketFactory plain = new PlainConnectionSocketFactory()
    {
      @Override
      public java.net.Socket connectSocket(final int timeout, final java.net.Socket socket,
                                           final org.apache.http.HttpHost host, final InetSocketAddress remote,
                                           final InetSocketAddress local,
                                           final org.apache.http.protocol.HttpContext ctx) throws IOException
      {
        connects.incrementAndGet();
        return super.connectSocket(timeout, socket, host, remote, local, ctx);
      }
    };
    PoolingHttpClientConnectionManager connections = new PoolingHttpClientConnectionManager(
        RegistryBuilder.<ConnectionSocketFactory>create().register("http", plain).build(),
        null, null, dns, -1, java.util.concurrent.TimeUnit.MILLISECONDS);
    HttpClientBuilder builder = HttpClientBuilder.create().setConnectionManager(connections)
        .disableAutomaticRetries();
    RemoteAddressGuard.install(builder, policy);
    return builder.build();
  }

  private static RemoteAddressPolicy secureDefault() {
    return new RemoteAddressPolicy(false, "", "", InetAddress::getAllByName);
  }

  @Test
  public void secureDefaultRefusesLoopbackBeforeAnyConnect() throws IOException {
    try (CloseableHttpClient client = countingClient(secureDefault(), null)) {
      assertBlocked(client, "http://127.0.0.1:" + port + "/secret");
    }
    assertThat(connects.get(), is(0));
  }

  @Test
  public void secureDefaultRefusesPrivateNetworkBeforeAnyConnect() throws IOException {
    try (CloseableHttpClient client = countingClient(secureDefault(), null)) {
      assertBlocked(client, "http://10.255.255.1:" + port + "/secret");
      assertBlocked(client, "http://192.168.0.1/");
    }
    assertThat(connects.get(), is(0));
  }

  @Test
  public void redirectToMetadataIsRefusedBeforeConnectingToIt() throws IOException {
    server.createContext("/to-metadata", exchange -> {
      exchange.getResponseHeaders().add("Location", "http://169.254.169.254/latest/meta-data/iam/");
      exchange.sendResponseHeaders(302, -1);
      exchange.close();
    });
    // private networks opted in so the loopback origin works; the metadata redirect hop must still be refused
    RemoteAddressPolicy policy = new RemoteAddressPolicy(true, "", "", InetAddress::getAllByName);
    try (CloseableHttpClient client = countingClient(policy, null)) {
      assertBlocked(client, "http://127.0.0.1:" + port + "/to-metadata");
    }
    assertThat("only the origin hop connected", connects.get(), is(1));
  }

  @Test
  public void redirectToLoopbackIsRefusedUnderSecureDefault() throws IOException {
    DnsResolver dns = host -> "origin.example".equals(host)
        ? new InetAddress[]{InetAddress.getLoopbackAddress()} : InetAddress.getAllByName(host);
    RemoteAddressPolicy policy = new RemoteAddressPolicy(false, "", "origin.example", dns);
    try (CloseableHttpClient client = countingClient(policy, dns)) {
      assertBlocked(client, "http://origin.example:" + port + "/redirect");
    }
    assertThat("only the origin hop connected", connects.get(), is(1));
  }

  @Test
  public void postConnectCheckCatchesRebindingAfterCleanPreConnectLookup() throws IOException {
    // pre-connect lookup sees a public address; the connection manager's lookup then rebinds to loopback
    RemoteAddressPolicy policy = new RemoteAddressPolicy(false, "", "",
        host -> new InetAddress[]{InetAddress.getByName("203.0.113.10")});
    DnsResolver rebinding = host -> new InetAddress[]{InetAddress.getLoopbackAddress()};
    try (CloseableHttpClient client = countingClient(policy, rebinding)) {
      assertBlocked(client, "http://rebind.example:" + port + "/secret");
    }
    assertThat("connected, then refused before sending", connects.get(), is(1));
  }

  @Test
  public void optInPolicyKeepsLegitimatePrivateRemotesWorking() throws IOException {
    RemoteAddressPolicy policy = new RemoteAddressPolicy(true, "", "", InetAddress::getAllByName);
    try (CloseableHttpClient client = client(policy, null);
         CloseableHttpResponse response = client.execute(new HttpGet("http://127.0.0.1:" + port + "/secret"))) {
      assertThat(response.getStatusLine().getStatusCode(), is(200));
    }
    assertThat(secretHits.get(), is(1));
  }

  @Test
  public void restrictedPolicyBlocksDirectLoopbackRemote() throws IOException {
    try (CloseableHttpClient client = client(restricted(""), null)) {
      assertBlocked(client, "http://127.0.0.1:" + port + "/secret");
    }
  }

  @Test
  public void redirectFromAllowedHostToDisallowedAddressIsBlocked() throws IOException {
    try (CloseableHttpClient client = client(restricted("allowed.example"), host -> {
      if ("allowed.example".equals(host)) {
        return new InetAddress[]{InetAddress.getLoopbackAddress()};
      }
      return InetAddress.getAllByName(host);
    })) {
      assertBlocked(client, "http://allowed.example:" + port + "/redirect");
    }
  }

  @Test
  public void hostnameRebindingToMetadataOrLoopbackIsCheckedAtConnectTime() throws IOException {
    // the name looks public; at connect time DNS answers with loopback (rebinding)
    DnsResolver rebinding = host -> new InetAddress[]{InetAddress.getLoopbackAddress()};
    try (CloseableHttpClient client = client(restricted(""), rebinding)) {
      assertBlocked(client, "http://public.example:" + port + "/secret");
    }
  }

  @Test
  public void outboundHttpProxyRouteChecksDestinationNameNotProxyPeer() throws IOException {
    AtomicInteger proxyHits = new AtomicInteger();
    server.createContext("/", exchange -> {
      proxyHits.incrementAndGet();
      exchange.sendResponseHeaders(200, -1);
      exchange.close();
    });
    // even the private-network opt-in must refuse a metadata destination reached through a configured HTTP proxy
    RemoteAddressPolicy policy = new RemoteAddressPolicy(true, "", "", InetAddress::getAllByName);
    HttpClientBuilder builder = HttpClientBuilder.create()
        .setProxy(new org.apache.http.HttpHost("127.0.0.1", port));
    RemoteAddressGuard.install(builder, policy);
    try (CloseableHttpClient client = builder.build()) {
      assertBlocked(client, "http://169.254.169.254/latest/meta-data/");
    }
    assertThat(proxyHits.get(), is(0));
  }
}
