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

import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

import javax.annotation.Nullable;
import javax.inject.Inject;
import javax.inject.Named;
import javax.inject.Singleton;

import org.sonatype.goodies.common.ComponentSupport;

import org.apache.http.conn.DnsResolver;

import static com.google.common.base.Preconditions.checkNotNull;

/**
 * Decides which network addresses proxy repositories may connect to (CVE-2026-0600, CVE-2026-14646).
 *
 * Cloud instance metadata endpoints are always refused. Loopback, wildcard ({@code 0.0.0.0/8}), link-local,
 * site-local (RFC 1918), carrier-grade NAT ({@code 100.64.0.0/10}), IPv6 unique-local and multicast destinations are
 * refused by default (secure by default); operators that proxy internal hosts opt in with
 * {@code nexus.proxy.allowPrivateNetworks=true}. IPv6 forms embedding an IPv4 address (IPv4-compatible
 * {@code ::a.b.c.d}, NAT64 {@code 64:ff9b::/96}) are judged by the embedded IPv4 address. Individual exceptions are configured
 * with comma separated {@code nexus.proxy.privateNetworks.allowedIPs} (exact addresses) and
 * {@code nexus.proxy.privateNetworks.allowedDomains} (exact host names); neither can re-enable metadata endpoints.
 *
 * @since 3.76.1-lingote
 */
