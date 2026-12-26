/*
 * Lingote npm hosted repository implementation.
 * Distributed under EPL-1.0.
 */
package org.sonatype.nexus.repository.npm.api;

import org.sonatype.nexus.repository.npm.internal.NpmFormat;
import org.sonatype.nexus.repository.rest.api.model.CleanupPolicyAttributes;
import org.sonatype.nexus.repository.rest.api.model.ComponentAttributes;
import org.sonatype.nexus.repository.rest.api.model.HostedStorageAttributes;
import org.sonatype.nexus.repository.rest.api.model.SimpleApiHostedRepository;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

public class NpmHostedApiRepository extends SimpleApiHostedRepository {
  @JsonCreator
  public NpmHostedApiRepository(@JsonProperty("name") final String name,
                                @JsonProperty("url") final String url,
                                @JsonProperty("online") final Boolean online,
                                @JsonProperty("storage") final HostedStorageAttributes storage,
                                @JsonProperty("cleanup") final CleanupPolicyAttributes cleanup,
                                @JsonProperty("component") final ComponentAttributes component) {
    super(name, NpmFormat.NAME, url, online, storage, cleanup, component);
  }
}
