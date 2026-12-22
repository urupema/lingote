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
package org.sonatype.nexus.logging.task;

import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.FrameworkUtil;
import org.osgi.framework.ServiceReference;

import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.LogbackServiceProvider;

/**
 * Returns the Logback context registered by the embedded Pax Logging bundle. Under Pax Logging,
 * {@code LoggerFactory.getILoggerFactory()} returns the Pax facade, not a Logback context.
 *
 * @since 3.76
 */
public final class LogbackContextHolder
{
  private static volatile LoggerContext standaloneContext;

  private LogbackContextHolder() {
  }

  public static LoggerContext get() {
    Bundle bundle = FrameworkUtil.getBundle(LogbackContextHolder.class);
    if (bundle == null) {
      return getStandaloneContext();
    }
    return get(bundle.getBundleContext());
  }

  static LoggerContext get(BundleContext bundleContext) {
    ServiceReference<LoggerContext> reference = bundleContext.getServiceReference(LoggerContext.class);
    if (reference == null) {
      throw new IllegalStateException("Pax Logging Logback context service is not registered");
    }
    LoggerContext context = bundleContext.getService(reference);
    if (context == null) {
      throw new IllegalStateException("Pax Logging Logback context service is unavailable");
    }
    return context;
  }

  private static LoggerContext getStandaloneContext() {
    if (standaloneContext == null) {
      synchronized (LogbackContextHolder.class) {
        if (standaloneContext == null) {
          LogbackServiceProvider provider = new LogbackServiceProvider();
          provider.initialize();
          standaloneContext = (LoggerContext) provider.getLoggerFactory();
        }
      }
    }
    return standaloneContext;
  }
}
