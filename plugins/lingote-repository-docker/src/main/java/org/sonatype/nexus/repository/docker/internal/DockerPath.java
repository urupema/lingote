/*
 * Lingote — Docker Registry v2 hosted format.
 * Made available under the terms of the Eclipse Public License Version 1.0,
 * which accompanies this distribution and is available at http://www.eclipse.org/legal/epl-v10.html.
 */
package org.sonatype.nexus.repository.docker.internal;

import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * A Docker Registry HTTP API v2 route, parsed from a repository-relative path. Names, tags,
 * digests and upload ids are validated here, so nothing downstream sees an unchecked segment.
 */
public final class DockerPath
{
  public enum Kind
  {
    PING, TAGS, MANIFEST, BLOB, UPLOAD_START, UPLOAD
  }

  public static final String ROOT = "/v2/";

  private static final Pattern COMPONENT = Pattern.compile("[a-z0-9]+(?:(?:[._]|__|-+)[a-z0-9]+)*");

  private static final Pattern TAG = Pattern.compile("[A-Za-z0-9_][A-Za-z0-9._-]{0,127}");

  /** Only sha256 is accepted: it is what clients send and what the store checksums. */
  public static final Pattern DIGEST = Pattern.compile("sha256:[a-f0-9]{64}");

  private static final int MAX_NAME = 255;

  private final Kind kind;

  private final String name;

  private final String reference;

  private DockerPath(final Kind kind, final String name, final String reference) {
    this.kind = kind;
    this.name = name;
    this.reference = reference;
  }

  public Kind kind() {
    return kind;
  }

  public String name() {
    return name;
  }

  /** The tag or digest of a manifest, the digest of a blob, or the id of an upload. */
  public String reference() {
    return reference;
  }

  public static Optional<DockerPath> parse(final String path) {
    if (path == null || !path.startsWith(ROOT)) {
      return Optional.empty();
    }
    if (path.equals(ROOT)) {
      return Optional.of(new DockerPath(Kind.PING, null, null));
    }
    String rest = path.substring(ROOT.length());
    if (rest.endsWith("/tags/list")) {
      return route(Kind.TAGS, rest.substring(0, rest.length() - "/tags/list".length()), null);
    }
    if (rest.endsWith("/blobs/uploads/")) {
      return route(Kind.UPLOAD_START, rest.substring(0, rest.length() - "/blobs/uploads/".length()), null);
    }
    int slash = rest.lastIndexOf('/');
    if (slash < 0) {
      return Optional.empty();
    }
    String last = rest.substring(slash + 1);
    String head = rest.substring(0, slash);
    if (head.endsWith("/blobs/uploads")) {
      return isUuid(last)
          ? route(Kind.UPLOAD, head.substring(0, head.length() - "/blobs/uploads".length()), last)
          : Optional.empty();
    }
    if (head.endsWith("/blobs")) {
      return DIGEST.matcher(last).matches()
          ? route(Kind.BLOB, head.substring(0, head.length() - "/blobs".length()), last)
          : Optional.empty();
    }
    if (head.endsWith("/manifests")) {
      return TAG.matcher(last).matches() || DIGEST.matcher(last).matches()
          ? route(Kind.MANIFEST, head.substring(0, head.length() - "/manifests".length()), last)
          : Optional.empty();
    }
    return Optional.empty();
  }

  public static boolean isDigest(final String reference) {
    return DIGEST.matcher(reference).matches();
  }

  public static String manifestPath(final String name, final String reference) {
    return ROOT + name + "/manifests/" + reference;
  }

  public static String blobPath(final String name, final String digest) {
    return ROOT + name + "/blobs/" + digest;
  }

  public static String uploadPath(final String name, final String id) {
    return ROOT + name + "/blobs/uploads/" + id;
  }

  private static Optional<DockerPath> route(final Kind kind, final String name, final String reference) {
    return isName(name) ? Optional.of(new DockerPath(kind, name, reference)) : Optional.empty();
  }

  private static boolean isName(final String name) {
    if (name.isEmpty() || name.length() > MAX_NAME) {
      return false;
    }
    for (String component : name.split("/", -1)) {
      if (!COMPONENT.matcher(component).matches()) {
        return false;
      }
    }
    return true;
  }

  static boolean isUuid(final String id) {
    try {
      return UUID.fromString(id).toString().equals(id);
    }
    catch (IllegalArgumentException e) {
      return false;
    }
  }
}
