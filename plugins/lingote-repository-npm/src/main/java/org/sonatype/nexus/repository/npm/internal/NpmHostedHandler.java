/*
 * Lingote npm hosted repository implementation.
 * Distributed under EPL-1.0.
 */
package org.sonatype.nexus.repository.npm.internal;

import java.io.IOException;
import java.io.OutputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import javax.inject.Named;
import javax.inject.Singleton;

import org.sonatype.goodies.common.ComponentSupport;
import org.sonatype.nexus.repository.Repository;
import org.sonatype.nexus.repository.http.HttpResponses;
import org.sonatype.nexus.repository.view.Context;
import org.sonatype.nexus.repository.view.Handler;
import org.sonatype.nexus.repository.view.Payload;
import org.sonatype.nexus.repository.view.Response;
import org.sonatype.nexus.repository.view.payloads.PathPayload;
import org.sonatype.nexus.repository.view.matchers.token.TokenMatcher;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.JsonToken;

import static com.google.common.base.Preconditions.checkState;
import static org.sonatype.nexus.repository.http.HttpMethods.DELETE;
import static org.sonatype.nexus.repository.http.HttpMethods.GET;
import static org.sonatype.nexus.repository.http.HttpMethods.HEAD;
import static org.sonatype.nexus.repository.http.HttpMethods.PUT;

@Named
@Singleton
public class NpmHostedHandler extends ComponentSupport implements Handler {
  private static final JsonFactory JSON = new JsonFactory();
  private static final Pattern ATTACHMENT_NAME = Pattern.compile(
      "(?:@[a-z0-9][a-z0-9._-]{0,213}/)?[a-z0-9][a-z0-9._~-]{0,254}");

  @Override
  public Response handle(final Context context) throws Exception {
    TokenMatcher.State state = context.getAttributes().require(TokenMatcher.State.class);
    String path = state.getTokens().get("path");
    checkState(path != null && !path.isBlank(), "Missing npm path");
    Repository repository = context.getRepository();
    NpmContentFacet content = repository.facet(NpmContentFacet.class);
    switch (context.getRequest().getAction()) {
      case GET:
      case HEAD:
        return content.get(path).map(HttpResponses::ok).orElseGet(() -> HttpResponses.notFound(path));
      case PUT:
        Payload payload = context.getRequest().getPayload();
        if (payload.getContentType() != null && payload.getContentType().toLowerCase().contains("json")) {
          Response response = publish(path, payload, content);
          if (response != null) {
            return response;
          }
        }
        content.put(path, payload);
        return HttpResponses.created();
      case DELETE:
        return content.delete(path) ? HttpResponses.noContent() : HttpResponses.notFound(path);
      default:
        return HttpResponses.methodNotAllowed(context.getRequest().getAction(), GET, HEAD, PUT, DELETE);
    }
  }

  /**
   * Store npm publish metadata and stream each base64 attachment to a temporary
   * file so large package archives do not need to be held in heap memory.
   * Returns null when the JSON is a metadata update without attachments.
   */
  private Response publish(final String requestPath, final Payload payload, final NpmContentFacet content)
      throws IOException
  {
    Path metadataFile = Files.createTempFile("lingote-npm-metadata-", ".json");
    List<Attachment> attachments = new ArrayList<>();
    String packageName = null;
    boolean hasAttachments = false;
    try {
      try (JsonParser parser = JSON.createParser(payload.openInputStream());
           JsonGenerator generator = JSON.createGenerator(Files.newOutputStream(metadataFile))) {
        if (parser.nextToken() != JsonToken.START_OBJECT) {
          log.warn("Rejecting npm publish payload whose root is not an object");
          return HttpResponses.badRequest("npm package metadata must be a JSON object");
        }
        generator.writeStartObject();
        while (parser.nextToken() != JsonToken.END_OBJECT) {
          if (parser.currentToken() != JsonToken.FIELD_NAME) {
            log.warn("Rejecting malformed npm publish metadata");
            return HttpResponses.badRequest("invalid npm package metadata");
          }
          String field = parser.currentName();
          JsonToken valueToken = parser.nextToken();
          if ("name".equals(field) && valueToken == JsonToken.VALUE_STRING) {
            packageName = parser.getValueAsString();
          }
          if ("_attachments".equals(field)) {
            hasAttachments = true;
            readAttachments(parser, attachments);
          }
          else {
            generator.writeFieldName(field);
            generator.copyCurrentStructure(parser);
          }
        }
        generator.writeEndObject();
      }

      if (!hasAttachments) {
        return null;
      }
      String normalizedPackageName = packageName == null ? "" : normalizePath(packageName);
      String normalizedRequestPath = normalizePath(requestPath);
      if (normalizedPackageName.isBlank() || !normalizedPackageName.equals(normalizedRequestPath)) {
        log.warn("Rejecting npm publish package path mismatch: metadata='{}', request='{}'",
            normalizedPackageName, normalizedRequestPath);
        return HttpResponses.badRequest("npm package name must match the publish request path");
      }

      String packageAssetPath = "/" + normalizedPackageName;
      for (Attachment attachment : attachments) {
        content.put(packageAssetPath + "/-/" + attachment.name,
            new PathPayload(attachment.path, "application/octet-stream"));
      }
      content.put("/" + normalizedRequestPath, new PathPayload(metadataFile, "application/json"));
      return HttpResponses.created();
    }
    catch (JsonProcessingException | InvalidNpmPublishException e) {
      log.warn("Rejecting invalid npm publish metadata: {}", e.getMessage());
      return HttpResponses.badRequest("Invalid npm publish metadata");
    }
    finally {
      Files.deleteIfExists(metadataFile);
      for (Attachment attachment : attachments) {
        Files.deleteIfExists(attachment.path);
      }
    }
  }

