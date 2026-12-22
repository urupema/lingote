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
package org.sonatype.nexus.security.authc;

/**
 * An event fired when the user's password has changed.
 *
 * @since 3.13
 */
public class UserPasswordChanged
{
  private final String userId;

  private final String source;

  private final boolean clearCache;

  public UserPasswordChanged(final String userId) {
    this(userId, true);
  }

  public UserPasswordChanged(final String userId, final boolean clearCache) {
    this(userId, null, clearCache);
  }

  /**
   * @param source UserManager source owning the user, or {@code null} when unknown
   */
  public UserPasswordChanged(final String userId, final String source, final boolean clearCache) {
    this.userId = userId;
    this.source = source;
    this.clearCache = clearCache;
  }

  public String getUserId() {
    return userId;
  }

  /**
   * @return UserManager source owning the user, or {@code null} when unknown
   */
  public String getSource() {
    return source;
  }

  public boolean isClearCache() {
    return clearCache;
  }
}
