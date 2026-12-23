/*
 * Lingote — Docker Registry v2 hosted format.
 * Made available under the terms of the Eclipse Public License Version 1.0,
 * which accompanies this distribution and is available at http://www.eclipse.org/legal/epl-v10.html.
 */
package org.sonatype.nexus.repository.docker.internal;

import javax.inject.Inject;
import javax.inject.Named;

import org.sonatype.nexus.repository.security.ContentPermissionChecker;
import org.sonatype.nexus.repository.security.SecurityFacetSupport;
import org.sonatype.nexus.repository.security.VariableResolverAdapter;
import org.sonatype.nexus.repository.view.Request;
import org.sonatype.nexus.security.anonymous.AnonymousHelper;

import org.apache.shiro.SecurityUtils;
import org.apache.shiro.authz.AuthorizationException;

/**
 * Checks each request against the repository's privileges with the request path as the content
 * selector's {@code path}, so a selector such as {@code path =^ "/v2/<project>/"} confines a user to
 * one namespace and {@code path == "/v2/"} grants only the login probe. Unless {@code forceBasicAuth} is off,
 * anonymous clients are asked for credentials whatever the anonymous user may read.
 */
@Named
public class DockerSecurityFacet
    extends SecurityFacetSupport
{
  @Inject
  public DockerSecurityFacet(final DockerFormatSecurityContributor securityContributor,
                             @Named("simple") final VariableResolverAdapter variableResolverAdapter,
                             final ContentPermissionChecker contentPermissionChecker)
  {
    super(securityContributor, variableResolverAdapter, contentPermissionChecker);
  }

  @Override
  public void ensurePermitted(final Request request) {
    if (forceBasicAuth() && AnonymousHelper.isAnonymous(SecurityUtils.getSubject())) {
      throw new AuthorizationException("Authentication is required");
    }
    super.ensurePermitted(request);
  }

  private boolean forceBasicAuth() {
    return !Boolean.FALSE.equals(getRepository().getConfiguration().attributes("docker").get("forceBasicAuth"));
  }
}
