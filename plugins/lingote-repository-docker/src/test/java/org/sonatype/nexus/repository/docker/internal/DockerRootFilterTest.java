/*
 * Lingote — Docker Registry v2 hosted format.
 * Made available under the terms of the Eclipse Public License Version 1.0,
 * which accompanies this distribution and is available at http://www.eclipse.org/legal/epl-v10.html.
 */
package org.sonatype.nexus.repository.docker.internal;

import javax.servlet.FilterChain;
import javax.servlet.RequestDispatcher;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import org.junit.Test;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

public class DockerRootFilterTest
{
  private final HttpServletRequest request = mock(HttpServletRequest.class);

  private final HttpServletResponse response = mock(HttpServletResponse.class);

  private final FilterChain chain = mock(FilterChain.class);

  private final RequestDispatcher dispatcher = mock(RequestDispatcher.class);

  @Test
  public void forwardsRootRegistryPathsToTheConfiguredRepository() throws Exception {
    when(request.getContextPath()).thenReturn("");
    when(request.getRequestURI()).thenReturn("/v2/abc/app/manifests/1.0");
    when(request.getRequestDispatcher("/repository/lingote/v2/abc/app/manifests/1.0")).thenReturn(dispatcher);

    new DockerRootFilter("lingote").doFilter(request, response, chain);

    verify(response).setHeader("Docker-Distribution-API-Version", "registry/2.0");
    verify(dispatcher).forward(request, response);
    verifyNoInteractions(chain);
  }

  @Test
  public void forwardsTheBareVersionCheck() throws Exception {
    when(request.getContextPath()).thenReturn("");
    when(request.getRequestURI()).thenReturn("/v2");
    when(request.getRequestDispatcher("/repository/lingote/v2/")).thenReturn(dispatcher);

    new DockerRootFilter("lingote").doFilter(request, response, chain);

    verify(dispatcher).forward(request, response);
  }

  @Test
  public void keepsEncodedPathsUnforwarded() throws Exception {
    when(request.getContextPath()).thenReturn("");
    when(request.getRequestURI()).thenReturn("/v2/..%2Fservice/x");

    new DockerRootFilter("lingote").doFilter(request, response, chain);

    verify(response).sendError(404);
    verifyNoInteractions(chain);
  }
}
