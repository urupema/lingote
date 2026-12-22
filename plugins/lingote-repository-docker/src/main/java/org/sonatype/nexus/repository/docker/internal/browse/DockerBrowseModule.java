/*
 * Lingote — Docker Registry v2 hosted format.
 * Made available under the terms of the Eclipse Public License Version 1.0,
 * which accompanies this distribution and is available at http://www.eclipse.org/legal/epl-v10.html.
 */
package org.sonatype.nexus.repository.docker.internal.browse;

import javax.inject.Named;

import org.sonatype.nexus.repository.content.browse.store.FormatBrowseModule;
import org.sonatype.nexus.repository.docker.internal.DockerFormat;

/** Browse tables for the docker format; the browse-node schema migration expects them for every format. */
@Named(DockerFormat.NAME)
public class DockerBrowseModule
    extends FormatBrowseModule<DockerBrowseNodeDAO>
{
  // nothing to add...
}
