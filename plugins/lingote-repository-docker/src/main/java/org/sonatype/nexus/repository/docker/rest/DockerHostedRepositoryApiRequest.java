/*
 * Lingote — Docker Registry v2 hosted format.
 * Made available under the terms of the Eclipse Public License Version 1.0,
 * which accompanies this distribution and is available at http://www.eclipse.org/legal/epl-v10.html.
 */
package org.sonatype.nexus.repository.docker.rest;

import javax.validation.Valid;
import javax.validation.constraints.AssertFalse;

import org.sonatype.nexus.repository.docker.internal.DockerFormat;
import org.sonatype.nexus.repository.rest.api.model.CleanupPolicyAttributes;
import org.sonatype.nexus.repository.rest.api.model.ComponentAttributes;
import org.sonatype.nexus.repository.rest.api.model.HostedRepositoryApiRequest;
import org.sonatype.nexus.repository.rest.api.model.HostedStorageAttributes;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/** Create or update request for a hosted Docker repository. */
@JsonIgnoreProperties({"format", "type"})
public class DockerHostedRepositoryApiRequest
    extends HostedRepositoryApiRequest
{
  @Valid
  private final DockerAttributes docker;

  @JsonCreator
  public DockerHostedRepositoryApiRequest(
      @JsonProperty("name") final String name,
      @JsonProperty("online") final Boolean online,
      @JsonProperty("storage") final HostedStorageAttributes storage,
      @JsonProperty("cleanup") final CleanupPolicyAttributes cleanup,
      @JsonProperty("component") final ComponentAttributes component,
      @JsonProperty("docker") final DockerAttributes docker)
  {
    super(name, DockerFormat.NAME, online, storage, cleanup, component);
    this.docker = docker != null ? docker : new DockerAttributes(false, true, null);
  }

  public DockerAttributes getDocker() {
    return docker;
  }

  /** Only Registry v2 is served. */
  @JsonIgnore
  @AssertFalse(message = "Docker Registry v1 is not supported")
  public boolean isV1Requested() {
    return docker.getV1Enabled();
  }
}
