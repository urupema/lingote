/*
 * Lingote — Docker Registry v2 hosted format.
 * Made available under the terms of the Eclipse Public License Version 1.0,
 * which accompanies this distribution and is available at http://www.eclipse.org/legal/epl-v10.html.
 */
package org.sonatype.nexus.repository.docker.rest;

import javax.inject.Named;
import javax.inject.Singleton;
import javax.ws.rs.POST;
import javax.ws.rs.PUT;
import javax.ws.rs.Path;
import javax.ws.rs.PathParam;
import javax.ws.rs.core.Response;

import org.sonatype.nexus.repository.rest.api.AbstractHostedRepositoriesApiResource;
import org.sonatype.nexus.repository.rest.api.RepositoriesApiResourceV1;
import org.sonatype.nexus.validation.Validate;

import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import org.apache.shiro.authz.annotation.RequiresAuthentication;

import static org.sonatype.nexus.rest.ApiDocConstants.API_REPOSITORY_MANAGEMENT;

/** {@code /service/rest/v1/repositories/docker/hosted}: create, read and update hosted Docker repositories. */
@Api(value = API_REPOSITORY_MANAGEMENT)
@Named
@Singleton
@Path(DockerHostedRepositoriesApiResource.RESOURCE_URI)
public class DockerHostedRepositoriesApiResource
    extends AbstractHostedRepositoriesApiResource<DockerHostedRepositoryApiRequest>
{
  static final String RESOURCE_URI = RepositoriesApiResourceV1.RESOURCE_URI + "/docker/hosted";

  @ApiOperation("Create Docker hosted repository")
  @POST
  @RequiresAuthentication
  @Validate
  @Override
  public Response createRepository(final DockerHostedRepositoryApiRequest request) {
    return super.createRepository(request);
  }

  @ApiOperation("Update Docker hosted repository")
  @PUT
  @Path("/{repositoryName}")
  @RequiresAuthentication
  @Validate
  @Override
  public Response updateRepository(
      final DockerHostedRepositoryApiRequest request,
      @PathParam("repositoryName") final String repositoryName)
  {
    return super.updateRepository(request, repositoryName);
  }
}
