/*
 * Lingote — Docker Registry v2 hosted format.
 * Made available under the terms of the Eclipse Public License Version 1.0,
 * which accompanies this distribution and is available at http://www.eclipse.org/legal/epl-v10.html.
 */
package org.sonatype.nexus.repository.docker.rest;

import org.sonatype.nexus.repository.docker.internal.DockerFormat;
import org.sonatype.nexus.repository.rest.api.model.CleanupPolicyAttributes;
import org.sonatype.nexus.repository.rest.api.model.ComponentAttributes;
import org.sonatype.nexus.repository.rest.api.model.HostedStorageAttributes;
import org.sonatype.nexus.repository.rest.api.model.SimpleApiHostedRepository;

/** A hosted Docker repository as the API answers it. */
public class DockerHostedApiRepository
    extends SimpleApiHostedRepository
{
  private final DockerAttributes docker;

  public DockerHostedApiRepository(
      final String name,
      final String url,
      final Boolean online,
      final HostedStorageAttributes storage,
      final CleanupPolicyAttributes cleanup,
      final ComponentAttributes component,
      final DockerAttributes docker)
  {
    super(name, DockerFormat.NAME, url, online, storage, cleanup, component);
    this.docker = docker;
  }

  public DockerAttributes getDocker() {
    return docker;
  }
}
