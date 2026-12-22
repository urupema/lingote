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
package org.sonatype.nexus.security.internal;

import javax.inject.Named;
import javax.inject.Singleton;

import org.apache.shiro.authc.credential.PasswordService;
import org.apache.shiro.crypto.hash.SimpleHash;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;

/**
 * Legacy {@link PasswordService}.
 *
 * PasswordService for handling legacy passwords (SHA-1 and MD5).
 */
@Named("legacy")
@Singleton
public class LegacyNexusPasswordService
    implements PasswordService
{
  @Override
  public String encryptPassword(final Object plaintextPassword) {
    throw new UnsupportedOperationException();
  }

  @Override
  public boolean passwordsMatch(final Object submittedPlaintext, final String encrypted) {
    //Legacy passwords can be hashed with sha-1 or md5, check both
    return matches("SHA-1", 40, submittedPlaintext, encrypted) ||
        matches("MD5", 32, submittedPlaintext, encrypted);
  }

  private static boolean matches(final String algorithm, final int hashLength,
                                 final Object submittedPlaintext, final String encrypted)
  {
    if (submittedPlaintext == null || encrypted == null || encrypted.length() != hashLength ||
        !encrypted.matches("[0-9a-fA-F]+")) {
      return false;
    }

    String actual = new SimpleHash(algorithm, submittedPlaintext, 1).toHex();
    return MessageDigest.isEqual(
        actual.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.US_ASCII),
        encrypted.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.US_ASCII));
  }
}
