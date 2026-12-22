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
package org.sonatype.nexus.ssl;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.Socket;
import java.net.UnknownHostException;
import java.util.concurrent.atomic.AtomicReference;
import java.net.ServerSocket;
import java.net.SocketTimeoutException;

import org.sonatype.goodies.testsupport.TestSupport;
import org.sonatype.nexus.httpclient.HttpClientManager;
import org.sonatype.nexus.httpclient.HttpClientPlan;

import org.apache.http.HttpHost;
import org.apache.http.conn.routing.HttpRoute;
import org.apache.http.impl.conn.DefaultProxyRoutePlanner;

import org.junit.Before;
import org.junit.Test;
import org.mockito.Mock;

import static java.nio.charset.StandardCharsets.US_ASCII;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * CVE-2026-7494: certificate retrieval must not connect to internal or private network destinations.
 */
public class CertificateRetrieverTest
    extends TestSupport
{
  @Mock
  private HttpClientManager httpClientManager;

  @Mock
  private TrustStore trustStore;

  private CertificateRetriever underTest;

  @Before
  public void setUp() {
    underTest = new CertificateRetriever(httpClientManager, trustStore);
  }

  @Test
  public void loopbackDestinationIsRejectedBeforeAnyConnection() throws Exception {
    try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
      server.setSoTimeout(300);
      for (String hint : new String[]{null, "https", "ldaps"}) {
        assertRejected(() -> underTest.retrieveCertificates("127.0.0.1", server.getLocalPort(), hint));
      }
      assertRejected(() -> underTest.retrieveCertificates("localhost", server.getLocalPort()));
      assertRejected(() -> underTest.retrieveCertificatesFromHttpsServer("127.0.0.1", server.getLocalPort()));
      try {
        server.accept().close();
        fail("retriever connected to a loopback destination");
      }
      catch (SocketTimeoutException expected) {
        // no connection was made
      }
    }
    verify(httpClientManager, never()).create(any());
  }

  @Test
  public void hostnameResolvingToPrivateAddressIsRejected() throws Exception {
    underTest = new CertificateRetriever(httpClientManager, trustStore,
        host -> new InetAddress[]{InetAddress.getByName("93.184.216.34"), InetAddress.getByName("10.0.0.5")});
    assertRejected(() -> underTest.retrieveCertificates("public.example", 443, null));
    verify(httpClientManager, never()).create(any());
  }

  @Test
  public void internalRangesAreBlocked() throws Exception {
    String[] blocked = {
        "0.0.0.0", "127.0.0.1", "10.1.2.3", "172.16.0.1", "172.31.255.255", "192.168.1.1", "169.254.169.254",
        "100.64.0.1", "224.0.0.1", "255.255.255.255", "::", "::1", "fe80::1", "fc00::1", "fd00:ec2::254",
        "::ffff:127.0.0.1", "::ffff:169.254.169.254", "64:ff9b::a9fe:a9fe", "2002:a9fe:a9fe::1"
    };
    for (String address : blocked) {
      assertTrue(address, CertificateRetriever.isBlockedAddress(InetAddress.getByName(address)));
    }
  }

  @Test
  public void publicAddressesAreAllowed() throws Exception {
    String[] allowed = {"8.8.8.8", "93.184.216.34", "172.32.0.1", "100.128.0.1", "2606:4700:4700::1111"};
    for (String address : allowed) {
      assertFalse(address, CertificateRetriever.isBlockedAddress(InetAddress.getByName(address)));
    }
  }

  @Test
  public void pinnedResolverReturnsOnlyValidatedAddressesForTarget() throws Exception {
    InetAddress validated = InetAddress.getByName("93.184.216.34");
    CertificateRetriever.PinnedDnsResolver resolver = new CertificateRetriever.PinnedDnsResolver(
        "example.com", new InetAddress[]{validated}, host -> { throw new AssertionError("unexpected lookup " + host); });
    assertArrayEquals(new InetAddress[]{validated}, resolver.resolve("EXAMPLE.com"));
    assertUnknown(resolver, "internal.example");
    assertUnknown(resolver, null);
  }

  @Test
  public void pinnedResolverResolvesConfiguredProxyOfActiveRoute() throws Exception {
    InetAddress proxyAddress = InetAddress.getByName("10.1.2.3");
    CertificateRetriever.PinnedDnsResolver resolver = new CertificateRetriever.PinnedDnsResolver(
        "example.com", new InetAddress[]{InetAddress.getByName("93.184.216.34")},
        host -> new InetAddress[]{proxyAddress});
    assertUnknown(resolver, "proxy.corp");

    resolver.allowProxiesOf(new HttpRoute(new HttpHost("example.com", 443, "https"), null,
        new HttpHost("proxy.corp", 3128), true));
    assertArrayEquals(new InetAddress[]{proxyAddress}, resolver.resolve("Proxy.Corp"));
    // the target itself still is never re-resolved, and other names stay refused
    assertUnknown(resolver, "other.corp");
  }

  @Test
  public void pinnedResolverIgnoresDirectRoute() throws Exception {
    CertificateRetriever.PinnedDnsResolver resolver = new CertificateRetriever.PinnedDnsResolver(
        "example.com", new InetAddress[]{InetAddress.getByName("93.184.216.34")},
        host -> new InetAddress[]{InetAddress.getLoopbackAddress()});
    resolver.allowProxiesOf(null);
    resolver.allowProxiesOf(new HttpRoute(new HttpHost("example.com", 443, "https")));
    assertUnknown(resolver, "localhost");
  }

  @Test
  public void httpsRetrievalTunnelsThroughConfiguredProxy() throws Exception {
    try (ServerSocket proxy = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
      HttpHost proxyHost = new HttpHost("proxy.test", proxy.getLocalPort());
      when(httpClientManager.create(any())).thenAnswer(invocation -> {
        HttpClientPlan plan = new HttpClientPlan();
        plan.getClient().setRoutePlanner(new DefaultProxyRoutePlanner(proxyHost));
        ((HttpClientPlan.Customizer) invocation.getArgument(0)).customize(plan);
        return plan.getClient().build();
      });
      underTest = new CertificateRetriever(httpClientManager, trustStore,
          host -> "proxy.test".equals(host)
              ? new InetAddress[]{InetAddress.getLoopbackAddress()}
              : new InetAddress[]{InetAddress.getByName("93.184.216.34")});

      AtomicReference<String> requestLine = new AtomicReference<>();
      Thread fakeProxy = new Thread(() -> {
        try (Socket client = proxy.accept()) {
          requestLine.set(new BufferedReader(new InputStreamReader(client.getInputStream(), US_ASCII)).readLine());
          client.getOutputStream().write("HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\n\r\n".getBytes(US_ASCII));
        }
        catch (Exception e) {
          // test asserts on requestLine
        }
      });
      fakeProxy.start();
      try {
        underTest.retrieveCertificatesFromHttpsServer("example.com", 443);
      }
      catch (IOException e) {
        // tunnel refused by fake proxy; reaching the proxy is what is verified
      }
      fakeProxy.join(5000);
      assertEquals("CONNECT example.com:443 HTTP/1.1", requestLine.get());
    }
  }

  private static void assertUnknown(final CertificateRetriever.PinnedDnsResolver resolver, final String name) {
    try {
      resolver.resolve(name);
      fail("expected " + name + " to be refused");
    }
    catch (UnknownHostException expected) {
      // expected
    }
  }

  private interface Call
  {
    void run() throws Exception;
  }

  private static void assertRejected(final Call call) throws Exception {
    try {
      call.run();
      fail("expected destination to be rejected");
    }
    catch (CertificateRetriever.DisallowedDestinationException expected) {
      // expected
    }
  }
}
