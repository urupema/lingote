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

import java.io.IOException;

import javax.inject.Inject;
import javax.inject.Named;
import javax.inject.Singleton;
import javax.servlet.Filter;
import javax.servlet.FilterChain;
import javax.servlet.FilterConfig;
import javax.servlet.ServletException;
import javax.servlet.ServletRequest;
import javax.servlet.ServletResponse;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpServletResponseWrapper;

import org.sonatype.goodies.common.ComponentSupport;
import org.sonatype.nexus.common.app.ApplicationVersion;
import org.sonatype.nexus.common.app.BaseUrlHolder;
import org.sonatype.nexus.common.app.BaseUrlManager;
import org.sonatype.nexus.security.UserIdMdcHelper;

import org.eclipse.sisu.Hidden;

import static com.google.common.base.Preconditions.checkNotNull;
import static com.google.common.net.HttpHeaders.CACHE_CONTROL;
import static com.google.common.net.HttpHeaders.SERVER;
import static com.google.common.net.HttpHeaders.VARY;
import static com.google.common.net.HttpHeaders.X_CONTENT_TYPE_OPTIONS;

/**
 * Sets up the basic environment for web-requests.
 *
 * @since 3.0
 */
@Named
@Hidden // hide from DynamicFilterChainManager because we statically install it in WebModule
@Singleton
public class EnvironmentFilter
    extends ComponentSupport
    implements Filter
{
  /**
   * Request attribute set when the held base-url was derived from client-controlled request headers.
   */
  public static final String HOST_DERIVED_BASE_URL = EnvironmentFilter.class.getName() + ".hostDerivedBaseUrl";

  private static final String HOST_VARY = "Host, X-Forwarded-Host, X-Forwarded-Proto, X-Forwarded-Port";

  private final String serverBanner;

  private final String serverHeader;

  private final BaseUrlManager baseUrlManager;

  @Inject
  public EnvironmentFilter(
      final ApplicationVersion applicationVersion,
      final BaseUrlManager baseUrlManager)
  {
    // cache "Server" header value
    checkNotNull(applicationVersion);

    this.serverBanner = String.format("Sonatype Nexus %s %s",
        applicationVersion.getEdition(),
        applicationVersion.getVersion());

    this.serverHeader = String.format("Nexus/%s (%s)",
        applicationVersion.getVersion(),
        applicationVersion.getEdition());

    this.baseUrlManager = checkNotNull(baseUrlManager);
  }

  @Override
  public void init(final FilterConfig filterConfig) throws ServletException {
    filterConfig.getServletContext().setAttribute("nexus-banner", serverBanner);
  }

  @Override
  public void destroy() {
    // ignore
  }

  @Override
  public void doFilter(
      final ServletRequest request,
      final ServletResponse response,
      final FilterChain chain) throws IOException, ServletException
  {
    // start with default unknown user-id in MDC
    UserIdMdcHelper.unknown();

    // detect base-url
    baseUrlManager.detectAndHoldUrl();

    // fill in default response headers
    defaultHeaders((HttpServletResponse) response);

    // responses may embed a base-url taken from Host/X-Forwarded-*; keep shared caches from reusing them
    ServletResponse chained = response;
    if (isHostDerived()) {
      HttpServletResponse httpResponse = (HttpServletResponse) response;
      request.setAttribute(HOST_DERIVED_BASE_URL, Boolean.TRUE);
      httpResponse.addHeader(VARY, HOST_VARY);
      // default to private and keep any later Cache-Control from re-enabling shared caching
      httpResponse.setHeader(CACHE_CONTROL, "private");
      chained = new PrivateCacheResponse(httpResponse);
    }

    try {
      chain.doFilter(request, chained);
    }
    finally {
      // unset user-id MDC
      UserIdMdcHelper.unset();
    }
  }

  private boolean isHostDerived() {
    if (!BaseUrlHolder.isSet()) {
      return false;
    }
    String configured = baseUrlManager.getUrl();
    return configured == null || !strip(configured).equals(BaseUrlHolder.get());
  }

  /**
   * Rewrites a Cache-Control value so it only permits private (browser) caching.
   * Values containing {@code no-store} are left alone; {@code public} and {@code s-maxage} are dropped.
   */
  static String privatize(final String value) {
    if (value == null || value.toLowerCase(java.util.Locale.ROOT).contains("no-store")) {
      return value;
    }
    StringBuilder result = new StringBuilder("private");
    for (String directive : value.split(",")) {
      String d = directive.trim();
      String name = d.split("=", 2)[0].trim().toLowerCase(java.util.Locale.ROOT);
      if (d.isEmpty() || name.equals("public") || name.equals("private") || name.equals("s-maxage")) {
        continue;
      }
      result.append(", ").append(d);
    }
    return result.toString();
  }

  private static class PrivateCacheResponse
      extends HttpServletResponseWrapper
  {
    PrivateCacheResponse(final HttpServletResponse response) {
      super(response);
    }

    @Override
    public void setHeader(final String name, final String value) {
      super.setHeader(name, CACHE_CONTROL.equalsIgnoreCase(name) ? privatize(value) : value);
    }

    @Override
    public void addHeader(final String name, final String value) {
      super.addHeader(name, CACHE_CONTROL.equalsIgnoreCase(name) ? privatize(value) : value);
    }
  }

  private static String strip(final String url) {
    return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
  }

  /**
   * Add default headers to servlet response.
   */
  private void defaultHeaders(final HttpServletResponse response) {
    response.setHeader(SERVER, serverHeader);

    // NEXUS-5023 disable IE for sniffing into response content
    response.setHeader(X_CONTENT_TYPE_OPTIONS, "nosniff");
  }
}
