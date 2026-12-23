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

import org.sonatype.goodies.testsupport.TestSupport;

import junitparams.JUnitParamsRunner;
import junitparams.Parameters;
import org.eclipse.jetty.http.HttpFields;
import org.eclipse.jetty.http.HttpHeader;
import org.eclipse.jetty.http.HttpURI;
import org.eclipse.jetty.server.ConnectionMetaData;
import org.eclipse.jetty.server.Request;
import org.eclipse.jetty.server.ServerConnector;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.sameInstance;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@RunWith(JUnitParamsRunner.class)
public class NexusRequestCustomizerTest
    extends TestSupport
{
  private NexusRequestCustomizer underTest;

  @Mock
  private ServerConnector connector;

  @Mock
  private ConnectionMetaData connectionMetaData;

  @Mock
  private HttpURI httpURI;

  @Mock
  private Request request;

  @Before
  public void setUp() {
    underTest = new NexusRequestCustomizer("", 8081, 8443);
    when(request.getHeaders()).thenReturn(HttpFields.build().put(HttpHeader.HOST, "test.localhost"));
    when(request.getHttpURI()).thenReturn(httpURI);
    when(request.getConnectionMetaData()).thenReturn(connectionMetaData);
    when(connectionMetaData.getConnector()).thenReturn(connector);
  }

  @Test
  public void testNullPath() {
    when(httpURI.getPath()).thenReturn(null);

    assertThat(underTest.customize(request, HttpFields.build()), sameInstance(request));
    verify(request, never()).getConnectionMetaData();
  }

  @Test
  public void testCheckForLocalPortAndNotExternal() {
    when(httpURI.getPath()).thenReturn("/v2/");

    underTest.customize(request, HttpFields.build());

    verify(connector).getLocalPort();
    verify(httpURI, never()).getPort();
  }

  @Test
  public void testProcessOnlyRequestOnJettyPort() {
    DockerSubdomainRepositoryMapping.put("test", "docker-repo");
    when(request.getHttpURI()).thenReturn(HttpURI.from("http://test:8081/v2/"));

    when(connector.getLocalPort()).thenReturn(-1);
    assertThat(underTest.customize(request, HttpFields.build()), sameInstance(request));

    when(connector.getLocalPort()).thenReturn(8081);
    assertThat(underTest.customize(request, HttpFields.build()).getHttpURI().getPath(),
        is("/repository/docker-repo/v2/"));

    when(connector.getLocalPort()).thenReturn(8443);
    assertThat(underTest.customize(request, HttpFields.build()).getHttpURI().getPath(),
        is("/repository/docker-repo/v2/"));
  }

  @Test
  @Parameters({
      // docker subdomain requests
      "/v2/, , /repository/docker-repo/v2/",
      "/v2/token, , /repository/docker-repo/v2/token",
      "/v2/, /context, /context/repository/docker-repo/v2/",
      "/v2/token, /context, /context/repository/docker-repo/v2/token",
      // docker behind reverse proxy token requests
      "/repository/docker-repo/repository/docker-repo/v2/token, , /repository/docker-repo/v2/token",
      "/context/repository/docker-repo/context/repository/docker-repo/v2/token, /context, /context/repository/docker-repo/v2/token"
  })
  public void testRequestCustomization(
      final String incomingRequestPath,
      final String contextPath,
      final String expectedPath)
  {
    underTest = new NexusRequestCustomizer(contextPath, 8081, 8443);
    DockerSubdomainRepositoryMapping.put("test", "docker-repo");
    when(connector.getLocalPort()).thenReturn(8081);
    when(request.getHttpURI()).thenReturn(HttpURI.from("http://localhost:8081" + incomingRequestPath + "?q=1"));

    HttpURI actual = underTest.customize(request, HttpFields.build()).getHttpURI();

    assertThat(actual.getPath(), is(expectedPath));
    assertThat(actual.getQuery(), is("q=1"));
  }
}
