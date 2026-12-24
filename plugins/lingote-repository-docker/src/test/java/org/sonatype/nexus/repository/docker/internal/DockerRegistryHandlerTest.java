/*
 * Lingote — Docker Registry v2 hosted format.
 * Made available under the terms of the Eclipse Public License Version 1.0,
 * which accompanies this distribution and is available at http://www.eclipse.org/legal/epl-v10.html.
 */
package org.sonatype.nexus.repository.docker.internal;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

import org.sonatype.goodies.testsupport.TestSupport;
import org.sonatype.nexus.common.hash.HashAlgorithm;
import org.sonatype.nexus.repository.FacetSupport;
import org.sonatype.nexus.repository.Repository;
import org.sonatype.nexus.repository.view.Content;
import org.sonatype.nexus.repository.view.Context;
import org.sonatype.nexus.repository.view.Request;
import org.sonatype.nexus.repository.view.Response;
import org.sonatype.nexus.repository.view.payloads.BytesPayload;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.mockito.Mock;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.Mockito.when;

public class DockerRegistryHandlerTest
    extends TestSupport
{
  private static final String NAME = "8d7f3c1e-1b2a-4c3d-9e8f-001122334455/app";

  private abstract static class FakeFacet
      extends FacetSupport
      implements DockerContentFacet
  {
  }

  @Rule
  public TemporaryFolder folder = new TemporaryFolder();

  @Mock
  private Repository repository;

  private final DockerRegistryHandler underTest = new DockerRegistryHandler();

  /** An in-memory registry store, keyed by asset path, standing in for the content facet. */
  private final Map<String, byte[]> stored = new HashMap<>();

  private final Map<String, String> types = new HashMap<>();

  private final Map<String, String> tags = new TreeMap<>();

  @Before
  public void setUp() throws IOException {
    DockerUploads uploads = new DockerUploads(folder.getRoot().toPath());
    when(repository.facet(DockerContentFacet.class)).thenReturn(new FakeFacet()
    {
      @Override
      public DockerUploads uploads(final String name) {
        return uploads;
      }

      @Override
      public Optional<DockerContent> blob(final String name, final String digest) {
        return find(DockerPath.blobPath(name, digest), digest);
      }

      @Override
      public void putBlob(final String name, final String digest, final DockerUploads.FinishedUpload upload)
          throws IOException
      {
        assertThat(upload.hashes().get(HashAlgorithm.SHA256).toString(),
            is(digest.substring("sha256:".length())));
        stored.put(DockerPath.blobPath(name, digest), Files.readAllBytes(upload.file()));
      }

      @Override
      public Optional<DockerContent> manifest(final String name, final String reference) {
        String digest = reference.startsWith("sha256:") ? reference : tags.get(name + ":" + reference);
        return digest == null ? Optional.empty() : find(DockerPath.manifestPath(name, digest), digest);
      }

      @Override
      public void putManifest(final String name, final String reference, final String digest,
                              final byte[] body, final String mediaType)
      {
        stored.put(DockerPath.manifestPath(name, digest), body);
        types.put(DockerPath.manifestPath(name, digest), mediaType);
        if (!reference.startsWith("sha256:")) {
          tags.put(name + ":" + reference, digest);
        }
      }

      @Override
      public List<String> tags(final String name) {
        List<String> found = new ArrayList<>();
        tags.keySet().stream().filter(k -> k.startsWith(name + ":")).forEach(k -> found.add(k.substring(name.length() + 1)));
        return found;
      }

      private Optional<DockerContent> find(final String path, final String digest) {
        byte[] body = stored.get(path);
        return body == null ? Optional.empty()
            : Optional.of(new DockerContent(new Content(new BytesPayload(body, types.get(path))), digest));
      }
    });
  }

  private Response call(final String method, final String path, final byte[] body, final String... params)
      throws Exception
  {
    Request.Builder request = new Request.Builder().action(method).path(path);
    if (body != null) {
      request.payload(new BytesPayload(body, "application/octet-stream"));
    }
    for (int i = 0; i < params.length; i += 2) {
      request.parameter(params[i], params[i + 1]);
    }
    return underTest.handle(new Context(repository, request.build()));
  }

  private static String read(final Response response) throws IOException {
    return new String(response.getPayload().openInputStream().readAllBytes(), StandardCharsets.UTF_8);
  }

  private String push(final byte[] data) throws Exception {
    String digest = DockerUploadsTest.digestOf(data);
    Response started = call("POST", "/v2/" + NAME + "/blobs/uploads/", null);
    assertThat(started.getStatus().getCode(), is(202));
    String location = started.getHeaders().get("Location");
    assertThat(location, startsWith("/v2/" + NAME + "/blobs/uploads/"));
    Response patched = call("PATCH", location, data);
    assertThat(patched.getStatus().getCode(), is(202));
    assertThat(patched.getHeaders().get("Range"), is("0-" + (data.length - 1)));
    Response done = call("PUT", patched.getHeaders().get("Location"), null, "digest", digest);
    assertThat(done.getStatus().getCode(), is(201));
    assertThat(done.getHeaders().get("Docker-Content-Digest"), is(digest));
    assertThat(done.getHeaders().get("Location"), is("/v2/" + NAME + "/blobs/" + digest));
    return digest;
  }

  @Test
  public void pingAnswersTheRegistryVersion() throws Exception {
    Response ping = call("GET", "/v2/", null);
    assertThat(ping.getStatus().getCode(), is(200));
    assertThat(ping.getHeaders().get("Docker-Distribution-API-Version"), is("registry/2.0"));
  }

  @Test
  public void unknownBlobsAnswerTheRegistryErrorCode() throws Exception {
    Response response = call("HEAD", "/v2/" + NAME + "/blobs/sha256:" + "e".repeat(64), null);
    assertThat(response.getStatus().getCode(), is(404));
    assertThat(read(response), containsString("BLOB_UNKNOWN"));
  }

  @Test
  public void pushesBlobsAndAManifestThenPullsThemByTagAndDigest() throws Exception {
    String config = push("{\"os\":\"linux\"}".getBytes(StandardCharsets.UTF_8));
    String layer = push("layer-bytes".getBytes(StandardCharsets.UTF_8));
    assertThat(call("HEAD", "/v2/" + NAME + "/blobs/" + layer, null).getStatus().getCode(), is(200));

    byte[] manifest = ("{\"schemaVersion\":2,\"mediaType\":\"" + DockerManifest.DOCKER_V2
        + "\",\"config\":{\"digest\":\"" + config + "\"},\"layers\":[{\"digest\":\"" + layer + "\"}]}")
        .getBytes(StandardCharsets.UTF_8);
    String digest = DockerUploadsTest.digestOf(manifest);
    Response put = call("PUT", "/v2/" + NAME + "/manifests/v1", manifest);
    assertThat(put.getStatus().getCode(), is(201));
    assertThat(put.getHeaders().get("Docker-Content-Digest"), is(digest));
    assertThat(put.getHeaders().get("Location"), is("/v2/" + NAME + "/manifests/" + digest));

    Response byTag = call("GET", "/v2/" + NAME + "/manifests/v1", null);
    assertThat(byTag.getStatus().getCode(), is(200));
    assertThat(byTag.getHeaders().get("Docker-Content-Digest"), is(digest));
    assertThat(byTag.getPayload().getContentType(), is(DockerManifest.DOCKER_V2));
    assertThat(call("GET", "/v2/" + NAME + "/manifests/" + digest, null).getStatus().getCode(), is(200));

    Response list = call("GET", "/v2/" + NAME + "/tags/list", null);
    assertThat(read(list), is("{\"name\":\"" + NAME + "\",\"tags\":[\"v1\"]}"));
  }

  @Test
  public void refusesAManifestWhoseBlobsWereNotPushed() throws Exception {
    byte[] manifest = ("{\"schemaVersion\":2,\"mediaType\":\"" + DockerManifest.DOCKER_V2
        + "\",\"config\":{\"digest\":\"sha256:" + "c".repeat(64) + "\"},\"layers\":[]}")
        .getBytes(StandardCharsets.UTF_8);
    Response put = call("PUT", "/v2/" + NAME + "/manifests/v1", manifest);
    assertThat(put.getStatus().getCode(), is(400));
    assertThat(read(put), containsString("MANIFEST_BLOB_UNKNOWN"));
    assertThat(tags.isEmpty(), is(true));
  }

  @Test
  public void refusesAManifestPutByADifferentDigest() throws Exception {
    byte[] manifest = ("{\"schemaVersion\":2,\"mediaType\":\"" + DockerManifest.OCI_INDEX + "\",\"manifests\":[]}")
        .getBytes(StandardCharsets.UTF_8);
    Response put = call("PUT", "/v2/" + NAME + "/manifests/sha256:" + "0".repeat(64), manifest);
    assertThat(put.getStatus().getCode(), is(400));
    assertThat(read(put), containsString("DIGEST_INVALID"));
  }

  @Test
  public void refusesABlobWhoseDigestDoesNotMatch() throws Exception {
    String location = call("POST", "/v2/" + NAME + "/blobs/uploads/", null).getHeaders().get("Location");
    call("PATCH", location, "abc".getBytes(StandardCharsets.UTF_8));
    Response done = call("PUT", location, null, "digest", "sha256:" + "0".repeat(64));
    assertThat(done.getStatus().getCode(), is(400));
    assertThat(read(done), containsString("DIGEST_INVALID"));
  }

  @Test
  public void deletesThroughTheRegistryApiAreUnsupported() throws Exception {
    Response response = call("DELETE", "/v2/" + NAME + "/manifests/v1", null);
    assertThat(response.getStatus().getCode(), is(405));
    assertThat(read(response), containsString("UNSUPPORTED"));
  }

  @Test
  public void unknownPathsAreNotFound() throws Exception {
    assertThat(call("GET", "/v2/App/manifests/latest", null).getStatus().getCode(), is(404));
  }
}
