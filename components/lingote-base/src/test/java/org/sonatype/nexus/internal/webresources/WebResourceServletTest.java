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
package org.sonatype.nexus.internal.webresources;

import java.io.ByteArrayInputStream;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import org.sonatype.goodies.common.Time;
import org.sonatype.goodies.testsupport.TestSupport;
import org.sonatype.nexus.internal.web.EnvironmentFilter;
import org.sonatype.nexus.servlet.XFrameOptions;
import org.sonatype.nexus.webresources.WebResource;
import org.sonatype.nexus.webresources.WebResourceService;

import org.junit.Before;
import org.junit.Test;
import org.mockito.Mock;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class WebResourceServletTest
    extends TestSupport
{
  @Mock
  WebResourceService webResources;

  @Mock
  XFrameOptions xFrameOptions;

  @Mock
  WebResource resource;

  @Mock
  HttpServletRequest request;

  @Mock
  HttpServletResponse response;

  WebResourceServlet underTest;

  @Before
  public void setUp() throws Exception {
    underTest = new WebResourceServlet(webResources, xFrameOptions, Time.seconds(60));
    when(request.getPathInfo()).thenReturn("/app.js");
    when(request.getMethod()).thenReturn("HEAD");
    when(request.getDateHeader("If-Modified-Since")).thenReturn(-1L);
    when(webResources.getResource("/app.js")).thenReturn(resource);
    when(resource.isCacheable()).thenReturn(true);
    when(resource.getInputStream()).thenReturn(new ByteArrayInputStream(new byte[0]));
  }

  @Test
  public void hostDerivedResponseIsPrivate() throws Exception {
    when(request.getAttribute(EnvironmentFilter.HOST_DERIVED_BASE_URL)).thenReturn(Boolean.TRUE);
    underTest.doGet(request, response);
    verify(response).setHeader("Cache-Control", "private, max-age=60");
  }

  @Test
  public void configuredBaseUrlResponseKeepsSharedCaching() throws Exception {
    underTest.doGet(request, response);
    verify(response).setHeader("Cache-Control", "max-age=60");
  }
}
