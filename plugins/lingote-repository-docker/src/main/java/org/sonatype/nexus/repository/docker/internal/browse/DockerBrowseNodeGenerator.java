/*
 * Lingote — Docker Registry v2 hosted format.
 * Made available under the terms of the Eclipse Public License Version 1.0,
 * which accompanies this distribution and is available at http://www.eclipse.org/legal/epl-v10.html.
 */
package org.sonatype.nexus.repository.docker.internal.browse;

import javax.inject.Named;
import javax.inject.Singleton;

import org.sonatype.nexus.repository.content.browse.AssetPathBrowseNodeGenerator;
import org.sonatype.nexus.repository.docker.internal.DockerFormat;

/** Browse docker content by its registry path. */
@Singleton
@Named(DockerFormat.NAME)
public class DockerBrowseNodeGenerator
    extends AssetPathBrowseNodeGenerator
{
}
