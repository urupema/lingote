/*
 * Lingote — Docker Registry v2 hosted format.
 * Made available under the terms of the Eclipse Public License Version 1.0,
 * which accompanies this distribution and is available at http://www.eclipse.org/legal/epl-v10.html.
 */
package org.sonatype.nexus.repository.docker.internal;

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
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

/**
 * Docker clients only speak to {@code /v2/} at the host root; this forwards
 * that root into the one hosted repository it is configured for, so its
 * security, storage and search apply unchanged. Paths with escapes are refused
 * rather than decoded into another location.
 */
@Named
@Singleton
public class DockerRootFilter
    implements Filter
{
  private final String repository;

  @Inject
  public DockerRootFilter(@Named("${lingote.docker.repository:-lingote}") final String repository) {
    this.repository = repository;
  }

  @Override
  public void doFilter(final ServletRequest req, final ServletResponse res, final FilterChain chain)
      throws IOException, ServletException
  {
    HttpServletRequest request = (HttpServletRequest) req;
    HttpServletResponse response = (HttpServletResponse) res;
    String path = request.getRequestURI().substring(request.getContextPath().length());
    if (path.contains("%") || path.contains("/../") || path.contains("//")) {
      response.sendError(404);
      return;
    }
    String target = "/v2".equals(path) ? DockerPath.ROOT : path;
    response.setHeader(DockerRegistryHandler.API_VERSION, "registry/2.0");
    request.getRequestDispatcher("/repository/" + repository + target).forward(request, response);
  }

  @Override
  public void init(final FilterConfig config) {
    // nothing to configure
  }

  @Override
  public void destroy() {
    // nothing to release
  }
}
