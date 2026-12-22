/*
 * Sonatype Nexus (TM) Open Source Version
 * Copyright (c) 2008-present Sonatype, Inc.
 * All rights reserved. Includes the third-party code listed at http://links.sonatype.com/products/nexus/oss/attributions.
 *
 * This program and the accompanying materials are made available under the terms of the Eclipse Public License Version 1.0,
 * which accompanies this distribution and is available at http://www.eclipse.org/legal/epl-v10.html.
 *
 * Sonatype Nexus (TM) Professional Version is available from Sonatype, Inc. "Sonatype" and "Sonatype Nexus" are trademarks
 * of Sonatype, Inc. Apache Maven is a trademark of the Apache Software Foundation. M2eclipse is a trademark of the
 * Eclipse Foundation. All other trademarks are the property of their respective owners.
 */
package org.sonatype.nexus.repository.maven.internal.content;

import java.util.HashMap;
import java.util.Map;

import org.sonatype.goodies.testsupport.TestSupport;
import org.sonatype.nexus.common.collect.NestedAttributesMap;
import org.sonatype.nexus.repository.content.Component;

import org.junit.Test;

import static org.apache.commons.lang3.StringUtils.repeat;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.sonatype.nexus.repository.maven.internal.Attributes.P_POM_NAME;
import static org.sonatype.nexus.repository.maven.internal.PomAttributeBounds.MAX_POM_NAME_LENGTH;

/**
 * CVE-2026-77121: group plugin metadata must not copy a pre-existing oversized stored POM name.
 */
public class MetadataRebuildWorkerPomNameTest
    extends TestSupport
{
  private static Component component(final Object name) {
    Map<String, Object> raw = new HashMap<>();
    if (name != null) {
      raw.put(P_POM_NAME, name);
    }
    Component component = mock(Component.class);
    when(component.attributes("maven2")).thenReturn(new NestedAttributesMap("maven2", raw));
    return component;
  }

  @Test
  public void boundsOversizedStoredName() {
    String name = MetadataRebuildWorker.pluginName(component(repeat('n', MAX_POM_NAME_LENGTH * 10)));
    assertThat(name.length(), is(MAX_POM_NAME_LENGTH));
  }

  @Test
  public void keepsShortAndMissingNames() {
    assertThat(MetadataRebuildWorker.pluginName(component("plugin")), is("plugin"));
    assertThat(MetadataRebuildWorker.pluginName(component(null)), nullValue());
  }
}
