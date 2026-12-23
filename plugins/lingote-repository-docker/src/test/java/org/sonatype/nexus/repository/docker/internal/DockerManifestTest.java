/*
 * Lingote — Docker Registry v2 hosted format.
 * Made available under the terms of the Eclipse Public License Version 1.0,
 * which accompanies this distribution and is available at http://www.eclipse.org/legal/epl-v10.html.
 */
package org.sonatype.nexus.repository.docker.internal;

import java.nio.charset.StandardCharsets;

import org.junit.Test;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.is;

public class DockerManifestTest
{
  private static final String CONFIG = "sha256:" + "c".repeat(64);

  private static final String LAYER = "sha256:" + "1".repeat(64);

  private static final String CHILD = "sha256:" + "d".repeat(64);

  private static byte[] bytes(final String json) {
    return json.getBytes(StandardCharsets.UTF_8);
  }

  @Test
  public void imageManifestsReferenceConfigAndLayers() {
    for (String type : new String[]{DockerManifest.DOCKER_V2, DockerManifest.OCI_MANIFEST}) {
      DockerManifest manifest = DockerManifest.parse(bytes("{\"schemaVersion\":2,\"mediaType\":\"" + type
          + "\",\"config\":{\"digest\":\"" + CONFIG + "\"},\"layers\":[{\"digest\":\"" + LAYER + "\"}]}"), null);
      assertThat(manifest.mediaType(), is(type));
      assertThat(manifest.blobs(), contains(CONFIG, LAYER));
      assertThat(manifest.manifests(), empty());
    }
  }

  @Test
  public void indexesReferenceManifestsAndTakeTheTypeFromTheHeader() {
    DockerManifest index = DockerManifest.parse(
        bytes("{\"schemaVersion\":2,\"manifests\":[{\"digest\":\"" + CHILD + "\"}]}"), DockerManifest.OCI_INDEX);
    assertThat(index.mediaType(), is(DockerManifest.OCI_INDEX));
    assertThat(index.manifests(), contains(CHILD));
    assertThat(index.blobs(), empty());
  }

  @Test(expected = IllegalArgumentException.class)
  public void rejectsSchemaOne() {
    DockerManifest.parse(bytes("{\"schemaVersion\":1,\"name\":\"x\"}"), "application/vnd.docker.distribution.manifest.v1+json");
  }

  @Test(expected = IllegalArgumentException.class)
  public void rejectsInvalidJson() {
    DockerManifest.parse(bytes("not json"), DockerManifest.DOCKER_V2);
  }

  @Test(expected = IllegalArgumentException.class)
  public void rejectsMalformedReferences() {
    DockerManifest.parse(bytes("{\"schemaVersion\":2,\"mediaType\":\"" + DockerManifest.DOCKER_V2
        + "\",\"config\":{\"digest\":\"sha256:nope\"},\"layers\":[]}"), null);
  }
}
