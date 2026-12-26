/* Lingote npm group API, EPL-1.0. */
package org.sonatype.nexus.repository.npm.rest;

import javax.ws.rs.POST;
import javax.ws.rs.PUT;
import javax.ws.rs.Path;
import javax.ws.rs.PathParam;
import javax.ws.rs.core.Response;

import org.sonatype.nexus.repository.rest.api.AbstractGroupRepositoriesApiResource;
import org.sonatype.nexus.repository.npm.api.NpmGroupApiRepository;
import org.sonatype.nexus.repository.rest.api.FormatAndType;
import org.sonatype.nexus.repository.rest.api.model.AbstractApiRepository;
import javax.ws.rs.BeanParam;
import javax.ws.rs.GET;
import io.swagger.annotations.ApiParam;
import org.sonatype.nexus.validation.Validate;
import org.apache.shiro.authz.annotation.RequiresAuthentication;

public abstract class NpmGroupRepositoriesApiResource extends AbstractGroupRepositoriesApiResource<NpmGroupRepositoryApiRequest> {
  @POST
  @RequiresAuthentication
  @Validate
  @Override
  public Response createRepository(final NpmGroupRepositoryApiRequest request) {
    return super.createRepository(request);
  }

  @PUT
  @Path("/{repositoryName}")
  @RequiresAuthentication
  @Validate
  @Override
  public Response updateRepository(final NpmGroupRepositoryApiRequest request,
      @PathParam("repositoryName") final String repositoryName) {
    return super.updateRepository(request, repositoryName);
  }

  @GET
  @Path("/{repositoryName}")
  @RequiresAuthentication
  @Validate
  @Override
  public AbstractApiRepository getRepository(@ApiParam(hidden = true) @BeanParam final FormatAndType formatAndType,
      @PathParam("repositoryName") final String repositoryName) {
    return super.getRepository(formatAndType, repositoryName);
  }
}
