/*
 * Lingote — Docker Registry v2 hosted format.
 * Made available under the terms of the Eclipse Public License Version 1.0,
 * which accompanies this distribution and is available at http://www.eclipse.org/legal/epl-v10.html.
 */
package org.sonatype.nexus.repository.docker.rest;

import javax.inject.Named;

import org.sonatype.nexus.repository.config.Configuration;
import org.sonatype.nexus.repository.rest.api.HostedRepositoryApiRequestToConfigurationConverter;

@Named
public class DockerHostedRepositoryApiRequestToConfigurationConverter
    extends HostedRepositoryApiRequestToConfigurationConverter<DockerHostedRepositoryApiRequest>
{
  @Override
  public Configuration convert(final DockerHostedRepositoryApiRequest request) {
    Configuration configuration = super.convert(request);
    DockerAttributes docker = request.getDocker();
    configuration.attributes(DockerAttributes.KEY).set("v1Enabled", docker.getV1Enabled());
    configuration.attributes(DockerAttributes.KEY).set("forceBasicAuth", docker.getForceBasicAuth());
    if (docker.getHttpPort() != null) {
      configuration.attributes(DockerAttributes.KEY).set("httpPort", docker.getHttpPort());
    }
    return configuration;
  }
}
