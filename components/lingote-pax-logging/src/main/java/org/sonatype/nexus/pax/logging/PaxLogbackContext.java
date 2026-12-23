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

import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.LogbackServiceProvider;
import org.ops4j.pax.logging.logback.internal.Slf4jLogbackMDCAdapter;

/** Provides the LoggerContext owned by the embedded Pax Logging backend. */
public final class PaxLogbackContext
{
  private PaxLogbackContext() {
  }

  public static LoggerContext get() {
    try {
      Class<?> service = Class.forName("org.ops4j.pax.logging.logback.internal.PaxLoggingServiceImpl");
      Field providerField = service.getDeclaredField("logbackServiceProvider");
      providerField.setAccessible(true);
      LogbackServiceProvider provider = (LogbackServiceProvider) providerField.get(null);
      if (provider == null) {
        throw new IllegalStateException("Pax Logging has not initialized its Logback provider");
      }
      return (LoggerContext) provider.getLoggerFactory();
    }
    catch (ReflectiveOperationException e) {
      throw new IllegalStateException("Unable to access the Logback context owned by Pax Logging", e);
    }
  }

  /**
   * Makes log events read the SLF4J MDC. Pax Logging only does this for the contexts it creates itself; the static
   * context we run with keeps a private MDC, which loses user ids and the per-task log discriminator.
   */
  static void bridgeMdc(final LoggerContext context) {
    context.setMDCAdapter(new Slf4jLogbackMDCAdapter());
  }
}
