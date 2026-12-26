/*
 * Lingote npm hosted repository implementation.
 * Distributed under EPL-1.0.
 */
package org.sonatype.nexus.repository.npm.rest;

import javax.ws.rs.BeanParam;
import javax.ws.rs.GET;
import javax.ws.rs.POST;
import javax.ws.rs.PUT;
import javax.ws.rs.Path;
import javax.ws.rs.PathParam;
import javax.ws.rs.core.Response;

import org.sonatype.nexus.repository.npm.api.NpmHostedApiRepository;
import org.sonatype.nexus.repository.rest.api.AbstractHostedRepositoriesApiResource;
import org.sonatype.nexus.repository.rest.api.FormatAndType;
import org.sonatype.nexus.repository.rest.api.model.AbstractApiRepository;
import org.sonatype.nexus.validation.Validate;

import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import io.swagger.annotations.ApiParam;
import org.apache.shiro.authz.annotation.RequiresAuthentication;

import static org.sonatype.nexus.rest.ApiDocConstants.API_REPOSITORY_MANAGEMENT;

@Api(value = API_REPOSITORY_MANAGEMENT)
public abstract class NpmHostedRepositoriesApiResource
    extends AbstractHostedRepositoriesApiResource<NpmHostedRepositoryApiRequest> {
  @POST
  @RequiresAuthentication
  @Validate
  @Override
  public Response createRepository(final NpmHostedRepositoryApiRequest request) {
    return super.createRepository(request);
  }

  @PUT
  @Path("/{repositoryName}")
  @RequiresAuthentication
  @Validate
  @Override
  public Response updateRepository(final NpmHostedRepositoryApiRequest request,
                                   @ApiParam("Repository name") @PathParam("repositoryName") final String name) {
    return super.updateRepository(request, name);
  }

  @GET
  @Path("/{repositoryName}")
  @RequiresAuthentication
  @Validate
  @Override
  @ApiOperation(value = "Get npm hosted repository", response = NpmHostedApiRepository.class)
  public AbstractApiRepository getRepository(@ApiParam(hidden = true) @BeanParam final FormatAndType formatAndType,
                                             @PathParam("repositoryName") final String name) {
    return super.getRepository(formatAndType, name);
  }
}
