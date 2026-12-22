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
package org.sonatype.nexus.pax.logging.access;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.function.BiFunction;

import ch.qos.logback.core.pattern.DynamicConverter;

/**
 * Converts one field of an {@link AccessEvent}; the optional first option is passed to the field reader.
 *
 * @since 3.0
 */
public class AccessConverter
    extends DynamicConverter<AccessEvent>
{
  public static final String DEFAULT_DATE_PATTERN = "dd/MMM/yyyy:HH:mm:ss Z";

  private final BiFunction<AccessEvent, String, String> field;

  public AccessConverter(final BiFunction<AccessEvent, String, String> field) {
    this.field = field;
  }

  @Override
  public String convert(final AccessEvent event) {
    return field.apply(event, getFirstOption());
  }

  /**
   * Formats the event time; the optional first option is a {@link DateTimeFormatter} pattern.
   */
  public static class Date
      extends DynamicConverter<AccessEvent>
  {
    private DateTimeFormatter formatter;

    @Override
    public void start() {
      String pattern = getFirstOption() == null ? DEFAULT_DATE_PATTERN : getFirstOption();
      formatter = DateTimeFormatter.ofPattern(pattern, Locale.US).withZone(ZoneId.systemDefault());
      super.start();
    }

    @Override
    public String convert(final AccessEvent event) {
      return formatter.format(Instant.ofEpochMilli(event.getTimeStamp()));
    }
  }
}
