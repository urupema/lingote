/* Lingote npm group request, EPL-1.0. */
package org.sonatype.nexus.repository.npm.rest;

import org.sonatype.nexus.repository.npm.internal.NpmFormat;
import org.sonatype.nexus.repository.rest.api.model.GroupAttributes;
import org.sonatype.nexus.repository.rest.api.model.GroupRepositoryApiRequest;
import org.sonatype.nexus.repository.rest.api.model.StorageAttributes;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonIgnoreProperties({"format", "type"})
public class NpmGroupRepositoryApiRequest extends GroupRepositoryApiRequest {
  @JsonCreator
  public NpmGroupRepositoryApiRequest(@JsonProperty("name") final String name,
      @JsonProperty("online") final Boolean online, @JsonProperty("storage") final StorageAttributes storage,
      @JsonProperty("group") final GroupAttributes group) {
    super(name, NpmFormat.NAME, online, storage, group);
  }
}
