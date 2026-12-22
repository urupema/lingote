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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import java.util.List;

import org.sonatype.goodies.testsupport.TestSupport;

import org.eclipse.jetty.http.HttpFields;
import org.eclipse.jetty.http.MetaData;
import org.eclipse.jetty.server.HttpChannel;
import org.eclipse.jetty.server.Request;
import org.eclipse.jetty.server.Response;
import org.junit.Test;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Characterizes the request.log line written by the Jetty 9 request log configured from logback-access.xml.
 */
public class RequestLogImpl2Test
    extends TestSupport
{
  private static final String PATTERN =
      "%clientHost %l %user [%date] \"%requestURL\" %statusCode %header{Content-Length} %bytesSent %elapsedTime " +
          "\"%header{User-Agent}\" [%thread]";

  @Test
  public void writesNexusRequestLogLine() throws Exception {
    File dir = util.createTempDir();
    File log = new File(dir, "request.log");
    File config = new File(dir, "logback-access.xml");
    Files.write(config.toPath(), ("<?xml version=\"1.0\"?>\n<configuration>\n" +
        "  <appender name=\"request.logfile\" class=\"ch.qos.logback.core.FileAppender\">\n" +
        "    <File>" + log.getAbsolutePath() + "</File>\n" +
        "    <encoder class=\"org.sonatype.nexus.pax.logging.AccessPatternLayoutEncoder\">\n" +
        "      <pattern>" + PATTERN.replace("\"", "&quot;") + "</pattern>\n" +
        "    </encoder>\n" +
        "  </appender>\n" +
        "  <appender-ref ref=\"request.logfile\"/>\n" +
        "</configuration>\n").getBytes(StandardCharsets.UTF_8));

    Request request = mock(Request.class);
    when(request.getRemoteHost()).thenReturn("10.0.0.7");
    when(request.getAttribute("nexus.user.id")).thenReturn("admin");
    when(request.getMethod()).thenReturn("GET");
    when(request.getRequestURI()).thenReturn("/repository/maven/a.jar");
    when(request.getQueryString()).thenReturn("x=1");
    when(request.getProtocol()).thenReturn("HTTP/1.1");
    when(request.getHeader("Content-Length")).thenReturn(null);
    when(request.getHeader("User-Agent")).thenReturn("curl/8");
    when(request.getHeaderNames()).thenReturn(Collections.enumeration(Collections.singletonList("User-Agent")));
    when(request.getParameterNames()).thenReturn(Collections.emptyEnumeration());
    when(request.getAttributeNames()).thenReturn(Collections.enumeration(Collections.singletonList("nexus.user.id")));
    when(request.getTimeStamp()).thenReturn(System.currentTimeMillis());

    Response response = mock(Response.class);
    HttpChannel channel = mock(HttpChannel.class);
    MetaData.Response committed = mock(MetaData.Response.class);
    when(committed.getStatus()).thenReturn(200);
    when(response.getCommittedMetaData()).thenReturn(committed);
    when(response.getHttpFields()).thenReturn(new HttpFields());
    when(response.getHttpChannel()).thenReturn(channel);
    when(channel.getBytesWritten()).thenReturn(1234L);

    RequestLogImpl2 requestLog = new RequestLogImpl2();
    requestLog.setFileName(config.getAbsolutePath());
    requestLog.setQuiet(true);
    requestLog.start();
    try {
      requestLog.log(request, response);
    }
    finally {
      requestLog.stop();
    }

    List<String> lines = Files.readAllLines(log.toPath(), StandardCharsets.UTF_8);
    assertThat(lines, hasSize(1));
    assertTrue(lines.get(0), lines.get(0).matches(
        "10\\.0\\.0\\.7 - admin \\[\\d{2}/[A-Z][a-z]{2}/\\d{4}:\\d{2}:\\d{2}:\\d{2} [+-]\\d{4}\\] " +
            "\"GET /repository/maven/a\\.jar\\?x=1 HTTP/1\\.1\" 200 - 1234 \\d+ \"curl/8\" \\[" +
            Thread.currentThread().getName() + "\\]"));
  }
}
