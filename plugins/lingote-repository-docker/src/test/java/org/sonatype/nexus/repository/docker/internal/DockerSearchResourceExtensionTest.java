/*
 * Lingote — Docker Registry v2 hosted format.
 * Made available under the terms of the Eclipse Public License Version 1.0,
 * which accompanies this distribution and is available at http://www.eclipse.org/legal/epl-v10.html.
 */
package org.sonatype.nexus.repository.docker.internal;

import java.util.List;

import org.sonatype.nexus.repository.rest.api.AssetXO;
import org.sonatype.nexus.repository.rest.api.ComponentXO;
import org.sonatype.nexus.repository.rest.api.DefaultComponentXO;

import org.junit.Test;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;

public class DockerSearchResourceExtensionTest
{
  @Test
  public void answersDockerAssetPathsRelativeToTheRegistryRoot() {
    ComponentXO component = component("docker", "/v2/p/app/manifests/1.0");

    new DockerSearchResourceExtension().updateComponentXO(component, null);

    assertThat(component.getAssets().get(0).getPath(), is("v2/p/app/manifests/1.0"));
  }

  @Test
  public void leavesOtherFormatsUntouched() {
    ComponentXO component = component("raw", "/a/b.txt");

    new DockerSearchResourceExtension().updateComponentXO(component, null);

    assertThat(component.getAssets().get(0).getPath(), is("/a/b.txt"));
  }

  private static ComponentXO component(final String format, final String path) {
    ComponentXO component = new DefaultComponentXO();
    component.setFormat(format);
    AssetXO asset = new AssetXO();
    asset.setPath(path);
    component.setAssets(List.of(asset));
    return component;
  }
}
