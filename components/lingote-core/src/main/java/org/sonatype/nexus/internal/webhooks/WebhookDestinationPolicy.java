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
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.Locale;

import static com.google.common.base.Preconditions.checkNotNull;

/**
 * Decides which network destinations a webhook callback may reach.
 *
 * Decisions are made on resolved {@link InetAddress} bytes, never on URL text, so alternate literal spellings
 * (decimal, octal, IPv4-mapped IPv6, ...) are judged by the address they actually denote.
 *
 * Always refused: unspecified, loopback, link-local (incl. cloud metadata 169.254.169.254), multicast, reserved,
 * documentation/benchmark ranges, well-known metadata endpoints, and IPv6 forms that embed a refused IPv4 address.
 * Refused unless {@code allowPrivateNetworks}: RFC1918, carrier-grade NAT (100.64/10), IPv6 ULA (fc00::/7) and
 * deprecated site-local (fec0::/10).
 */
class WebhookDestinationPolicy
{
  /**
   * Raised when a webhook destination is refused.
   */
  static class BlockedDestinationException
      extends IOException
  {
    BlockedDestinationException(final String message) {
      super(message);
    }
  }

  /**
   * Resolves a host name to every address it may connect to.
   */
  @FunctionalInterface
  interface Resolver
  {
    InetAddress[] resolve(String host) throws UnknownHostException;
  }

  private enum Verdict
  {
    PUBLIC, PRIVATE, BLOCKED
  }

  private final boolean allowPrivateNetworks;

  WebhookDestinationPolicy(final boolean allowPrivateNetworks) {
    this.allowPrivateNetworks = allowPrivateNetworks;
  }

  boolean isPermitted(final InetAddress address) {
    Verdict verdict = classify(checkNotNull(address));
    return verdict == Verdict.PUBLIC || (verdict == Verdict.PRIVATE && allowPrivateNetworks);
  }

  void checkAddress(final String host, final InetAddress address) throws BlockedDestinationException {
    if (!isPermitted(address)) {
      throw new BlockedDestinationException(
          "Webhook destination " + host + " resolves to a refused address " + address.getHostAddress());
    }
  }

  /**
   * Validates URL shape and every address the host currently resolves to. Fails closed when the host cannot be
   * resolved. This is a pre-flight check only; the connect-time check guards against DNS answers changing later.
   */
  void checkUrl(final URI url, final Resolver resolver) throws IOException {
    checkNotNull(url);
    String scheme = url.getScheme() == null ? null : url.getScheme().toLowerCase(Locale.ROOT);
    if (!"http".equals(scheme) && !"https".equals(scheme)) {
      throw new BlockedDestinationException("Webhook URL must use http or https: " + url);
    }
    String host = url.getHost();
    if (host == null || host.isEmpty()) {
      throw new BlockedDestinationException("Webhook URL has no host: " + url);
    }
    InetAddress[] addresses = resolver.resolve(host);
    if (addresses == null || addresses.length == 0) {
      throw new UnknownHostException(host);
    }
    for (InetAddress address : addresses) {
      checkAddress(host, address);
    }
  }

  private static Verdict classify(final InetAddress address) {
    byte[] b = address.getAddress();
    if (address instanceof Inet4Address || b.length == 4) {
      return classifyV4(b, 0);
    }
    if (address instanceof Inet6Address && b.length == 16) {
      return classifyV6(b);
    }
    return Verdict.BLOCKED;
  }

  private static Verdict classifyV4(final byte[] b, final int off) {
    int a0 = b[off] & 0xff;
    int a1 = b[off + 1] & 0xff;
    int a2 = b[off + 2] & 0xff;
    int a3 = b[off + 3] & 0xff;

    if (a0 == 0 || a0 == 127 || a0 >= 224) {
      return Verdict.BLOCKED; // this-network, loopback, multicast, reserved, broadcast
    }
    if (a0 == 169 && a1 == 254) {
      return Verdict.BLOCKED; // link-local incl. 169.254.169.254 metadata
    }
    if (a0 == 192 && a1 == 0 && (a2 == 0 || a2 == 2)) {
      return Verdict.BLOCKED; // IETF protocol assignments, TEST-NET-1
    }
    if ((a0 == 198 && (a1 == 18 || a1 == 19)) || (a0 == 198 && a1 == 51 && a2 == 100)
        || (a0 == 203 && a1 == 0 && a2 == 113)) {
      return Verdict.BLOCKED; // benchmarking, TEST-NET-2, TEST-NET-3
    }
    if ((a0 == 100 && a1 == 100 && a2 == 100 && a3 == 200) || (a0 == 168 && a1 == 63 && a2 == 129 && a3 == 16)) {
      return Verdict.BLOCKED; // Alibaba metadata, Azure wire server
    }
    if (a0 == 10 || (a0 == 172 && a1 >= 16 && a1 <= 31) || (a0 == 192 && a1 == 168)
        || (a0 == 100 && a1 >= 64 && a1 <= 127)) {
      return Verdict.PRIVATE; // RFC1918, carrier-grade NAT
    }
    return Verdict.PUBLIC;
  }

  private static Verdict classifyV6(final byte[] b) {
    int w0 = ((b[0] & 0xff) << 8) | (b[1] & 0xff);
    int w1 = ((b[2] & 0xff) << 8) | (b[3] & 0xff);

    if (allZero(b, 0, 10)) {
      int w5 = ((b[10] & 0xff) << 8) | (b[11] & 0xff);
      if (w5 == 0xffff) {
        return classifyV4(b, 12); // IPv4-mapped
      }
      if (w5 == 0) {
        // ::, ::1 and deprecated IPv4-compatible forms
        return allZero(b, 12, 15) ? Verdict.BLOCKED : classifyV4(b, 12);
      }
    }
    if (w0 == 0x0064 && w1 == 0xff9b && allZero(b, 4, 12)) {
      return classifyV4(b, 12); // NAT64 well-known prefix
    }
    if (w0 == 0x2002) {
      return classifyV4(b, 2); // 6to4 embeds IPv4 in bits 16..47
    }
    if (w0 == 0x2001 && w1 == 0x0000) {
      return Verdict.BLOCKED; // Teredo, embeds an obfuscated IPv4 relay
    }
    if (w0 == 0x2001 && w1 == 0x0db8) {
      return Verdict.BLOCKED; // documentation
    }
    if (w0 == 0x0100 && allZero(b, 2, 8)) {
      return Verdict.BLOCKED; // discard-only
    }
    if ((w0 & 0xff00) == 0xff00) {
      return Verdict.BLOCKED; // multicast
    }
    if ((w0 & 0xffc0) == 0xfe80) {
      return Verdict.BLOCKED; // link-local
    }
    if (w0 == 0xfd00 && w1 == 0x0ec2) {
      return Verdict.BLOCKED; // AWS IMDS IPv6 range fd00:ec2::/32
    }
    if ((w0 & 0xfe00) == 0xfc00 || (w0 & 0xffc0) == 0xfec0) {
      return Verdict.PRIVATE; // unique-local, deprecated site-local
    }
    return Verdict.PUBLIC;
  }

  private static boolean allZero(final byte[] b, final int from, final int toExclusive) {
    for (int i = from; i < toExclusive; i++) {
      if (b[i] != 0) {
        return false;
      }
    }
    return true;
  }
}
