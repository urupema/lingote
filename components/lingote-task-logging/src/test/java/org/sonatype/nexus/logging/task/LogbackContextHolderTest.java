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

import org.sonatype.goodies.testsupport.TestSupport;

import org.osgi.framework.BundleContext;
import org.osgi.framework.ServiceReference;
import ch.qos.logback.classic.LoggerContext;
import org.junit.Test;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class LogbackContextHolderTest
    extends TestSupport
{
  @Test
  public void returnsTheContextRegisteredByPaxLogging() {
    BundleContext bundleContext = mock(BundleContext.class);
    @SuppressWarnings("unchecked")
    ServiceReference<LoggerContext> reference = mock(ServiceReference.class);
    LoggerContext context = new LoggerContext();
    context.start();
    when(bundleContext.getServiceReference(LoggerContext.class)).thenReturn(reference);
    when(bundleContext.getService(reference)).thenReturn(context);

    assertThat(LogbackContextHolder.get(bundleContext), sameInstance(context));
    assertTrue(context.isStarted());
    assertThat(context.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME), notNullValue());
    context.stop();
  }
}
