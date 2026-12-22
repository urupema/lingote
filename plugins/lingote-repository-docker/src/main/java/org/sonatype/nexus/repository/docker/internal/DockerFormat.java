/*
 * Lingote — Docker Registry v2 hosted format.
 * Made available under the terms of the Eclipse Public License Version 1.0,
 * which accompanies this distribution and is available at http://www.eclipse.org/legal/epl-v10.html.
 */
package org.sonatype.nexus.repository.docker.internal;

import javax.inject.Named;
import javax.inject.Singleton;

import org.sonatype.nexus.repository.Format;

/** The Docker Registry v2 repository format. */
@Named(DockerFormat.NAME)
@Singleton
public class DockerFormat
    extends Format
{
  public static final String NAME = "docker";

  public DockerFormat() {
    super(NAME);
  }
}
