/*
 * Lingote — Docker Registry v2 hosted format.
 * Made available under the terms of the Eclipse Public License Version 1.0,
 * which accompanies this distribution and is available at http://www.eclipse.org/legal/epl-v10.html.
 */
package org.sonatype.nexus.repository.docker.internal;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;

import org.sonatype.nexus.common.hash.HashAlgorithm;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import com.google.common.hash.Hashing;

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

    DockerUploads.FinishedUpload finished =
        uploads.finish(id, digestOf("hello world".getBytes(StandardCharsets.UTF_8))).orElseThrow();
    assertThat(Files.readString(finished.file()), is("hello world"));
    assertThat(finished.size(), is(11L));
    byte[] content = "hello world".getBytes(StandardCharsets.UTF_8);
    assertThat(finished.hashes().get(HashAlgorithm.SHA1), is(Hashing.sha1().hashBytes(content)));
    assertThat(finished.hashes().get(HashAlgorithm.SHA256), is(Hashing.sha256().hashBytes(content)));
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
  public void restoresHashesForAnUploadSessionAfterRestart() throws Exception {
    DockerUploads uploads = new DockerUploads(folder.getRoot().toPath());
    String id = uploads.start();
    uploads.append(id, stream("large layer"));

    DockerUploads restarted = new DockerUploads(folder.getRoot().toPath());
    DockerUploads.FinishedUpload finished =
        restarted.finish(id, digestOf("large layer".getBytes(StandardCharsets.UTF_8))).orElseThrow();

    assertThat(finished.size(), is(11L));
    assertThat(finished.hashes().get(HashAlgorithm.SHA1),
        is(Hashing.sha1().hashBytes("large layer".getBytes(StandardCharsets.UTF_8))));
  }

  @Test
  public void repeatingFinishReturnsTheSameHashes() throws Exception {
    DockerUploads uploads = new DockerUploads(folder.getRoot().toPath());
    String id = uploads.start();
    uploads.append(id, stream("retry"));
    String digest = digestOf("retry".getBytes(StandardCharsets.UTF_8));

    DockerUploads.FinishedUpload first = uploads.finish(id, digest).orElseThrow();
    DockerUploads.FinishedUpload second = uploads.finish(id, digest).orElseThrow();

    assertThat(second, is(first));
  }

  @Test
  public void finishVerifiesTheBytesActuallyStoredOnDisk() throws Exception {
    DockerUploads uploads = new DockerUploads(folder.getRoot().toPath());
    String id = uploads.start();
    byte[] original = "validated input".getBytes(StandardCharsets.UTF_8);
    uploads.append(id, new ByteArrayInputStream(original));
    Files.write(folder.getRoot().toPath().resolve(id),
        "changed on disk".getBytes(StandardCharsets.UTF_8));

    try {
      uploads.finish(id, digestOf(original));
      throw new AssertionError("finish should reject content changed after upload");
    }
    catch (IllegalArgumentException expected) {
      assertThat(expected.getMessage().contains("calculated sha256:"), is(true));
    }
  }

  @Test
  public void finishesMultipleLargeChunksUsingThePersistedContent() throws Exception {
    DockerUploads uploads = new DockerUploads(folder.getRoot().toPath());
    String id = uploads.start();
    byte[] expected = new byte[12 * 1024 * 1024];
    for (int i = 0; i < expected.length; i++) {
      expected[i] = (byte) (i * 31 + i / 97);
    }
    ByteArrayOutputStream actual = new ByteArrayOutputStream(expected.length);
    for (int offset = 0; offset < expected.length; offset += 4 * 1024 * 1024) {
      int end = Math.min(offset + 4 * 1024 * 1024, expected.length);
      byte[] chunk = Arrays.copyOfRange(expected, offset, end);
      uploads.append(id, new ByteArrayInputStream(chunk));
      actual.write(chunk);
    }

    DockerUploads.FinishedUpload finished = uploads.finish(id, digestOf(expected)).orElseThrow();
    assertThat(finished.size(), is((long) expected.length));
    assertThat(Files.readAllBytes(finished.file()), is(actual.toByteArray()));
    assertThat(finished.hashes().get(HashAlgorithm.SHA1), is(Hashing.sha1().hashBytes(expected)));
  }

  @Test
  public void cancellationAfterRestartRemovesTheUploadFile() throws Exception {
    DockerUploads uploads = new DockerUploads(folder.getRoot().toPath());
    String id = uploads.start();
    uploads.append(id, stream("cancel me"));

    DockerUploads restarted = new DockerUploads(folder.getRoot().toPath());
    restarted.cancel(id);

    assertThat(Files.exists(folder.getRoot().toPath().resolve(id)), is(false));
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
