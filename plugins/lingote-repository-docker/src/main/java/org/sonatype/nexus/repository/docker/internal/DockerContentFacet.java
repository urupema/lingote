/*
 * Lingote — Docker Registry v2 hosted format.
 * Made available under the terms of the Eclipse Public License Version 1.0,
 * which accompanies this distribution and is available at http://www.eclipse.org/legal/epl-v10.html.
 */
package org.sonatype.nexus.repository.docker.internal;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import org.sonatype.nexus.repository.Facet;

/**
 * Storage of one hosted Docker repository. Blobs and manifests are addressed by digest under
 * {@code /v2/<name>/}; a tag is a component {@code <name>:<tag>} whose asset is the tag's manifest.
 */
@Facet.Exposed
public interface DockerContentFacet
    extends Facet
{
  /** The upload sessions of image {@code name}; a session is unknown under any other name. */
  DockerUploads uploads(String name);

  Optional<DockerContent> blob(String name, String digest) throws IOException;

  /** Stores a finished upload, already verified against {@code digest}. */
  void putBlob(String name, String digest, Path file) throws IOException;

  /** The manifest a tag or digest names. */
  Optional<DockerContent> manifest(String name, String reference) throws IOException;

  /** Stores a validated manifest under its digest and, for a tag reference, points the tag at it. */
  void putManifest(String name, String reference, String digest, byte[] body, String mediaType) throws IOException;

  List<String> tags(String name);
}
