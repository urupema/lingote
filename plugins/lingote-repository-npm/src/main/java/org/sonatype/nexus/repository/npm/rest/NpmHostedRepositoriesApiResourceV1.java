/*
 * Lingote npm hosted repository implementation.
 * Distributed under EPL-1.0.
 */
package org.sonatype.nexus.repository.npm.rest;

import javax.inject.Named;
import javax.inject.Singleton;
import javax.ws.rs.Path;

import org.sonatype.nexus.repository.rest.api.RepositoriesApiResourceV1;

@Named
@Singleton
@Path(NpmHostedRepositoriesApiResourceV1.RESOURCE_URI)
public class NpmHostedRepositoriesApiResourceV1 extends NpmHostedRepositoriesApiResource {
  static final String RESOURCE_URI = RepositoriesApiResourceV1.RESOURCE_URI + "/npm/hosted";
}
