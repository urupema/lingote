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

import java.net.InetAddress;
import java.net.UnknownHostException;

import org.sonatype.goodies.testsupport.TestSupport;

import org.junit.Test;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;

/**
 * CVE-2026-0600: proxy repository remote address policy.
 */
public class RemoteAddressPolicyTest
    extends TestSupport
{
  private static InetAddress ip(final String literal) throws UnknownHostException {
    return InetAddress.getByName(literal);
  }

  private static RemoteAddressPolicy restricted(final String ips, final String domains) {
    return new RemoteAddressPolicy(false, ips, domains, host -> {
      switch (host) {
        case "metadata.example":
          return new InetAddress[]{ip("203.0.113.10"), ip("169.254.169.254")};
        case "internal.example":
          return new InetAddress[]{ip("10.1.2.3")};
        case "public.example":
          return new InetAddress[]{ip("203.0.113.10")};
        default:
          throw new UnknownHostException(host);
      }
    });
  }

  @Test
  public void injectedDefaultDeniesPrivateNetworks() throws Exception {
    // mirrors the @Named default of the injection constructor: nexus.proxy.allowPrivateNetworks unset
    java.lang.reflect.Constructor<RemoteAddressPolicy> ctor =
        RemoteAddressPolicy.class.getConstructor(boolean.class, String.class, String.class);
    javax.inject.Named named = (javax.inject.Named) ctor.getParameterAnnotations()[0][0];
    assertThat(named.value(), org.hamcrest.Matchers.is("${nexus.proxy.allowPrivateNetworks:-false}"));

    RemoteAddressPolicy policy = new RemoteAddressPolicy(false, "", "");
    assertThat(policy.isAllowPrivateNetworks(), org.hamcrest.Matchers.is(false));
    assertThat(policy.check("localhost", ip("127.0.0.1")), containsString("loopback"));
    assertThat(policy.check("repo.internal", ip("10.0.0.5")), containsString("private"));
    assertThat(policy.check("h", ip("203.0.113.10")), nullValue());
  }

  @Test
  public void optInKeepsPrivateNetworksButAlwaysBlocksMetadata() throws Exception {
    RemoteAddressPolicy policy = new RemoteAddressPolicy(true, "", "", InetAddress::getAllByName);
    assertThat(policy.check("repo.internal", ip("10.0.0.5")), nullValue());
    assertThat(policy.check("localhost", ip("127.0.0.1")), nullValue());
    assertThat(policy.check("x", ip("169.254.169.254")), containsString("metadata"));
    assertThat(policy.check("x", ip("fd00:ec2::254")), containsString("metadata"));
  }

  @Test
  public void restrictedConfigurationBlocksLocalAndPrivateRanges() throws Exception {
    RemoteAddressPolicy policy = restricted("", "");
    for (String literal : new String[]{"127.0.0.1", "0.0.0.0", "10.0.0.1", "172.16.0.1", "192.168.1.1",
        "169.254.1.1", "::1", "fe80::1", "fc00::1", "fd12:3456::1", "::ffff:127.0.0.1", "224.0.0.1",
        "0.1.2.3", "100.64.0.1", "::127.0.0.1", "64:ff9b::a00:1", "64:ff9b::7f00:1"}) {
      assertThat(literal, policy.check("h", ip(literal)), notNullValue());
    }
    assertThat(policy.check("h", ip("203.0.113.10")), nullValue());
    assertThat(policy.check("h", ip("2001:db8::1")), nullValue());
  }

  @Test
  public void allowListsArePreciseAndNeverCoverMetadata() throws Exception {
    RemoteAddressPolicy policy = restricted(" 10.1.2.3 ,169.254.169.254", "Nexus.Internal ");
    assertThat(policy.check("anything", ip("10.1.2.3")), nullValue());
    assertThat(policy.check("anything", ip("10.1.2.4")), notNullValue());
    assertThat(policy.check("nexus.internal", ip("192.168.0.9")), nullValue());
    assertThat(policy.check("other.internal", ip("192.168.0.9")), notNullValue());
    assertThat(policy.check("nexus.internal", ip("169.254.169.254")), containsString("metadata"));
    assertThat(policy.check("anything", ip("169.254.169.254")), containsString("metadata"));
  }

  @Test
  public void embeddedMetadataAddressIsBlockedEvenWhenPrivateNetworksAllowed() throws Exception {
    RemoteAddressPolicy policy = new RemoteAddressPolicy(true, "", "", InetAddress::getAllByName);
    assertThat(policy.check("x", ip("::ffff:169.254.169.254")), containsString("metadata"));
    assertThat(policy.check("x", ip("::169.254.169.254")), containsString("metadata"));
    assertThat(policy.check("x", ip("64:ff9b::a9fe:a9fe")), containsString("metadata"));
    assertThat(policy.check("x", ip("64:ff9b::cb00:710a")), nullValue());
  }

  @Test
  public void resolvedHostIsRejectedWhenAnyAddressIsDisallowed() {
    RemoteAddressPolicy policy = restricted("", "");
    assertThat(policy.checkResolved("public.example"), nullValue());
    assertThat(policy.checkResolved("metadata.example"), containsString("metadata"));
    assertThat(policy.checkResolved("internal.example"), notNullValue());
    assertThat(policy.checkResolved("unknown.example"), containsString("resolve"));
  }
}
