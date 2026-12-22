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
package org.sonatype.nexus.repository.maven.internal;

import java.util.HashMap;
import java.util.Map;

import javax.annotation.Nullable;

import org.sonatype.nexus.common.collect.NestedAttributesMap;

import static org.sonatype.nexus.repository.maven.internal.Attributes.P_PACKAGING;
import static org.sonatype.nexus.repository.maven.internal.Attributes.P_POM_DESCRIPTION;
import static org.sonatype.nexus.repository.maven.internal.Attributes.P_POM_NAME;

/**
 * Length bounds for POM-derived component attributes (CVE-2026-77121), applied on write and on every Maven read
 * path that copies them, so values stored before the write-side fix cannot break listings or indexes.
 */
public final class PomAttributeBounds
{
  public static final int MAX_POM_NAME_LENGTH = 1024;

  public static final int MAX_POM_DESCRIPTION_LENGTH = 8192;

  public static final int MAX_POM_PACKAGING_LENGTH = 255;

  private PomAttributeBounds() {
    // no-op
  }

  /**
   * Truncates {@code value} to at most {@code maxLength} chars without leaving a dangling high surrogate.
   */
  public static String bound(final String value, final int maxLength) {
    if (value.length() <= maxLength) {
      return value;
    }
    int end = maxLength;
    if (Character.isHighSurrogate(value.charAt(end - 1))) {
      end--;
    }
    return value.substring(0, end);
  }

  /**
   * Returns the stored attribute as a bounded string, or {@code null} when absent.
   */
  @Nullable
  public static String boundedAttribute(final NestedAttributesMap attributes, final String key, final int maxLength) {
    Object value = attributes.get(key);
    return value == null ? null : bound(value.toString(), maxLength);
  }

  /**
   * Bounded replacements for any stored POM name/description/packaging exceeding its limit; empty when none do.
   */
  public static Map<String, String> oversizedRepairs(final NestedAttributesMap attributes) {
    Map<String, String> repairs = new HashMap<>();
    addRepair(attributes, repairs, P_POM_NAME, MAX_POM_NAME_LENGTH);
    addRepair(attributes, repairs, P_POM_DESCRIPTION, MAX_POM_DESCRIPTION_LENGTH);
    addRepair(attributes, repairs, P_PACKAGING, MAX_POM_PACKAGING_LENGTH);
    return repairs;
  }

  private static void addRepair(
      final NestedAttributesMap attributes,
      final Map<String, String> repairs,
      final String key,
      final int maxLength)
  {
    Object value = attributes.get(key);
    if (value instanceof String && ((String) value).length() > maxLength) {
      repairs.put(key, bound((String) value, maxLength));
    }
  }
}
