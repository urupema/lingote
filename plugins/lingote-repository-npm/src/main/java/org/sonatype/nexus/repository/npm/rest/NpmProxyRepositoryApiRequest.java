/* Lingote npm proxy request, EPL-1.0. */
package org.sonatype.nexus.repository.npm.rest;

import org.sonatype.nexus.repository.npm.internal.NpmFormat;
import org.sonatype.nexus.repository.rest.api.model.CleanupPolicyAttributes;
import org.sonatype.nexus.repository.rest.api.model.NegativeCacheAttributes;
import org.sonatype.nexus.repository.rest.api.model.ProxyAttributes;
import org.sonatype.nexus.repository.rest.api.model.ProxyRepositoryApiRequest;
import org.sonatype.nexus.repository.rest.api.model.ReplicationAttributes;
import org.sonatype.nexus.repository.rest.api.model.StorageAttributes;
import org.sonatype.nexus.repository.rest.api.model.HttpClientAttributes;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonIgnoreProperties({"format", "type"})
public class NpmProxyRepositoryApiRequest extends ProxyRepositoryApiRequest {
  @JsonCreator
  public NpmProxyRepositoryApiRequest(@JsonProperty("name") final String name,
      @JsonProperty("online") final Boolean online, @JsonProperty("storage") final StorageAttributes storage,
      @JsonProperty("cleanup") final CleanupPolicyAttributes cleanup, @JsonProperty("proxy") final ProxyAttributes proxy,
      @JsonProperty("negativeCache") final NegativeCacheAttributes negativeCache,
      @JsonProperty("httpClient") final HttpClientAttributes httpClient,
      @JsonProperty("routingRule") final String routingRule,
      @JsonProperty("replication") final ReplicationAttributes replication) {
    super(name, NpmFormat.NAME, online, storage, cleanup, proxy, negativeCache, httpClient, routingRule, replication);
  }
}