  private void readAttachments(final JsonParser parser, final List<Attachment> attachments) throws IOException {
    if (parser.currentToken() != JsonToken.START_OBJECT) {
      throw new InvalidNpmPublishException("npm _attachments must be an object");
    }
    while (parser.nextToken() != JsonToken.END_OBJECT) {
      if (parser.currentToken() != JsonToken.FIELD_NAME) {
        throw new InvalidNpmPublishException("invalid npm attachment entry");
      }
      String name = parser.currentName();
      if (!ATTACHMENT_NAME.matcher(name).matches() || name.equals(".") || name.equals("..")) {
        throw new InvalidNpmPublishException("invalid npm attachment name: " + name);
      }
      if (parser.nextToken() != JsonToken.START_OBJECT) {
        throw new InvalidNpmPublishException("invalid npm attachment metadata");
      }
      Path path = Files.createTempFile("lingote-npm-attachment-", ".blob");
      boolean hasData = false;
      boolean added = false;
      Long expectedLength = null;
      try {
        while (parser.nextToken() != JsonToken.END_OBJECT) {
          if (parser.currentToken() != JsonToken.FIELD_NAME) {
            throw new InvalidNpmPublishException("invalid npm attachment metadata");
          }
          String field = parser.currentName();
          JsonToken token = parser.nextToken();
          if ("data".equals(field)) {
            if (token != JsonToken.VALUE_STRING || hasData) {
              throw new InvalidNpmPublishException("npm attachment data must be base64 text");
            }
            try (OutputStream output = Files.newOutputStream(path)) {
              parser.readBinaryValue(output);
            }
            hasData = true;
          }
          else if ("length".equals(field) && token != null && token.isNumeric()) {
            expectedLength = parser.getLongValue();
          }
          else {
            parser.skipChildren();
          }
        }
        if (!hasData) {
          throw new InvalidNpmPublishException("npm attachment data is missing");
        }
        if (expectedLength != null && (expectedLength < 0 || Files.size(path) != expectedLength)) {
          throw new InvalidNpmPublishException("npm attachment length does not match its content");
        }
        attachments.add(new Attachment(name, path));
        added = true;
      }
      finally {
        if (!added) {
          Files.deleteIfExists(path);
        }
      }
    }
  }

  private String normalizePath(final String path) {
    String decoded = URLDecoder.decode(path.replace("+", "%2B"), StandardCharsets.UTF_8);
    while (decoded.startsWith("/")) {
      decoded = decoded.substring(1);
    }
    while (decoded.endsWith("/")) {
      decoded = decoded.substring(0, decoded.length() - 1);
    }
    return decoded;
  }

  private static final class Attachment {
    private final String name;
    private final Path path;

    private Attachment(final String name, final Path path) {
      this.name = name;
      this.path = path;
    }
  }

  private static final class InvalidNpmPublishException extends IOException {
    private InvalidNpmPublishException(final String message) {
      super(message);
    }
  }
}
