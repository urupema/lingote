/*
 * Lingote — Docker Registry v2 hosted format.
 * Made available under the terms of the Eclipse Public License Version 1.0,
 * which accompanies this distribution and is available at http://www.eclipse.org/legal/epl-v10.html.
 */
package org.sonatype.nexus.repository.docker.internal.store;

import javax.inject.Named;

import org.sonatype.nexus.repository.content.store.FormatStoreModule;
import org.sonatype.nexus.repository.docker.internal.DockerFormat;

/** The docker_* content tables. */
@Named(DockerFormat.NAME)
public class DockerStoreModule
    extends FormatStoreModule<DockerContentRepositoryDAO,
                              DockerComponentDAO,
                              DockerAssetDAO,
                              DockerAssetBlobDAO>
{
  // nothing to add...
}
