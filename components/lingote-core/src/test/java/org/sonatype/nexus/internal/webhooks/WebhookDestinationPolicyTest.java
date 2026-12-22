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
import java.net.URI;
import java.net.UnknownHostException;

import org.sonatype.goodies.testsupport.TestSupport;
import org.sonatype.nexus.internal.webhooks.WebhookDestinationPolicy.BlockedDestinationException;

import org.junit.Test;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.Assert.assertThrows;

/**
 * Tests {@link WebhookDestinationPolicy}.
 */
public class WebhookDestinationPolicyTest
    extends TestSupport
{
  private final WebhookDestinationPolicy strict = new WebhookDestinationPolicy(false);

  private final WebhookDestinationPolicy lenient = new WebhookDestinationPolicy(true);

  private static InetAddress ip(final String literal) throws UnknownHostException {
    return InetAddress.getByName(literal);
  }

  @Test
  public void alwaysRefusedAddresses() throws Exception {
    String[] refused = {
        "0.0.0.0", "127.0.0.1", "127.1.2.3", "169.254.169.254", "169.254.0.1", "224.0.0.1", "255.255.255.255",
        "240.0.0.1", "192.0.0.1", "198.18.0.1", "100.100.100.200", "168.63.129.16",
        "::", "::1", "::ffff:127.0.0.1", "::ffff:169.254.169.254", "::127.0.0.1", "fe80::1", "ff02::1",
        "fd00:ec2::254", "64:ff9b::7f00:1", "64:ff9b::a9fe:a9fe", "2002:7f00:1::", "2002:a9fe:a9fe::",
        "2001:0:4136:e378:8000:63bf:3fff:fdd2", "2001:db8::1"
    };
    for (String literal : refused) {
      assertThat(literal, strict.isPermitted(ip(literal)), is(false));
      assertThat(literal, lenient.isPermitted(ip(literal)), is(false));
    }
  }

  @Test
  public void privateAddressesRefusedUnlessAllowed() throws Exception {
    String[] internal = {"10.0.0.1", "172.16.0.1", "172.31.255.255", "192.168.1.1", "100.64.0.1", "fc00::1",
        "fd12:3456::1", "fec0::1", "::ffff:10.0.0.1", "2002:c0a8:101::"};
    for (String literal : internal) {
      assertThat(literal, strict.isPermitted(ip(literal)), is(false));
      assertThat(literal, lenient.isPermitted(ip(literal)), is(true));
    }
  }

  @Test
  public void publicAddressesPermitted() throws Exception {
    String[] external = {"8.8.8.8", "93.184.216.34", "172.32.0.1", "100.128.0.1", "2606:4700::1111",
        "::ffff:8.8.8.8", "64:ff9b::808:808"};
    for (String literal : external) {
      assertThat(literal, strict.isPermitted(ip(literal)), is(true));
    }
  }

  @Test
  public void checkUrlRejectsBadSchemesAndMissingHost() {
    WebhookDestinationPolicy.Resolver resolver = host -> new InetAddress[]{ip("8.8.8.8")};
    assertThrows(BlockedDestinationException.class, () -> strict.checkUrl(new URI("file:///etc/passwd"), resolver));
    assertThrows(BlockedDestinationException.class, () -> strict.checkUrl(new URI("gopher://h/"), resolver));
    assertThrows(BlockedDestinationException.class, () -> strict.checkUrl(new URI("relative"), resolver));
  }

  @Test
  public void checkUrlRefusesWhenAnyResolvedAddressIsRefused() {
    WebhookDestinationPolicy.Resolver mixed = host -> new InetAddress[]{ip("8.8.8.8"), ip("127.0.0.1")};
    assertThrows(BlockedDestinationException.class,
        () -> strict.checkUrl(new URI("https://hooks.example.test/x"), mixed));
  }

  @Test
  public void checkUrlFailsClosedWhenUnresolvable() {
    WebhookDestinationPolicy.Resolver none = host -> {
      throw new UnknownHostException(host);
    };
    assertThrows(UnknownHostException.class, () -> strict.checkUrl(new URI("https://nowhere.test/"), none));
  }

  @Test
  public void checkUrlJudgesAlternateLiteralSpellingsByAddress() {
    // real JDK resolution of IPv6 literals; IPv4-mapped loopback must not slip through
    assertThrows(BlockedDestinationException.class,
        () -> strict.checkUrl(new URI("http://[::ffff:7f00:1]/"), InetAddress::getAllByName));
    assertThrows(BlockedDestinationException.class,
        () -> strict.checkUrl(new URI("http://[0:0:0:0:0:0:0:1]:8081/"), InetAddress::getAllByName));
  }
}
