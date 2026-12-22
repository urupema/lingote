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
package org.sonatype.nexus.capability;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import org.sonatype.nexus.formfields.FormField;
import org.sonatype.nexus.formfields.PasswordFormField;

/**
 * Identifies capability properties holding secrets (password-like names or {@link PasswordFormField} fields),
 * so read surfaces mask them and updates keep the stored value when masked or omitted.
 *
 * @since 3.76.1
 */
public final class CapabilitySecrets
{
  private CapabilitySecrets() {
  }

  public static boolean isSecret(
      final String key,
      @Nullable final Capability capability,
      @Nullable final CapabilityDescriptor descriptor)
  {
    if (key == null) {
      return false;
    }
    if (capability != null && capability.isPasswordProperty(key)) {
      return true;
    }
    List<FormField> fields = descriptor == null ? null : descriptor.formFields();
    return fields != null && fields.stream()
        .anyMatch(field -> field instanceof PasswordFormField && key.equals(field.getId()));
  }

  /**
   * Restores stored secrets into submitted properties: a secret submitted as the placeholder, or omitted,
   * keeps its stored value. Other properties are taken as submitted.
   */
  public static Map<String, String> restore(
      final Map<String, String> submitted,
      final Map<String, String> stored,
      final Predicate<String> isPlaceholder,
      @Nullable final Capability capability,
      @Nullable final CapabilityDescriptor descriptor)
  {
    Map<String, String> current = stored == null ? Map.of() : stored;
    Map<String, String> result = new HashMap<>();
    submitted.forEach((key, value) -> {
      if (key != null && value != null) {
        result.put(key, isPlaceholder.test(value) ? current.get(key) : value);
      }
    });
    current.forEach((key, value) -> {
      if (value != null && !result.containsKey(key) && isSecret(key, capability, descriptor)) {
        result.put(key, value);
      }
    });
    result.values().removeIf(Objects::isNull);
    return result;
  }
}
