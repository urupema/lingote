/* Lingote npm proxy request converter, EPL-1.0. */
package org.sonatype.nexus.repository.npm.rest;

import javax.inject.Inject;
import javax.inject.Named;

import org.sonatype.nexus.repository.config.Configuration;
import org.sonatype.nexus.repository.rest.api.ProxyRepositoryApiRequestToConfigurationConverter;
import org.sonatype.nexus.repository.routing.RoutingRuleStore;

@Named
public class NpmProxyRepositoryApiRequestToConfigurationConverter
    extends ProxyRepositoryApiRequestToConfigurationConverter<NpmProxyRepositoryApiRequest> {
  @Inject
  public NpmProxyRepositoryApiRequestToConfigurationConverter(final RoutingRuleStore routingRuleStore) {
    super(routingRuleStore);
  }

  @Override
  public Configuration convert(final NpmProxyRepositoryApiRequest request) {
    return super.convert(request);
  }
}
