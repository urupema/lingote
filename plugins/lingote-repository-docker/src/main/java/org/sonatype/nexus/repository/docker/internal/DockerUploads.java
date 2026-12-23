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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;

/**
 * Blob upload sessions, one file per session under {@code root}. Sessions live on the local disk
 * of the node serving them, so a registry with several writers needs sticky routing.
 */
public class DockerUploads
{
  private final Path root;

  public DockerUploads(final Path root) {
    this.root = root;
  }

  /**
   * The sessions of image {@code name} under a repository's {@code root}, so that a session id is of no use to a
   * client that may only write to another image.
   */
  static DockerUploads forImage(final Path root, final String name) {
    return new DockerUploads(root.resolve(sha256(name.getBytes(StandardCharsets.UTF_8)).substring("sha256:".length())));
  }

  public String start() throws IOException {
    Files.createDirectories(root);
    String id = UUID.randomUUID().toString();
    Files.createFile(root.resolve(id));
    return id;
  }

  /** Appends {@code in} to the session; empty when there is no such session. */
  public OptionalLong append(final String id, final InputStream in) throws IOException {
    Optional<Path> file = file(id);
    if (file.isEmpty()) {
      return OptionalLong.empty();
    }
    try (OutputStream out = Files.newOutputStream(file.get(), StandardOpenOption.APPEND)) {
      in.transferTo(out);
    }
    return OptionalLong.of(Files.size(file.get()));
  }

  public OptionalLong size(final String id) throws IOException {
    Optional<Path> file = file(id);
    return file.isEmpty() ? OptionalLong.empty() : OptionalLong.of(Files.size(file.get()));
  }

  /**
   * The session's file once its content hashes to {@code digest}; empty when there is no such session.
   *
   * @throws IllegalArgumentException when the content does not match {@code digest}
   */
  public Optional<Path> finish(final String id, final String digest) throws IOException {
    Optional<Path> file = file(id);
    if (file.isEmpty()) {
      return file;
    }
    if (!digest.equals(sha256(file.get()))) {
      throw new IllegalArgumentException("upload does not match its digest");
    }
    return file;
  }

  public void cancel(final String id) throws IOException {
    Optional<Path> file = file(id);
    if (file.isPresent()) {
      Files.deleteIfExists(file.get());
    }
  }

  private Optional<Path> file(final String id) {
    if (!DockerPath.isUuid(id)) {
      return Optional.empty();
    }
    Path file = root.resolve(id);
    return Files.isRegularFile(file) ? Optional.of(file) : Optional.empty();
  }

  static String sha256(final byte[] data) {
    try {
      return "sha256:" + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
    }
    catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  static String sha256(final Path file) throws IOException {
    MessageDigest sha;
    try {
      sha = MessageDigest.getInstance("SHA-256");
    }
    catch (NoSuchAlgorithmException e) {
      throw new UncheckedIOException(new IOException(e));
    }
    try (InputStream in = new DigestInputStream(Files.newInputStream(file), sha)) {
      in.transferTo(OutputStream.nullOutputStream());
    }
    return "sha256:" + HexFormat.of().formatHex(sha.digest());
  }
}
