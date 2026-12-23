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
package org.sonatype.nexus.bootstrap.jetty;

import java.util.function.Supplier;

import com.codahale.metrics.SharedMetricRegistries;
import io.dropwizard.metrics.jetty12.AbstractInstrumentedHandler;
import org.eclipse.jetty.server.Handler;
import org.eclipse.jetty.server.Request;
import org.eclipse.jetty.server.Response;

/**
 * Request metrics around the Nexus web application (Jetty 12 core handler).
 *
 * Async suspend/dispatch metrics are not tracked: the EE8 environment has no upstream metrics integration.
 */
public final class InstrumentedHandler
    extends AbstractInstrumentedHandler
{
  public InstrumentedHandler(final Supplier<Handler> delegate) {
    super(SharedMetricRegistries.getOrCreate("nexus"));
    setHandler(delegate.get());
  }

  @Override
  protected void setupServletListeners(final Request request, final Response response) {
    // no EE8 async listeners
  }

  @Override
  protected boolean isSuspended(final Request request, final Response response) {
    return false;
  }
}
