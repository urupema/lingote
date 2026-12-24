/*
 * Lingote — Docker Registry v2 hosted format.
 * Made available under the terms of the Eclipse Public License Version 1.0,
 * which accompanies this distribution and is available at http://www.eclipse.org/legal/epl-v10.html.
 */
package org.sonatype.nexus.repository.docker.internal;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import javax.inject.Inject;
import javax.inject.Named;

import org.sonatype.nexus.blobstore.api.Blob;
import org.sonatype.nexus.common.app.ApplicationDirectories;
import org.sonatype.nexus.repository.config.Configuration;
import org.sonatype.nexus.repository.content.facet.ContentFacetSupport;
import org.sonatype.nexus.repository.content.fluent.FluentAsset;
import org.sonatype.nexus.repository.content.store.FormatStoreManager;
import org.sonatype.nexus.repository.view.payloads.BytesPayload;
import org.sonatype.nexus.repository.view.payloads.TempBlob;

import com.google.common.collect.ImmutableList;

import static org.sonatype.nexus.common.hash.HashAlgorithm.SHA1;
import static org.sonatype.nexus.common.hash.HashAlgorithm.SHA256;
import static org.sonatype.nexus.blobstore.api.BlobStore.CONTENT_TYPE_HEADER;
import static org.sonatype.nexus.repository.view.ContentTypes.APPLICATION_OCTET_STREAM;

/**
 * Registry content in the repository's own store. A tag is a component
 * ({@code name}, version = tag) owning the manifest asset at
 * {@code /v2/<name>/manifests/<tag>}; blobs and digest-addressed manifests
 * are assets without a component, so search only ever lists tags.
 */
@Named(DockerFormat.NAME)
public class DockerContentFacetImpl
    extends ContentFacetSupport
    implements DockerContentFacet
{
  private static final List<org.sonatype.nexus.common.hash.HashAlgorithm> HASHING = ImmutableList.of(SHA1, SHA256);

  private static final String DIGEST = "digest";

  private final ApplicationDirectories directories;

  private Path uploads;

  private final Map<String, DockerUploads> uploadSessions = new ConcurrentHashMap<>();

  @Inject
  public DockerContentFacetImpl(
      @Named(DockerFormat.NAME) final FormatStoreManager formatStoreManager,
      final ApplicationDirectories directories)
  {
    super(formatStoreManager);
    this.directories = directories;
  }

  @Override
  protected void doInit(final Configuration configuration) throws Exception {
    super.doInit(configuration);
    uploads = directories.getTemporaryDirectory().toPath().resolve("docker-uploads").resolve(getRepository().getName());
  }

  @Override
  public DockerUploads uploads(final String name) {
    return uploadSessions.computeIfAbsent(name, image -> DockerUploads.forImage(uploads, image));
  }

  @Override
  public Optional<DockerContent> blob(final String name, final String digest) {
    return assets().path(DockerPath.blobPath(name, digest)).find()
        .map(asset -> new DockerContent(asset.download(), digest));
  }

  @Override
  public void putBlob(final String name, final String digest, final DockerUploads.FinishedUpload upload)
      throws IOException
  {
    if (blob(name, digest).isPresent()) {
      return;
    }
    Blob blob = blobs().ingest(upload.file(), Map.of(CONTENT_TYPE_HEADER, APPLICATION_OCTET_STREAM),
        upload.hashes().get(SHA1), upload.size());
    assets().path(DockerPath.blobPath(name, digest)).kind("blob").blob(blob, upload.hashes()).save();
  }

  @Override
  public Optional<DockerContent> manifest(final String name, final String reference) {
    return assets().path(DockerPath.manifestPath(name, reference)).find()
        .map(asset -> new DockerContent(asset.download(), digestOf(asset)));
  }

  @Override
  public void putManifest(final String name, final String reference, final String digest, final byte[] body,
                          final String mediaType) throws IOException
  {
    saveManifest(name, digest, digest, body, mediaType, false);
    if (!DockerPath.isDigest(reference)) {
      saveManifest(name, reference, digest, body, mediaType, true);
    }
  }

  @Override
  public List<String> tags(final String name) {
    return List.copyOf(components().versions("", name));
  }

  private void saveManifest(final String name, final String reference, final String digest, final byte[] body,
                            final String mediaType, final boolean tag) throws IOException
  {
    try (TempBlob blob = blobs().ingest(new BytesPayload(body, mediaType), HASHING)) {
      var asset = assets().path(DockerPath.manifestPath(name, reference)).kind("manifest");
      if (tag) {
        asset = asset.component(components().name(name).namespace("").version(reference).getOrCreate());
      }
      asset.attributes(DockerFormat.NAME, Map.of(DIGEST, digest)).blob(blob).save();
    }
  }

  private static String digestOf(final FluentAsset asset) {
    return asset.attributes().child(DockerFormat.NAME).get(DIGEST, String.class);
  }
}
