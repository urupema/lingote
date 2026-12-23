/*
 * Lingote — Docker Registry v2 hosted format.
 * Made available under the terms of the Eclipse Public License Version 1.0,
 * which accompanies this distribution and is available at http://www.eclipse.org/legal/epl-v10.html.
 */
package org.sonatype.nexus.repository.docker.internal;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;

public class DockerUploadsTest
{
  @Rule
  public TemporaryFolder folder = new TemporaryFolder();

  static String digestOf(final byte[] data) throws Exception {
    return "sha256:" + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
  }

  private static ByteArrayInputStream stream(final String text) {
    return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
  }

  @Test
  public void appendsChunksAndFinishesWithTheMatchingDigest() throws Exception {
    DockerUploads uploads = new DockerUploads(folder.getRoot().toPath());
    String id = uploads.start();
    assertThat(uploads.append(id, stream("hello ")).getAsLong(), is(6L));
    assertThat(uploads.append(id, stream("world")).getAsLong(), is(11L));
    assertThat(uploads.size(id).getAsLong(), is(11L));

    Path file = uploads.finish(id, digestOf("hello world".getBytes(StandardCharsets.UTF_8))).orElseThrow();
    assertThat(Files.readString(file), is("hello world"));
    uploads.cancel(id);
    assertThat(uploads.size(id).isPresent(), is(false));
  }

  @Test(expected = IllegalArgumentException.class)
  public void refusesADigestThatDoesNotMatch() throws Exception {
    DockerUploads uploads = new DockerUploads(folder.getRoot().toPath());
    String id = uploads.start();
    uploads.append(id, stream("data"));
    uploads.finish(id, "sha256:" + "0".repeat(64));
  }

  @Test
  public void unknownOrForgedIdsAreAbsent() throws Exception {
    DockerUploads uploads = new DockerUploads(folder.getRoot().toPath());
    assertThat(uploads.size("0f8fad5b-d9cb-469f-a165-70867728950e").isPresent(), is(false));
    assertThat(uploads.append("../../etc/passwd", stream("x")).isPresent(), is(false));
    assertThat(uploads.finish("../x", "sha256:" + "0".repeat(64)).isPresent(), is(false));
  }

  @Test
  public void aSessionBelongsToTheImageThatOpenedIt() throws Exception {
    DockerUploads mine = DockerUploads.forImage(folder.getRoot().toPath(), "project-a/app");
    DockerUploads other = DockerUploads.forImage(folder.getRoot().toPath(), "project-b/app");
    String id = mine.start();
    assertThat(other.size(id).isPresent(), is(false));
    assertThat(other.append(id, stream("x")).isPresent(), is(false));
    other.cancel(id);
    assertThat(mine.size(id).getAsLong(), is(0L));
  }
}
