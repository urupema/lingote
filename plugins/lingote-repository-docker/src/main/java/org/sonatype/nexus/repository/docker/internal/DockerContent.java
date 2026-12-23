/*
 * Lingote — Docker Registry v2 hosted format.
 * Made available under the terms of the Eclipse Public License Version 1.0,
 * which accompanies this distribution and is available at http://www.eclipse.org/legal/epl-v10.html.
 */
package org.sonatype.nexus.repository.docker.internal;

import org.sonatype.nexus.repository.view.Content;

/** Stored registry content together with its sha256 digest. */
public record DockerContent(Content content, String digest)
{
}