@Named
@Singleton
public class RemoteAddressPolicy
    extends ComponentSupport
{
  static final String HINT = "Set nexus.proxy.allowPrivateNetworks=true, or list the destination in "
      + "nexus.proxy.privateNetworks.allowedIPs or nexus.proxy.privateNetworks.allowedDomains";

  private static final Set<InetAddress> METADATA = Set.of(
      literal(new byte[]{(byte) 169, (byte) 254, (byte) 169, (byte) 254}),
      literal(new byte[]{(byte) 0xfd, 0, 0x0e, (byte) 0xc2, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0x02, 0x54}));

  private final boolean allowPrivateNetworks;

  private final Set<InetAddress> allowedIps;

  private final Set<String> allowedDomains;

  private final DnsResolver resolver;

  @Inject
  public RemoteAddressPolicy(
      @Named("${nexus.proxy.allowPrivateNetworks:-false}") final boolean allowPrivateNetworks,
      @Named("${nexus.proxy.privateNetworks.allowedIPs:-}") final String allowedIps,
      @Named("${nexus.proxy.privateNetworks.allowedDomains:-}") final String allowedDomains)
  {
    this(allowPrivateNetworks, allowedIps, allowedDomains, InetAddress::getAllByName);
  }

  RemoteAddressPolicy(
      final boolean allowPrivateNetworks,
      @Nullable final String allowedIps,
      @Nullable final String allowedDomains,
      final DnsResolver resolver)
  {
    this.allowPrivateNetworks = allowPrivateNetworks;
    this.resolver = checkNotNull(resolver);
    this.allowedDomains = new HashSet<>();
    for (String domain : split(allowedDomains)) {
      this.allowedDomains.add(domain.toLowerCase(Locale.ROOT));
    }
    this.allowedIps = new HashSet<>();
    for (String ip : split(allowedIps)) {
      InetAddress address = parseLiteral(ip);
      if (address == null) {
        log.warn("Ignoring nexus.proxy.privateNetworks.allowedIPs entry which is not an IP address: {}", ip);
      }
      else if (METADATA.contains(address)) {
        log.warn("Ignoring nexus.proxy.privateNetworks.allowedIPs entry {}: metadata endpoints are always blocked", ip);
      }
      else {
        this.allowedIps.add(address);
      }
    }
    if (allowPrivateNetworks && !(this.allowedIps.isEmpty() && this.allowedDomains.isEmpty())) {
      log.info("Proxy private network allow lists are inactive while nexus.proxy.allowPrivateNetworks=true");
    }
  }

  public boolean isAllowPrivateNetworks() {
    return allowPrivateNetworks;
  }

  /**
   * Checks an address that {@code host} actually resolved to.
   *
   * @return {@code null} when allowed, otherwise the reason for refusal
   */
  @Nullable
  public String check(@Nullable final String host, final InetAddress address) {
    checkNotNull(address);
    InetAddress embedded = embeddedIpv4(address);
    if (embedded != null) {
      String reason = check(host, embedded);
      if (reason != null) {
        return reason + " (embedded in " + address.getHostAddress() + ")";
      }
    }
    if (METADATA.contains(address)) {
      return "cloud metadata address " + address.getHostAddress();
    }
    if (allowPrivateNetworks || allowedIps.contains(address)
        || (host != null && allowedDomains.contains(host.toLowerCase(Locale.ROOT)))) {
      return null;
    }
    String kind = privateKind(address);
    return kind == null ? null : kind + " " + address.getHostAddress();
  }

  /**
   * Resolves {@code host} and checks every returned address; used when the connected peer is an HTTP proxy server
   * and therefore not the destination itself.
   *
   * @return {@code null} when allowed, otherwise the reason for refusal
   */
  @Nullable
  public String checkResolved(final String host) {
    InetAddress[] addresses;
    try {
      addresses = resolver.resolve(host);
    }
    catch (UnknownHostException e) {
      boolean trusted = allowPrivateNetworks || allowedDomains.contains(host.toLowerCase(Locale.ROOT));
      return trusted ? null : "unable to resolve " + host;
    }
    for (InetAddress address : addresses) {
      String reason = check(host, address);
      if (reason != null) {
        return reason;
      }
    }
    return null;
  }

  @Nullable
  private static String privateKind(final InetAddress address) {
    if (address.isAnyLocalAddress()) {
      return "wildcard address";
    }
    if (address.isLoopbackAddress()) {
      return "loopback address";
    }
    if (address.isLinkLocalAddress()) {
      return "link-local address";
    }
    if (address.isSiteLocalAddress()) {
      return "private network address";
    }
    if (address instanceof Inet6Address && (address.getAddress()[0] & 0xfe) == 0xfc) {
      return "unique local address";
    }
    if (address.isMulticastAddress()) {
      return "multicast address";
    }
    byte[] b = address.getAddress();
    if (b.length == 4 && b[0] == 0) {
      return "wildcard address";
    }
    if (b.length == 4 && b[0] == 100 && (b[1] & 0xc0) == 64) {
      return "carrier-grade NAT address";
    }
    return null;
  }

  /**
   * @return the IPv4 address carried by an IPv4-compatible ({@code ::a.b.c.d}) or NAT64 ({@code 64:ff9b::/96}) IPv6
   * address, otherwise {@code null}. IPv4-mapped addresses are already returned as IPv4 by the JDK.
   */
  @Nullable
  private static InetAddress embeddedIpv4(final InetAddress address) {
    if (!(address instanceof Inet6Address)) {
      return null;
    }
    byte[] b = address.getAddress();
    boolean zeroPrefix = true;
    for (int i = 0; i < 12; i++) {
      zeroPrefix &= b[i] == 0;
    }
    boolean nat64 = b[0] == 0 && b[1] == 0x64 && b[2] == (byte) 0xff && b[3] == (byte) 0x9b;
    for (int i = 4; nat64 && i < 12; i++) {
      nat64 = b[i] == 0;
    }
    // :: and ::1 are handled as IPv6 wildcard / loopback
    if (zeroPrefix && b[12] == 0 && b[13] == 0 && b[14] == 0) {
      return null;
    }
    return zeroPrefix || nat64 ? literal(Arrays.copyOfRange(b, 12, 16)) : null;
  }

  private static String[] split(@Nullable final String value) {
    if (value == null) {
      return new String[0];
    }
    return Arrays.stream(value.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toArray(String[]::new);
  }

  @Nullable
  private static InetAddress parseLiteral(final String value) {
    // only numeric literals: never trigger a DNS lookup while reading configuration
    if (!value.matches("[0-9a-fA-F:.%\\[\\]]+") || !(value.contains(".") || value.contains(":"))) {
      return null;
    }
    try {
      return InetAddress.getByName(value);
    }
    catch (UnknownHostException e) {
      return null;
    }
  }

  private static InetAddress literal(final byte[] bytes) {
    try {
      return InetAddress.getByAddress(bytes);
    }
    catch (UnknownHostException e) {
      throw new IllegalStateException(e);
    }
  }
}
