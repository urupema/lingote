/*
 * Lingote — Docker Registry v2 hosted format.
 * Made available under the terms of the Eclipse Public License Version 1.0,
 * which accompanies this distribution and is available at http://www.eclipse.org/legal/epl-v10.html.
 */
package org.sonatype.nexus.repository.docker.internal;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;

import javax.annotation.Nonnull;
import javax.inject.Named;
import javax.inject.Singleton;

import org.sonatype.goodies.common.ComponentSupport;
import org.sonatype.nexus.repository.view.Context;
import org.sonatype.nexus.repository.view.Handler;
import org.sonatype.nexus.repository.view.Payload;
import org.sonatype.nexus.repository.view.Request;
import org.sonatype.nexus.repository.view.Response;
import org.sonatype.nexus.repository.view.Status;
import org.sonatype.nexus.repository.view.payloads.StringPayload;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * The Docker Registry HTTP API v2 of a hosted repository: ping, blob uploads, blobs, manifests
 * and tag lists. Locations are absolute {@code /v2/...} paths, so the repository must be served at
 * the registry root (see {@link DockerRootServlet}).
 */
@Named
@Singleton
public class DockerRegistryHandler
    extends ComponentSupport
    implements Handler
{
  static final String API_VERSION = "Docker-Distribution-API-Version";

  static final String CONTENT_DIGEST = "Docker-Content-Digest";

  private static final String UPLOAD_UUID = "Docker-Upload-UUID";

  private static final String JSON = "application/json";

  /** Manifests above this size are refused, as reference registries do. */
  static final int MAX_MANIFEST_BYTES = 4 * 1024 * 1024;

  private static final ObjectMapper MAPPER = new ObjectMapper();

  @Nonnull
  @Override
  public Response handle(@Nonnull final Context context) throws Exception {
    Request request = context.getRequest();
    Optional<DockerPath> parsed = DockerPath.parse(request.getPath());
    if (parsed.isEmpty()) {
      return error(404, "NAME_INVALID", "invalid repository name or route");
    }
    DockerPath path = parsed.get();
    DockerContentFacet store = context.getRepository().facet(DockerContentFacet.class);
    String method = request.getAction();
    switch (path.kind()) {
      case PING:
        return isRead(method) ? json(200, "{}").build() : unsupported();
      case TAGS:
        return isRead(method) ? tags(store, path.name()) : unsupported();
      case BLOB:
        return isRead(method) ? blob(store, path) : unsupported();
      case MANIFEST:
        if (isRead(method)) {
          return manifest(store, path);
        }
        return "PUT".equals(method) ? putManifest(store, path, request.getPayload()) : unsupported();
      case UPLOAD_START:
        return "POST".equals(method) ? startUpload(store, path.name(), request) : unsupported();
      case UPLOAD:
        return upload(store, path, method, request);
      default:
        return unsupported();
    }
  }

  private static boolean isRead(final String method) {
    return "GET".equals(method) || "HEAD".equals(method);
  }

  private Response tags(final DockerContentFacet store, final String name) throws IOException {
    List<String> tags = store.tags(name);
    if (tags.isEmpty()) {
      return error(404, "NAME_UNKNOWN", "repository name not known to registry");
    }
    ObjectNode body = MAPPER.createObjectNode().put("name", name);
    ArrayNode list = body.putArray("tags");
    tags.stream().sorted().forEach(list::add);
    return json(200, MAPPER.writeValueAsString(body)).build();
  }

  private Response blob(final DockerContentFacet store, final DockerPath path) throws IOException {
    return store.blob(path.name(), path.reference())
        .map(DockerRegistryHandler::content)
        .orElseGet(() -> error(404, "BLOB_UNKNOWN", "blob unknown to registry"));
  }

  private Response manifest(final DockerContentFacet store, final DockerPath path) throws IOException {
    return store.manifest(path.name(), path.reference())
        .map(DockerRegistryHandler::content)
        .orElseGet(() -> error(404, "MANIFEST_UNKNOWN", "manifest unknown"));
  }

  private Response putManifest(final DockerContentFacet store, final DockerPath path, final Payload payload)
      throws IOException
  {
    if (payload == null) {
      return error(400, "MANIFEST_INVALID", "manifest body is required");
    }
    byte[] body;
    try (InputStream in = payload.openInputStream()) {
      body = in.readNBytes(MAX_MANIFEST_BYTES + 1);
    }
    if (body.length > MAX_MANIFEST_BYTES) {
      return error(413, "SIZE_INVALID", "manifest too large");
    }
    DockerManifest manifest;
    try {
      manifest = DockerManifest.parse(body, payload.getContentType());
    }
    catch (IllegalArgumentException e) {
      return error(400, "MANIFEST_INVALID", e.getMessage());
    }
    String digest = DockerUploads.sha256(body);
    if (DockerPath.isDigest(path.reference()) && !digest.equals(path.reference())) {
      return error(400, "DIGEST_INVALID", "manifest does not match the digest it was put by");
    }
    for (String blob : manifest.blobs()) {
      if (store.blob(path.name(), blob).isEmpty()) {
        return error(400, "MANIFEST_BLOB_UNKNOWN", "manifest references a blob unknown to registry");
      }
    }
    for (String child : manifest.manifests()) {
      if (store.manifest(path.name(), child).isEmpty()) {
        return error(400, "MANIFEST_UNKNOWN", "index references a manifest unknown to registry");
      }
    }
    store.putManifest(path.name(), path.reference(), digest, body, manifest.mediaType());
    return empty(201)
        .header("Location", DockerPath.manifestPath(path.name(), digest))
        .header(CONTENT_DIGEST, digest)
        .build();
  }

  private Response startUpload(final DockerContentFacet store, final String name, final Request request)
      throws IOException
  {
    DockerUploads uploads = store.uploads(name);
    String id = uploads.start();
    String digest = request.getParameters().get("digest");
    if (digest != null) {
      // Monolithic upload: the body is the whole blob.
      return finishUpload(store, name, id, digest, request.getPayload());
    }
    return accepted(name, id, 0);
  }

  private Response upload(final DockerContentFacet store, final DockerPath path, final String method,
                          final Request request) throws IOException
  {
    DockerUploads uploads = store.uploads(path.name());
    String id = path.reference();
    switch (method) {
      case "GET": {
        OptionalLong size = uploads.size(id);
        return size.isPresent()
            ? withRange(empty(204), path.name(), id, size.getAsLong()).build()
            : uploadUnknown();
      }
      case "PATCH": {
        OptionalLong size = append(uploads, id, request.getPayload());
        return size.isPresent() ? accepted(path.name(), id, size.getAsLong()) : uploadUnknown();
      }
      case "PUT": {
        String digest = request.getParameters().get("digest");
        if (digest == null || !DockerPath.isDigest(digest)) {
          return error(400, "DIGEST_INVALID", "a sha256 digest parameter is required");
        }
        return finishUpload(store, path.name(), id, digest, request.getPayload());
      }
      case "DELETE":
        if (uploads.size(id).isEmpty()) {
          return uploadUnknown();
        }
        uploads.cancel(id);
        return empty(204).build();
      default:
        return unsupported();
    }
  }

  private Response finishUpload(final DockerContentFacet store, final String name, final String id,
                                final String digest, final Payload payload) throws IOException
  {
    DockerUploads uploads = store.uploads(name);
    if (!DockerPath.isDigest(digest)) {
      uploads.cancel(id);
      return error(400, "DIGEST_INVALID", "a sha256 digest parameter is required");
    }
    if (append(uploads, id, payload).isEmpty()) {
      return uploadUnknown();
    }
    DockerUploads.FinishedUpload finished;
    try {
      Optional<DockerUploads.FinishedUpload> result = uploads.finish(id, digest);
      if (result.isEmpty()) {
        uploads.cancel(id);
        return uploadUnknown();
      }
      finished = result.get();
    }
    catch (IllegalArgumentException e) {
      log.warn("Docker upload digest validation failed for repository {} upload {}: {}", name, id, e.getMessage());
      uploads.cancel(id);
      return error(400, "DIGEST_INVALID", "provided digest did not match uploaded content");
    }
    try {
      store.putBlob(name, digest, finished);
    }
    catch (IllegalArgumentException e) {
      log.error("Docker blob storage rejected repository {} upload {} for digest {}", name, id, digest, e);
      return error(400, "DIGEST_INVALID", "blob storage rejected uploaded content");
    }
    finally {
      uploads.cancel(id);
    }
    return empty(201)
        .header("Location", DockerPath.blobPath(name, digest))
        .header(CONTENT_DIGEST, digest)
        .build();
  }

  private static OptionalLong append(final DockerUploads uploads, final String id, final Payload payload)
      throws IOException
  {
    if (payload == null) {
      return uploads.size(id);
    }
    try (InputStream in = payload.openInputStream()) {
      return uploads.append(id, in);
    }
  }

  private static Response accepted(final String name, final String id, final long size) {
    return withRange(empty(202), name, id, size).build();
  }

  private static Response.Builder withRange(final Response.Builder builder, final String name, final String id,
                                            final long size)
  {
    return builder
        .header("Location", DockerPath.uploadPath(name, id))
        .header(UPLOAD_UUID, id)
        .header("Range", "0-" + Math.max(0, size - 1));
  }

  private static Response content(final DockerContent stored) {
    return new Response.Builder()
        .status(Status.success(200))
        .header(API_VERSION, "registry/2.0")
        .header(CONTENT_DIGEST, stored.digest())
        .header("ETag", "\"" + stored.digest() + "\"")
        .payload(stored.content())
        .build();
  }

  private static Response uploadUnknown() {
    return error(404, "BLOB_UPLOAD_UNKNOWN", "blob upload unknown to registry");
  }

  private static Response unsupported() {
    return error(405, "UNSUPPORTED", "the operation is unsupported");
  }

  private static Response.Builder empty(final int status) {
    return new Response.Builder()
        .status(Status.success(status))
        .header(API_VERSION, "registry/2.0")
        .header("Content-Length", "0");
  }

  private static Response.Builder json(final int status, final String body) {
    return new Response.Builder()
        .status(status < 400 ? Status.success(status) : Status.failure(status))
        .header(API_VERSION, "registry/2.0")
        .payload(new StringPayload(body, JSON));
  }

  /** A registry error body, as clients parse it. */
  static Response error(final int status, final String code, final String message) {
    ObjectNode body = MAPPER.createObjectNode();
    body.putArray("errors").addObject().put("code", code).put("message", message);
    return json(status, body.toString()).build();
  }
}
