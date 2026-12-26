/* Lingote npm group representation, EPL-1.0. */
package org.sonatype.nexus.repository.npm.api;

import org.sonatype.nexus.repository.npm.internal.NpmFormat;
import org.sonatype.nexus.repository.rest.api.model.GroupAttributes;
import org.sonatype.nexus.repository.rest.api.model.SimpleApiGroupRepository;
import org.sonatype.nexus.repository.rest.api.model.StorageAttributes;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

public class NpmGroupApiRepository extends SimpleApiGroupRepository {
  @JsonCreator
  public NpmGroupApiRepository(@JsonProperty("name") final String name, @JsonProperty("url") final String url,
      @JsonProperty("online") final Boolean online, @JsonProperty("storage") final StorageAttributes storage,
      @JsonProperty("group") final GroupAttributes group) {
    super(name, NpmFormat.NAME, url, online, storage, group);
  }
}
