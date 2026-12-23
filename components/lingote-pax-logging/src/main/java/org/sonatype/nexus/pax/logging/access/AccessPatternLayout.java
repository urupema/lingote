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

import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

import org.sonatype.nexus.pax.logging.NexusThreadConverter;
import org.sonatype.nexus.pax.logging.NexusUserIdConverter;

import ch.qos.logback.core.CoreConstants;
import ch.qos.logback.core.pattern.DynamicConverter;
import ch.qos.logback.core.pattern.PatternLayoutBase;

/**
 * Pattern layout for request log lines, supporting the conversion words used by logback-access.xml. The line end is
 * implied, as in logback-access.
 *
 * @since 3.0
 */
public class AccessPatternLayout
    extends PatternLayoutBase<AccessEvent>
{
  private static final Map<String, Supplier<DynamicConverter>> CONVERTERS = new HashMap<>();

  static {
    put(() -> new AccessConverter((e, o) -> e.getRemoteHost()), "h", "clientHost");
    put(() -> new AccessConverter((e, o) -> AccessEvent.NA), "l");
    put(NexusUserIdConverter::new, "u", "user");
    put(AccessConverter.Date::new, "t", "date");
    put(() -> new AccessConverter((e, o) -> e.getRequestURL()), "r", "requestURL");
    put(() -> new AccessConverter((e, o) -> Integer.toString(e.getStatusCode())), "s", "statusCode");
    put(() -> new AccessConverter((e, o) -> e.getRequestHeader(o)), "i", "header");
    put(() -> new AccessConverter((e, o) -> Long.toString(e.getBytesSent())), "b", "B", "bytesSent");
    put(() -> new AccessConverter((e, o) -> Long.toString(e.getElapsedTime())), "D", "elapsedTime");
    put(NexusThreadConverter::new, "I", "thread");
    put(() -> new AccessConverter((e, o) -> e.getAttribute(o)), "reqAttribute");
  }

  private static void put(final Supplier<DynamicConverter> converter, final String... words) {
    for (String word : words) {
      CONVERTERS.put(word, converter);
    }
  }

  @Override
  protected Map<String, Supplier<DynamicConverter>> getDefaultConverterSupplierMap() {
    return CONVERTERS;
  }

  @Override
  public Map<String, String> getDefaultConverterMap() {
    return new HashMap<>();
  }

  @Override
  public String doLayout(final AccessEvent event) {
    return isStarted() ? writeLoopOnConverters(event) + CoreConstants.LINE_SEPARATOR : null;
  }
}
