/*
 * Lingote — Docker Registry v2 hosted format.
 * Made available under the terms of the Eclipse Public License Version 1.0,
 * which accompanies this distribution and is available at http://www.eclipse.org/legal/epl-v10.html.
 */
package org.sonatype.nexus.repository.docker.internal;

import javax.inject.Named;
import javax.inject.Singleton;

import org.sonatype.nexus.repository.rest.SearchResourceExtension;
import org.sonatype.nexus.repository.rest.api.AssetXO;
import org.sonatype.nexus.repository.rest.api.ComponentXO;
import org.sonatype.nexus.repository.search.ComponentSearchResult;

/**
 * Search answers Docker asset paths as {@code v2/<name>/manifests/<tag>},
 * relative to the registry root, which is what registry clients such as
 * Forja match tags by. Other formats keep their stored paths.
 */
@Named
@Singleton
public class DockerSearchResourceExtension
    implements SearchResourceExtension
{
  @Override
  public ComponentXO updateComponentXO(final ComponentXO component, final ComponentSearchResult hit) {
    if (DockerFormat.NAME.equals(component.getFormat())) {
      for (AssetXO asset : component.getAssets()) {
        if (asset.getPath() != null && asset.getPath().startsWith("/")) {
          asset.setPath(asset.getPath().substring(1));
        }
      }
    }
    return component;
  }
}
