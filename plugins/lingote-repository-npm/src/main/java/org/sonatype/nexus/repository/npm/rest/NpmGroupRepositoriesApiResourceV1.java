/* Lingote npm group API, EPL-1.0. */
package org.sonatype.nexus.repository.npm.rest;

import javax.inject.Named;
import javax.inject.Singleton;
import javax.ws.rs.Path;

import org.sonatype.nexus.repository.rest.api.RepositoriesApiResourceV1;

@Named
@Singleton
@Path(NpmGroupRepositoriesApiResourceV1.RESOURCE_URI)
public class NpmGroupRepositoriesApiResourceV1 extends NpmGroupRepositoriesApiResource {
  static final String RESOURCE_URI = RepositoriesApiResourceV1.RESOURCE_URI + "/npm/group";
}
