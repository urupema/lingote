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

import java.io.IOException;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.UnknownHostException;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

import javax.annotation.Nullable;
import javax.inject.Inject;
import javax.inject.Named;
import javax.inject.Singleton;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSession;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

import org.sonatype.goodies.common.ComponentSupport;
import org.sonatype.nexus.httpclient.HttpClientManager;
import org.sonatype.nexus.httpclient.HttpClientPlan;
import org.sonatype.nexus.httpclient.HttpClientPlan.Customizer;
import org.sonatype.nexus.httpclient.HttpSchemes;

import org.apache.http.HttpException;
import org.apache.http.HttpResponse;
import org.apache.http.HttpResponseInterceptor;
import org.apache.http.client.HttpClient;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.config.Registry;
import org.apache.http.config.RegistryBuilder;
import org.apache.http.conn.HttpClientConnectionManager;
import org.apache.http.conn.ManagedHttpClientConnection;
import org.apache.http.conn.socket.ConnectionSocketFactory;
import org.apache.http.conn.socket.PlainConnectionSocketFactory;
import org.apache.http.conn.ssl.NoopHostnameVerifier;
import org.apache.http.conn.ssl.SSLConnectionSocketFactory;
import org.apache.http.HttpRequestInterceptor;
import org.apache.http.client.protocol.HttpClientContext;
import org.apache.http.conn.DnsResolver;
import org.apache.http.conn.routing.RouteInfo;
import org.apache.http.impl.conn.BasicHttpClientConnectionManager;
import org.apache.http.impl.conn.DefaultSchemePortResolver;
import org.apache.http.protocol.HttpContext;
import org.apache.http.protocol.HttpCoreContext;

import com.google.common.annotations.VisibleForTesting;

import static com.google.common.base.Preconditions.checkNotNull;

/**
 * Certificates retriever from a host:port using Apache Http Client 4.
 *
 * @since ssl 1.0
 */
