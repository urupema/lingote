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
package ch.qos.logback.access.jetty;

import java.io.File;
import java.util.EventListener;
import java.util.Iterator;

import org.sonatype.nexus.pax.logging.access.AccessConfigurator;
import org.sonatype.nexus.pax.logging.access.AccessEvent;

import ch.qos.logback.core.Appender;
import ch.qos.logback.core.ContextBase;
import ch.qos.logback.core.joran.spi.JoranException;
import ch.qos.logback.core.spi.AppenderAttachable;
import ch.qos.logback.core.spi.AppenderAttachableImpl;
import ch.qos.logback.core.status.ErrorStatus;
import ch.qos.logback.core.util.StatusPrinter2;
import org.eclipse.jetty.server.Request;
import org.eclipse.jetty.server.RequestLog;
import org.eclipse.jetty.server.Response;
import org.eclipse.jetty.util.component.LifeCycle;

/**
 * Jetty 12 request log configured from logback-access.xml. Keeps the class name referenced by jetty-requestlog.xml;
 * logback-access 2.x only supports Jakarta servlet containers.
 *
 * @since 3.0
 */
public class RequestLogImpl2
    extends ContextBase
    implements RequestLog, LifeCycle, AppenderAttachable<AccessEvent>
{
  private final AppenderAttachableImpl<AccessEvent> appenders = new AppenderAttachableImpl<>();

  private String fileName;

  private boolean quiet;

  public void setFileName(final String fileName) {
    this.fileName = fileName;
  }

  public void setQuiet(final boolean quiet) {
    this.quiet = quiet;
  }

  @Override
  public void log(final Request request, final Response response) {
    log(request, response, Response.getContentBytesWritten(response));
  }

  void log(final Request request, final Response response, final long bytesSent) {
    appenders.appendLoopOnAppenders(new AccessEvent(request, response, bytesSent));
  }

  @Override
  public void start() {
    setName("LogbackRequestLog");
    File file = fileName == null ? null : new File(fileName);
    if (file == null || !file.isFile()) {
      getStatusManager().add(new ErrorStatus("Could not find logback-access configuration file [" + fileName + "]", this));
    }
    else {
      AccessConfigurator configurator = new AccessConfigurator();
      configurator.setContext(this);
      try {
        configurator.doConfigure(file);
      }
      catch (JoranException e) {
        getStatusManager().add(new ErrorStatus("Failed to configure request log from [" + fileName + "]", this, e));
      }
    }
    if (!quiet) {
      new StatusPrinter2().print(this);
    }
    super.start();
  }

  @Override
  public void stop() {
    appenders.detachAndStopAllAppenders();
    super.stop();
  }

  @Override
  public boolean isRunning() {
    return isStarted();
  }

  @Override
  public boolean isStarting() {
    return false;
  }

  @Override
  public boolean isStopping() {
    return false;
  }

  @Override
  public boolean isStopped() {
    return !isStarted();
  }

  @Override
  public boolean isFailed() {
    return false;
  }

  @Override
  public boolean addEventListener(final EventListener listener) {
    // listeners are not used by the server request log
    return false;
  }

  @Override
  public boolean removeEventListener(final EventListener listener) {
    return false;
  }

  @Override
  public void addAppender(final Appender<AccessEvent> appender) {
    appenders.addAppender(appender);
  }

  @Override
  public Iterator<Appender<AccessEvent>> iteratorForAppenders() {
    return appenders.iteratorForAppenders();
  }

  @Override
  public Appender<AccessEvent> getAppender(final String name) {
    return appenders.getAppender(name);
  }

  @Override
  public boolean isAttached(final Appender<AccessEvent> appender) {
    return appenders.isAttached(appender);
  }

  @Override
  public void detachAndStopAllAppenders() {
    appenders.detachAndStopAllAppenders();
  }

  @Override
  public boolean detachAppender(final Appender<AccessEvent> appender) {
    return appenders.detachAppender(appender);
  }

  @Override
  public boolean detachAppender(final String name) {
    return appenders.detachAppender(name);
  }
}
