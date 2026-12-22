/*
 * Lingote — Docker Registry v2 hosted format.
 * Made available under the terms of the Eclipse Public License Version 1.0,
 * which accompanies this distribution and is available at http://www.eclipse.org/legal/epl-v10.html.
 */
package org.sonatype.nexus.repository.docker.internal;

import org.sonatype.nexus.repository.docker.internal.DockerPath.Kind;

import org.junit.Test;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;

public class DockerPathTest
{
  private static final String DIGEST = "sha256:" + "a".repeat(64);

  private static final String UUID = "0f8fad5b-d9cb-469f-a165-70867728950e";

  private static final String NAME = "8d7f3c1e-1b2a-4c3d-9e8f-001122334455/app";

  @Test
  public void parsesThePing() {
    DockerPath path = DockerPath.parse("/v2/").orElseThrow();
    assertThat(path.kind(), is(Kind.PING));
  }

  @Test
  public void parsesManifestsByTagAndDigest() {
    DockerPath byTag = DockerPath.parse("/v2/" + NAME + "/manifests/v1.2").orElseThrow();
    assertThat(byTag.kind(), is(Kind.MANIFEST));
    assertThat(byTag.name(), is(NAME));
    assertThat(byTag.reference(), is("v1.2"));

    DockerPath byDigest = DockerPath.parse("/v2/" + NAME + "/manifests/" + DIGEST).orElseThrow();
    assertThat(byDigest.reference(), is(DIGEST));
  }

  @Test
  public void parsesBlobsUploadsAndTags() {
    assertThat(DockerPath.parse("/v2/" + NAME + "/blobs/" + DIGEST).orElseThrow().kind(), is(Kind.BLOB));
    assertThat(DockerPath.parse("/v2/" + NAME + "/blobs/uploads/").orElseThrow().kind(), is(Kind.UPLOAD_START));
    DockerPath upload = DockerPath.parse("/v2/" + NAME + "/blobs/uploads/" + UUID).orElseThrow();
    assertThat(upload.kind(), is(Kind.UPLOAD));
    assertThat(upload.reference(), is(UUID));
    DockerPath tags = DockerPath.parse("/v2/" + NAME + "/tags/list").orElseThrow();
    assertThat(tags.kind(), is(Kind.TAGS));
    assertThat(tags.name(), is(NAME));
  }

  @Test
  public void rejectsInvalidNamesReferencesAndPaths() {
    for (String bad : new String[]{
        "/v2", "/v1/x/manifests/latest", "/v2/App/manifests/latest", "/v2/a/../b/manifests/latest",
        "/v2//manifests/latest", "/v2/a/manifests/-bad", "/v2/a/blobs/sha256:short",
        "/v2/a/blobs/md5:" + "a".repeat(32), "/v2/a/blobs/uploads/not-a-uuid", "/v2/a/other/x",
        "/v2/a/manifests/latest/extra"}) {
      assertThat(bad, DockerPath.parse(bad).isPresent(), is(false));
    }
  }

  @Test
  public void buildsAssetPathsUnderTheRegistryRoot() {
    assertThat(DockerPath.manifestPath(NAME, "latest"), is("/v2/" + NAME + "/manifests/latest"));
    assertThat(DockerPath.blobPath(NAME, DIGEST), is("/v2/" + NAME + "/blobs/" + DIGEST));
  }
}
