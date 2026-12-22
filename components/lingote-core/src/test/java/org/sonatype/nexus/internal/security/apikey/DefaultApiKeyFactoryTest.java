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
package org.sonatype.nexus.internal.security.apikey;

import java.util.UUID;

import org.sonatype.goodies.testsupport.TestSupport;
import org.sonatype.nexus.crypto.RandomBytesGenerator;

import org.apache.shiro.subject.SimplePrincipalCollection;
import org.junit.Test;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link DefaultApiKeyFactory} entropy (CVE-2026-11403).
 */
public class DefaultApiKeyFactoryTest
    extends TestSupport
{
  private final SimplePrincipalCollection principals = new SimplePrincipalCollection("admin", "default");

  @Test
  public void requestsAtLeast128BitsOfRandomness() {
    RandomBytesGenerator random = mock(RandomBytesGenerator.class);
    when(random.generate(16)).thenReturn(new byte[16]);

    new DefaultApiKeyFactory(random).makeApiKey(principals);

    verify(random).generate(16);
  }

  @Test
  public void keyIsDerivedOnlyFromRandomBytesAsVersion4Uuid() {
    byte[] bytes = new byte[16];
    for (int i = 0; i < bytes.length; i++) {
      bytes[i] = (byte) (i * 17 + 3);
    }
    RandomBytesGenerator random = mock(RandomBytesGenerator.class);
    when(random.generate(16)).thenReturn(bytes);

    String a = new String(new DefaultApiKeyFactory(random).makeApiKey(principals));
    String b = new String(new DefaultApiKeyFactory(random).makeApiKey(new SimplePrincipalCollection("other", "x")));

    UUID uuid = UUID.fromString(a);
    assertThat(uuid.version(), is(4));
    assertThat(uuid.variant(), is(2));
    assertThat(a.length(), is(36));
    // principal must not influence the key; randomness alone determines it
    assertThat(a, is(b));
  }

  @Test
  public void distinctRandomBytesProduceDistinctKeys() {
    RandomBytesGenerator random = mock(RandomBytesGenerator.class);
    byte[] other = new byte[16];
    other[15] = 1;
    when(random.generate(16)).thenReturn(new byte[16], other);

    DefaultApiKeyFactory factory = new DefaultApiKeyFactory(random);
    assertThat(new String(factory.makeApiKey(principals)), not(new String(factory.makeApiKey(principals))));
  }
}
