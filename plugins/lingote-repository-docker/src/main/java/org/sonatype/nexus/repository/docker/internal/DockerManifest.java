/*
 * Lingote — Docker Registry v2 hosted format.
 * Made available under the terms of the Eclipse Public License Version 1.0,
 * which accompanies this distribution and is available at http://www.eclipse.org/legal/epl-v10.html.
 */
package org.sonatype.nexus.repository.docker.internal;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * The parts of an image manifest or index the registry checks: its media type and the digests
 * it references. Schema 1 manifests are refused.
 */
public final class DockerManifest
{
  public static final String DOCKER_V2 = "application/vnd.docker.distribution.manifest.v2+json";

  public static final String DOCKER_LIST = "application/vnd.docker.distribution.manifest.list.v2+json";

  public static final String OCI_MANIFEST = "application/vnd.oci.image.manifest.v1+json";

  public static final String OCI_INDEX = "application/vnd.oci.image.index.v1+json";

  private static final ObjectMapper MAPPER = new ObjectMapper();

  private final String mediaType;

  private final List<String> blobs;

  private final List<String> manifests;

  private DockerManifest(final String mediaType, final List<String> blobs, final List<String> manifests) {
    this.mediaType = mediaType;
    this.blobs = blobs;
    this.manifests = manifests;
  }

  public String mediaType() {
    return mediaType;
  }

  /** Blobs (config and layers) an image manifest needs. */
  public List<String> blobs() {
    return blobs;
  }

  /** Manifests an index or manifest list needs. */
  public List<String> manifests() {
    return manifests;
  }

  /**
   * @param contentType the request's Content-Type, used when the body names no mediaType
   * @throws IllegalArgumentException when the body is not a supported, well-formed manifest
   */
  public static DockerManifest parse(final byte[] body, final String contentType) {
    JsonNode root;
    try {
      root = MAPPER.readTree(body);
    }
    catch (IOException e) {
      throw new IllegalArgumentException("manifest is not JSON");
    }
    if (root == null || !root.isObject() || root.path("schemaVersion").asInt() != 2) {
      throw new IllegalArgumentException("only schema 2 manifests are supported");
    }
    String type = root.path("mediaType").isTextual() ? root.get("mediaType").asText() : mediaTypeOf(contentType);
    switch (type) {
      case DOCKER_V2:
      case OCI_MANIFEST: {
        List<String> blobs = new ArrayList<>();
        blobs.add(digestOf(root.path("config")));
        for (JsonNode layer : array(root, "layers")) {
          blobs.add(digestOf(layer));
        }
        return new DockerManifest(type, blobs, List.of());
      }
      case DOCKER_LIST:
      case OCI_INDEX: {
        List<String> manifests = new ArrayList<>();
        for (JsonNode child : array(root, "manifests")) {
          manifests.add(digestOf(child));
        }
        return new DockerManifest(type, List.of(), manifests);
      }
      default:
        throw new IllegalArgumentException("unsupported manifest media type");
    }
  }

  private static String mediaTypeOf(final String contentType) {
    return contentType == null ? "" : contentType.split(";", 2)[0].trim();
  }

  private static JsonNode array(final JsonNode root, final String field) {
    JsonNode node = root.path(field);
    if (!node.isArray()) {
      throw new IllegalArgumentException("manifest without " + field);
    }
    return node;
  }

  private static String digestOf(final JsonNode descriptor) {
    String digest = descriptor.path("digest").asText("");
    if (!DockerPath.isDigest(digest)) {
      throw new IllegalArgumentException("malformed descriptor digest");
    }
    return digest;
  }
}
