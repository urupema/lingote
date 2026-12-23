/*
 * Lingote — Docker Registry v2 hosted format.
 * Made available under the terms of the Eclipse Public License Version 1.0,
 * which accompanies this distribution and is available at http://www.eclipse.org/legal/epl-v10.html.
 */
package org.sonatype.nexus.repository.docker.rest;

import javax.inject.Inject;
import javax.inject.Named;

import org.sonatype.nexus.common.collect.NestedAttributesMap;
import org.sonatype.nexus.repository.Repository;
import org.sonatype.nexus.repository.docker.internal.DockerFormat;
import org.sonatype.nexus.repository.rest.api.SimpleApiRepositoryAdapter;
import org.sonatype.nexus.repository.rest.api.model.AbstractApiRepository;
import org.sonatype.nexus.repository.routing.RoutingRuleStore;
import org.sonatype.nexus.repository.types.HostedType;

@Named(DockerFormat.NAME)
public class DockerRepositoryAdapter
    extends SimpleApiRepositoryAdapter
{
  @Inject
  public DockerRepositoryAdapter(final RoutingRuleStore routingRuleStore) {
    super(routingRuleStore);
  }

  @Override
  public AbstractApiRepository adapt(final Repository repository) {
    if (!HostedType.NAME.equals(repository.getType().getValue())) {
      return super.adapt(repository);
    }
    NestedAttributesMap docker = repository.getConfiguration().attributes(DockerAttributes.KEY);
    return new DockerHostedApiRepository(
        repository.getName(),
        repository.getUrl(),
        repository.getConfiguration().isOnline(),
        getHostedStorageAttributes(repository),
        getCleanupPolicyAttributes(repository),
        getComponentAttributes(repository),
        new DockerAttributes(
            docker.get("v1Enabled", Boolean.class),
            docker.get("forceBasicAuth", Boolean.class),
            toInt(docker.get("httpPort", Number.class))));
  }
}
