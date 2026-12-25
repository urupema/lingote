/*
 * Lingote — Docker Registry v2 hosted format.
 * Made available under the terms of the Eclipse Public License Version 1.0,
 * which accompanies this distribution and is available at http://www.eclipse.org/legal/epl-v10.html.
 */
package org.sonatype.nexus.repository.docker.internal;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.sonatype.nexus.common.hash.HashAlgorithm;

import com.google.common.hash.HashCode;
import com.google.common.hash.Hasher;

/**
 * Blob upload sessions, one file per session under {@code root}. Sessions live on the local disk
 * of the node serving them, so a registry with several writers needs sticky routing.
 */
public class DockerUploads
{
  private static final int BUFFER_SIZE = 64 * 1024;

  private final Path root;

  private final Map<String, Upload> uploads = new ConcurrentHashMap<>();

  public DockerUploads(final Path root) {
    this.root = root;
  }

  /**
   * The sessions of image {@code name} under a repository's {@code root}, so that a session id is of no use to a
   * client that may only write to another image.
   */
  static DockerUploads forImage(final Path root, final String name) {
    return new DockerUploads(root.resolve(sha256(name.getBytes(java.nio.charset.StandardCharsets.UTF_8))
        .substring("sha256:".length())));
  }

  public String start() throws IOException {
    Files.createDirectories(root);
    String id = UUID.randomUUID().toString();
    Path file = Files.createFile(root.resolve(id));
    uploads.put(id, new Upload(file));
    return id;
  }

  /** Appends {@code in} to the session while calculating the content hashes. */
  public OptionalLong append(final String id, final InputStream in) throws IOException {
    Upload upload = upload(id);
    if (upload == null) {
      return OptionalLong.empty();
    }
    synchronized (upload) {
      if (upload.finished != null) {
        throw new IllegalStateException("upload session is already finished");
      }
      try (OutputStream out = Files.newOutputStream(upload.file, StandardOpenOption.APPEND)) {
        byte[] buffer = new byte[BUFFER_SIZE];
        int length;
        while ((length = in.read(buffer)) != -1) {
          out.write(buffer, 0, length);
          upload.size += length;
        }
      }
      return OptionalLong.of(upload.size);
    }
  }

  public OptionalLong size(final String id) throws IOException {
    Upload upload = upload(id);
    if (upload == null) {
      return OptionalLong.empty();
    }
    synchronized (upload) {
      return OptionalLong.of(upload.size);
    }
  }

  /**
   * The session's file and hashes once its content matches {@code digest}; empty when there is no such session.
   * Hashes are maintained as bytes arrive so finishing a large upload does not reread the file.
   *
   * @throws IllegalArgumentException when the content does not match {@code digest}
   */
  public Optional<FinishedUpload> finish(final String id, final String digest) throws IOException {
    Upload upload = upload(id);
    if (upload == null) {
      return Optional.empty();
    }
    synchronized (upload) {
      FinishedUpload finished = upload.finished == null ? hashFile(upload.file) : upload.finished;
      String actualDigest = "sha256:" + finished.hashes().get(HashAlgorithm.SHA256);
      if (!digest.equals(actualDigest)) {
        throw new IllegalArgumentException("upload does not match its digest (expected " + digest
            + ", calculated " + actualDigest + ", size " + finished.size() + " bytes)");
      }
      if (upload.finished == null) {
        upload.finished = finished;
      }
      return Optional.of(upload.finished);
    }
  }

  public void cancel(final String id) throws IOException {
    if (!DockerPath.isUuid(id)) {
      return;
    }
    Upload upload = uploads.remove(id);
    if (upload == null) {
      Files.deleteIfExists(root.resolve(id));
    }
    else {
      synchronized (upload) {
        Files.deleteIfExists(upload.file);
      }
    }
  }

  private Upload upload(final String id) throws IOException {
    if (!DockerPath.isUuid(id)) {
      return null;
    }
    Upload upload = uploads.get(id);
    if (upload != null) {
      return upload;
    }
    Path file = root.resolve(id);
    if (!Files.isRegularFile(file)) {
      return null;
    }
    Upload restored = restore(file);
    Upload previous = uploads.putIfAbsent(id, restored);
    return previous == null ? restored : previous;
  }

  private static Upload restore(final Path file) throws IOException {
    Upload upload = new Upload(file);
    upload.size = Files.size(file);
    return upload;
  }

  private static Map<HashAlgorithm, HashCode> hashes(final Map<HashAlgorithm, Hasher> hashers) {
    Map<HashAlgorithm, HashCode> hashes = new HashMap<>();
    hashers.forEach((algorithm, hasher) -> hashes.put(algorithm, hasher.hash()));
    return Map.copyOf(hashes);
  }

  /**
   * Hashes the committed bytes on disk, rather than trusting only the hashes of input buffers.
   * This catches short writes, external modification, or storage corruption before ingest.
   */
  private static FinishedUpload hashFile(final Path file) throws IOException {
    Map<HashAlgorithm, Hasher> hashers = Map.of(
        HashAlgorithm.SHA1, HashAlgorithm.SHA1.function().newHasher(),
        HashAlgorithm.SHA256, HashAlgorithm.SHA256.function().newHasher());
    long size = 0;
    try (InputStream in = Files.newInputStream(file)) {
      byte[] buffer = new byte[BUFFER_SIZE];
      int length;
      while ((length = in.read(buffer)) != -1) {
        for (Hasher hasher : hashers.values()) {
          hasher.putBytes(buffer, 0, length);
        }
        size += length;
      }
    }
    return new FinishedUpload(file, size, hashes(hashers));
  }

  static String sha256(final byte[] data) {
    try {
      return "sha256:" + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
    }
    catch (NoSuchAlgorithmException e) {
      throw new UncheckedIOException(new IOException(e));
    }
  }

  public record FinishedUpload(Path file, long size, Map<HashAlgorithm, HashCode> hashes)
  {
    public FinishedUpload {
      hashes = Map.copyOf(hashes);
    }
  }

  private static final class Upload
  {
    private final Path file;

    private long size;

    private FinishedUpload finished;

    private Upload(final Path file) {
      this.file = file;
    }
  }
}
