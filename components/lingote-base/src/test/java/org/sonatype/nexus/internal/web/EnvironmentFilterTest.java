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
package org.sonatype.nexus.internal.web;

import javax.servlet.FilterChain;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import org.sonatype.goodies.testsupport.TestSupport;
import org.sonatype.nexus.common.app.ApplicationVersion;
import org.sonatype.nexus.common.app.BaseUrlHolder;
import org.sonatype.nexus.common.app.BaseUrlManager;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.sameInstance;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class EnvironmentFilterTest
    extends TestSupport
{
  @Mock
  ApplicationVersion version;

  @Mock
  BaseUrlManager baseUrlManager;

  @Mock
  HttpServletRequest request;

  @Mock
  HttpServletResponse response;

  @Mock
  FilterChain chain;

  EnvironmentFilter underTest;

  @Before
  public void setUp() {
    when(version.getEdition()).thenReturn("OSS");
    when(version.getVersion()).thenReturn("1");
    underTest = new EnvironmentFilter(version, baseUrlManager);
  }

  @After
  public void tearDown() {
    BaseUrlHolder.unset();
  }

  private void holdOnDetect(final String url) {
    doAnswer(i -> {
      BaseUrlHolder.set(url, ".");
      return null;
    }).when(baseUrlManager).detectAndHoldUrl();
  }

  @Test
  public void hostDerivedBaseUrlIsMarkedUncacheableBySharedCaches() throws Exception {
    holdOnDetect("http://attacker.invalid");
    underTest.doFilter(request, response, chain);
    verify(response).addHeader(eq("Vary"), anyString());
    verify(request).setAttribute(EnvironmentFilter.HOST_DERIVED_BASE_URL, Boolean.TRUE);
    verify(response).setHeader("Cache-Control", "private");
    verify(chain).doFilter(eq(request), any(HttpServletResponse.class));
  }

  private HttpServletResponse chainedResponse() throws Exception {
    ArgumentCaptor<javax.servlet.ServletResponse> captor = ArgumentCaptor.forClass(javax.servlet.ServletResponse.class);
    verify(chain).doFilter(eq(request), captor.capture());
    return (HttpServletResponse) captor.getValue();
  }

  @Test
  public void hostDerivedResponseCannotBeMadeSharedCacheableDownstream() throws Exception {
    holdOnDetect("http://attacker.invalid");
    underTest.doFilter(request, response, chain);
    HttpServletResponse downstream = chainedResponse();

    downstream.setHeader("Cache-Control", "public, max-age=3600, s-maxage=600");
    verify(response).setHeader("Cache-Control", "private, max-age=3600");

    downstream.addHeader("cache-control", "max-age=60");
    verify(response).addHeader("cache-control", "private, max-age=60");

    downstream.setHeader("Cache-Control", "no-cache, no-store, max-age=0");
    verify(response).setHeader("Cache-Control", "no-cache, no-store, max-age=0");

    downstream.setHeader("ETag", "abc");
    verify(response).setHeader("ETag", "abc");
  }

  @Test
  public void privatizeKeepsExistingPrivate() {
    assertThat(EnvironmentFilter.privatize("private, max-age=5"), is("private, max-age=5"));
    assertThat(EnvironmentFilter.privatize("Public"), is("private"));
  }

  @Test
  public void configuredBaseUrlResponseIsPassedThroughUnchanged() throws Exception {
    when(baseUrlManager.getUrl()).thenReturn("https://nexus.example.com/");
    holdOnDetect("https://nexus.example.com");
    underTest.doFilter(request, response, chain);
    assertThat(chainedResponse(), sameInstance(response));
    verify(response, never()).setHeader(eq("Cache-Control"), anyString());
  }

  @Test
  public void configuredBaseUrlIsNotMarkedHostDerived() throws Exception {
    when(baseUrlManager.getUrl()).thenReturn("https://nexus.example.com/");
    holdOnDetect("https://nexus.example.com");
    underTest.doFilter(request, response, chain);
    verify(response, never()).addHeader(eq("Vary"), anyString());
    verify(request, never()).setAttribute(EnvironmentFilter.HOST_DERIVED_BASE_URL, Boolean.TRUE);
    verify(chain).doFilter(request, response);
  }
}
