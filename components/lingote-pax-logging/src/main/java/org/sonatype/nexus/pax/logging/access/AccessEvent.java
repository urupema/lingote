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

import org.eclipse.jetty.http.HttpURI;
import org.eclipse.jetty.server.Request;
import org.eclipse.jetty.server.Response;
import org.eclipse.jetty.util.NanoTime;

/**
 * Snapshot of one completed Jetty 12 request, taken when the request log is written.
 *
 * @since 3.0
 */
public class AccessEvent
{
  public static final String NA = "-";

  private final Request request;

  private final long timeStamp;

  private final long elapsedTime;

  private final String threadName;

  private final int statusCode;

  private final long bytesSent;

  public AccessEvent(final Request request, final Response response, final long bytesSent) {
    this.request = request;
    this.timeStamp = System.currentTimeMillis();
    this.elapsedTime = NanoTime.millisSince(request.getBeginNanoTime());
    this.threadName = Thread.currentThread().getName();
    this.statusCode = response.getStatus();
    this.bytesSent = bytesSent;
  }

  public long getTimeStamp() {
    return timeStamp;
  }

  public String getThreadName() {
    return threadName;
  }

  public String getRemoteHost() {
    return orNa(Request.getRemoteAddr(request));
  }

  public String getRequestURL() {
    HttpURI uri = request.getHttpURI();
    return request.getMethod() + " " + uri.getPathQuery() + " " + request.getConnectionMetaData().getProtocol();
  }

  public String getRequestHeader(final String name) {
    return orNa(name == null ? null : request.getHeaders().get(name));
  }

  public String getAttribute(final String name) {
    Object value = request.getAttribute(name);
    return value == null ? NA : value.toString();
  }

  public int getStatusCode() {
    return statusCode;
  }

  public long getBytesSent() {
    return bytesSent;
  }

  public long getElapsedTime() {
    return elapsedTime;
  }

  private static String orNa(final String value) {
    return value == null ? NA : value;
  }
}
