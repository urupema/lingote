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
package org.sonatype.nexus.pax.logging;

import java.lang.reflect.Field;

import org.sonatype.goodies.testsupport.TestSupport;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.LogbackServiceProvider;
import ch.qos.logback.classic.spi.LoggingEvent;
import org.junit.Test;
import org.slf4j.MDC;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.hasEntry;
import static org.hamcrest.Matchers.sameInstance;

public class PaxLogbackContextTest
    extends TestSupport
{
  @Test
  public void returnsTheContextOwnedByPaxLogging() throws Exception {
    Class<?> service = Class.forName("org.ops4j.pax.logging.logback.internal.PaxLoggingServiceImpl");
    Field field = service.getDeclaredField("logbackServiceProvider");
    field.setAccessible(true);
    Object previous = field.get(null);
    LogbackServiceProvider provider = new LogbackServiceProvider();
    provider.initialize();
    try {
      field.set(null, provider);

      assertThat(PaxLogbackContext.get(), sameInstance((LoggerContext) provider.getLoggerFactory()));
    }
    finally {
      field.set(null, previous);
      ((LoggerContext) provider.getLoggerFactory()).stop();
    }
  }

  /**
   * The static Logback context starts with a private MDC adapter, so user ids and task log names put into the SLF4J
   * MDC would never reach a log event.
   */
  @Test
  public void logEventsSeeTheSlf4jMdc() {
    LogbackServiceProvider provider = new LogbackServiceProvider();
    provider.initialize();
    LoggerContext context = (LoggerContext) provider.getLoggerFactory();
    MDC.put("userId", "admin");
    try {
      PaxLogbackContext.bridgeMdc(context);

      LoggingEvent event = new LoggingEvent("fqcn", context.getLogger("test"), Level.INFO, "message", null, null);
      assertThat(event.getMDCPropertyMap(), hasEntry("userId", "admin"));
    }
    finally {
      MDC.remove("userId");
      context.stop();
    }
  }
}