@Singleton
@Named
public class CertificateRetriever
    extends ComponentSupport
{
  private final HttpClientManager httpClientManager;

  private final TrustStore trustStore;

  @Inject
  public CertificateRetriever(final HttpClientManager httpClientManager, final TrustStore trustStore) {
    this.httpClientManager = checkNotNull(httpClientManager);
    this.trustStore = checkNotNull(trustStore);
    this.hostResolver = InetAddress::getAllByName;
  }

  @VisibleForTesting
  CertificateRetriever(
      final HttpClientManager httpClientManager,
      final TrustStore trustStore,
      final HostResolver hostResolver)
  {
    this.httpClientManager = checkNotNull(httpClientManager);
    this.trustStore = checkNotNull(trustStore);
    this.hostResolver = checkNotNull(hostResolver);
  }

  /**
   * Opt-out for deployments that intentionally retrieve certificates from internal hosts (CVE-2026-7494).
   */
  static final String ALLOW_INTERNAL_PROPERTY = "nexus.ssl.certificateRetrieval.allowInternalDestinations";

  private static final int CONNECT_TIMEOUT_MILLIS = 10_000;

  private final HostResolver hostResolver;

  /**
   * Resolves host names to addresses; replaceable for tests.
   */
  @VisibleForTesting
  interface HostResolver
  {
    InetAddress[] resolve(String host) throws UnknownHostException;
  }

  /**
   * Thrown when a certificate retrieval destination is not permitted.
   */
  public static class DisallowedDestinationException
      extends IOException
  {
    DisallowedDestinationException(final String message) {
      super(message);
    }
  }

  /**
   * Resolves the host exactly once and checks every resolved address, so that the address later connected to is the
   * one that was validated (no second DNS lookup an attacker could rebind).
   */
  private InetAddress[] resolveAllowedAddresses(final String host, final int port) throws IOException {
    if (port < 1 || port > 65535) {
      throw new DisallowedDestinationException("Invalid port " + port);
    }
    InetAddress[] addresses = hostResolver.resolve(host);
    if (addresses == null || addresses.length == 0) {
      throw new UnknownHostException(host);
    }
    if (!Boolean.getBoolean(ALLOW_INTERNAL_PROPERTY)) {
      for (InetAddress address : addresses) {
        if (isBlockedAddress(address)) {
          log.warn("Refusing to retrieve certificate from {}:{}; it resolves to internal address {}",
              host, port, address.getHostAddress());
          throw new DisallowedDestinationException(
              "Retrieving certificates from internal or private network addresses is not permitted: " + host);
        }
      }
    }
    return addresses;
  }

  /**
   * Returns true for loopback, unspecified, private, link-local, shared (CGNAT), multicast, broadcast, reserved and
   * special-purpose ranges, including IPv6 forms that embed such an IPv4 address.
   */
  @VisibleForTesting
  static boolean isBlockedAddress(final InetAddress address) {
    if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
        || address.isSiteLocalAddress() || address.isMulticastAddress()) {
      return true;
    }
    byte[] b = address.getAddress();
    if (address instanceof Inet4Address) {
      return isBlockedIpv4(b, 0);
    }
    if (address instanceof Inet6Address) {
      int first = b[0] & 0xff;
      if ((first & 0xfe) == 0xfc) {
        return true; // fc00::/7 unique local
      }
      if (allZero(b, 0, 12)) {
        return true; // ::/96 IPv4-compatible and unspecified/loopback remnants
      }
      if (allZero(b, 0, 10) && (b[10] & 0xff) == 0xff && (b[11] & 0xff) == 0xff) {
        return isBlockedIpv4(b, 12); // ::ffff:0:0/96 mapped, if not normalized by the JDK
      }
      if (first == 0x00 && (b[1] & 0xff) == 0x64 && (b[2] & 0xff) == 0xff && (b[3] & 0xff) == 0x9b) {
        return isBlockedIpv4(b, 12); // 64:ff9b::/96 NAT64
      }
      if (first == 0x20 && (b[1] & 0xff) == 0x02) {
        return isBlockedIpv4(b, 2); // 2002::/16 6to4
      }
      return false;
    }
    return true;
  }

  private static boolean isBlockedIpv4(final byte[] b, final int offset) {
    int a = b[offset] & 0xff;
    int c = b[offset + 1] & 0xff;
    int d = b[offset + 2] & 0xff;
    return a == 0                                  // 0.0.0.0/8
        || a == 10                                 // 10.0.0.0/8
        || a == 127                                // loopback
        || (a == 100 && (c & 0xc0) == 64)          // 100.64.0.0/10 shared address space
        || (a == 169 && c == 254)                  // link-local / cloud metadata
        || (a == 172 && (c & 0xf0) == 16)          // 172.16.0.0/12
        || (a == 192 && c == 168)                  // 192.168.0.0/16
        || (a == 192 && c == 0 && d == 0)          // 192.0.0.0/24 IETF protocol assignments
        || (a == 198 && (c & 0xfe) == 18)          // 198.18.0.0/15 benchmarking
        || a >= 224;                               // multicast, reserved, broadcast
  }

  private static boolean allZero(final byte[] b, final int from, final int to) {
    for (int i = from; i < to; i++) {
      if (b[i] != 0) {
        return false;
      }
    }
    return true;
  }

  private static final TrustManager ACCEPT_ALL_TRUST_MANAGER = new X509TrustManager()
  {
    @Override
    public X509Certificate[] getAcceptedIssuers() {
      return null;
    }

    @Override
    public void checkClientTrusted(final X509Certificate[] certs, final String authType) {
      // all trusted
    }

    @Override
    public void checkServerTrusted(final X509Certificate[] certs, final String authType) {
      // all trusted
    }
  };

  /**
   * Retrieves certificate chain of specified host:port using https protocol.
   *
   * @param host to get certificate chain from (cannot be null)
   * @param port of host to connect to
   * @return certificate chain
   * @throws Exception Re-thrown from accessing the remote host
   */
  public Certificate[] retrieveCertificatesFromHttpsServer(final String host, final int port) throws Exception {
    checkNotNull(host);

    log.info("Retrieving certificate from https://{}:{}", host, port);

    final InetAddress[] allowedAddresses = resolveAllowedAddresses(host, port);
    // pin the connection to the validated addresses; any other host name (e.g. via a redirect) is refused,
    // except an outbound proxy selected by the configured route planner
    final PinnedDnsResolver pinnedResolver = new PinnedDnsResolver(host, allowedAddresses, hostResolver);

    // setup custom connection manager so we can configure SSL to trust-all
    SSLContext sc = SSLContext.getInstance("TLS");
    sc.init(trustStore.getKeyManagers(), new TrustManager[]{ACCEPT_ALL_TRUST_MANAGER}, null);
    SSLConnectionSocketFactory sslSocketFactory = new SSLConnectionSocketFactory(sc, NoopHostnameVerifier.INSTANCE);
    Registry<ConnectionSocketFactory> registry = RegistryBuilder.<ConnectionSocketFactory>create()
        .register(HttpSchemes.HTTP, PlainConnectionSocketFactory.getSocketFactory())
        .register(HttpSchemes.HTTPS, sslSocketFactory).build();
    final HttpClientConnectionManager connectionManager = new BasicHttpClientConnectionManager(registry, null, DefaultSchemePortResolver.INSTANCE, pinnedResolver);

    try {
      final AtomicReference<Certificate[]> certificates = new AtomicReference<>();

      HttpClient httpClient = httpClientManager.create(new Customizer()
      {
        @Override
        public void customize(final HttpClientPlan plan) {
          // replace connection-manager with customized version needed to fetch SSL certificates
          plan.getClient().setConnectionManager(connectionManager);
          // the certificate is captured from the first response; never follow redirects elsewhere
          plan.getClient().disableRedirectHandling();

          // permit resolution of the admin-configured proxy chosen for this route (target already validated)
          plan.getClient().addInterceptorFirst(
              (HttpRequestInterceptor) (request, context) -> pinnedResolver.allowProxiesOf(
                  HttpClientContext.adapt(context).getHttpRoute()));

          // add interceptor to grab peer-certificates
          plan.getClient().addInterceptorFirst(new HttpResponseInterceptor()
          {
            @Override
            public void process(final HttpResponse response, final HttpContext context)
                throws HttpException, IOException
            {
              ManagedHttpClientConnection connection =
                  HttpCoreContext.adapt(context).getConnection(ManagedHttpClientConnection.class);

              // grab the peer-certificates from the session
              if (connection != null) {
                SSLSession session = connection.getSSLSession();
                if (session != null) {
                  certificates.set(session.getPeerCertificates());
                }
              }
            }
          });
        }
      });

      httpClient.execute(new HttpGet("https://" + host + ":" + port));

      return certificates.get();
    }
    catch (IOException e) {
      log.warn(e.getMessage());
      throw new IOException("Could not retrieve an SSL certificate from '" + host + ":" + port + "'");
    }
    finally {
      // shutdown single-use connection manager
      connectionManager.shutdown();
    }
  }

  /**
   * Retrieves certificate chain of specified host:port using direct socket connection.
   *
   * @param host to get certificate chain from (cannot be null)
   * @param port of host to connect to
   * @return certificate chain
   * @throws Exception Re-thrown from accessing the remote host
   */
  public Certificate[] retrieveCertificates(final String host, final int port) throws Exception {
    checkNotNull(host);

    log.info("Retrieving certificate from {}:{} using direct socket connection", host, port);

    SSLSocket socket = null;
    try {
      SSLContext sc = SSLContext.getInstance("TLS");
      sc.init(trustStore.getKeyManagers(), new TrustManager[]{ACCEPT_ALL_TRUST_MANAGER}, null);

      javax.net.ssl.SSLSocketFactory sslSocketFactory = sc.getSocketFactory();
      InetAddress[] allowedAddresses = resolveAllowedAddresses(host, port);
      socket = (SSLSocket) sslSocketFactory.createSocket(connectTo(allowedAddresses[0], port), host, port, true);
      socket.startHandshake();

      SSLSession session = socket.getSession();
      return session.getPeerCertificates();
    }
    finally {
      if (socket != null) {
        socket.close();
      }
    }
  }

  /**
   * {@link DnsResolver} that returns only the pre-validated addresses of the certificate host. Other names are refused
   * unless they were registered as an outbound proxy of the active route. When a proxy is used, the proxy resolves the
   * target itself; the target was nevertheless validated locally before any connection was attempted.
   */
  @VisibleForTesting
  static final class PinnedDnsResolver
      implements DnsResolver
  {
    private final String host;

    private final InetAddress[] addresses;

    private final HostResolver proxyResolver;

    private final Set<String> proxyHosts = ConcurrentHashMap.newKeySet();

    PinnedDnsResolver(final String host, final InetAddress[] addresses, final HostResolver proxyResolver) {
      this.host = checkNotNull(host);
      this.addresses = checkNotNull(addresses).clone();
      this.proxyResolver = checkNotNull(proxyResolver);
    }

    void allowProxiesOf(@Nullable final RouteInfo route) {
      if (route == null) {
        return;
      }
      for (int i = 0; i < route.getHopCount() - 1; i++) {
        proxyHosts.add(route.getHopTarget(i).getHostName().toLowerCase(Locale.ROOT));
      }
    }

    @Override
    public InetAddress[] resolve(final String name) throws UnknownHostException {
      if (host.equalsIgnoreCase(name)) {
        return addresses.clone();
      }
      if (name != null && proxyHosts.contains(name.toLowerCase(Locale.ROOT))) {
        return proxyResolver.resolve(name);
      }
      throw new UnknownHostException("Unexpected host " + name);
    }
  }

  private static Socket connectTo(final InetAddress address, final int port) throws IOException {
    Socket plain = new Socket();
    try {
      plain.connect(new InetSocketAddress(address, port), CONNECT_TIMEOUT_MILLIS);
      plain.setSoTimeout(CONNECT_TIMEOUT_MILLIS);
      return plain;
    }
    catch (IOException e) {
      plain.close();
      throw e;
    }
  }

  /**
   * Retrieves certificate chain of specified host:port using direct socket connection.
   *
   * @param host to get certificate chain from (cannot be null)
   * @param port of host to connect to, 443 will be used if not provided
   * @param protocolHint
   * @return certificate chain
   * @throws Exception Re-thrown from accessing the remote host
   *
   * @since 3.19
   */
  public Certificate[] retrieveCertificates(
      final String host,
      final Integer port,
      final String protocolHint) throws Exception
  {
    int actualPort = port != null ? port : 443;

    if ("https".equalsIgnoreCase(protocolHint)) {
      return retrieveCertificatesFromHttpsServer(host, actualPort);
    }

    try {
      return retrieveCertificates(host, actualPort);
    }
    catch (DisallowedDestinationException e) {
      throw e;
    }
    catch (Exception e) {
      if (protocolHint == null) {
        log.debug("Cannot connect directly to {}:{}. Will retry using https protocol.", host, actualPort, e);
        return retrieveCertificatesFromHttpsServer(host, actualPort);
      }

      log.debug("Cannot connect directly to {}:{}.", host, actualPort, e);
      return null; // NOSONAR
    }
  }
}
