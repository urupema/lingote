/*
 * Lingote npm hosted repository implementation.
 * Distributed under EPL-1.0.
 */
package org.sonatype.nexus.repository.npm.internal;

import javax.inject.Inject;
import javax.inject.Named;

import org.sonatype.nexus.repository.security.ContentPermissionChecker;
import org.sonatype.nexus.repository.security.SecurityFacetSupport;
import org.sonatype.nexus.repository.security.VariableResolverAdapter;

@Named
public class NpmSecurityFacet extends SecurityFacetSupport {
  @Inject
  public NpmSecurityFacet(final NpmFormatSecurityContributor contributor,
                          @Named("simple") final VariableResolverAdapter variableResolver,
                          final ContentPermissionChecker permissionChecker) {
    super(contributor, variableResolver, permissionChecker);
  }
}
