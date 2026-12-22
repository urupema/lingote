/*
 * Lingote — Docker Registry v2 hosted format.
 * Made available under the terms of the Eclipse Public License Version 1.0,
 * which accompanies this distribution and is available at http://www.eclipse.org/legal/epl-v10.html.
 */
package org.sonatype.nexus.repository.docker.internal;

import javax.inject.Inject;
import javax.inject.Named;
import javax.inject.Singleton;

import org.sonatype.nexus.repository.Format;
import org.sonatype.nexus.repository.security.RepositoryFormatSecurityContributor;

/** The nx-repository-view-docker-* privileges. */
@Named
@Singleton
public class DockerFormatSecurityContributor
    extends RepositoryFormatSecurityContributor
{
  @Inject
  public DockerFormatSecurityContributor(@Named(DockerFormat.NAME) final Format format) {
    super(format);
  }
}
