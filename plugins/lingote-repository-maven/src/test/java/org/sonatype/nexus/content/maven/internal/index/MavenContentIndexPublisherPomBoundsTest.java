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
package org.sonatype.nexus.content.maven.internal.index;

import java.util.HashMap;
import java.util.Map;

import org.sonatype.goodies.testsupport.TestSupport;
import org.sonatype.nexus.common.collect.NestedAttributesMap;
import org.sonatype.nexus.repository.maven.MavenPath;

import org.apache.maven.index.reader.Record;
import org.junit.Test;

import static org.apache.commons.lang3.StringUtils.repeat;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.mockito.Mockito.mock;
import static org.sonatype.nexus.repository.maven.internal.Attributes.P_PACKAGING;
import static org.sonatype.nexus.repository.maven.internal.Attributes.P_POM_DESCRIPTION;
import static org.sonatype.nexus.repository.maven.internal.Attributes.P_POM_NAME;
import static org.sonatype.nexus.repository.maven.internal.PomAttributeBounds.MAX_POM_DESCRIPTION_LENGTH;
import static org.sonatype.nexus.repository.maven.internal.PomAttributeBounds.MAX_POM_NAME_LENGTH;
import static org.sonatype.nexus.repository.maven.internal.PomAttributeBounds.MAX_POM_PACKAGING_LENGTH;

/**
 * CVE-2026-77121: values stored before the write-side fix must not reach the published index unbounded.
 */
public class MavenContentIndexPublisherPomBoundsTest
    extends TestSupport
{
  @Test
  public void boundsPreExistingOversizedStoredPomAttributes() {
    Map<String, Object> raw = new HashMap<>();
    raw.put(P_PACKAGING, repeat('p', MAX_POM_PACKAGING_LENGTH * 10));
    raw.put(P_POM_NAME, repeat('n', MAX_POM_NAME_LENGTH * 10));
    raw.put(P_POM_DESCRIPTION, repeat('d', MAX_POM_DESCRIPTION_LENGTH * 10));
    Record record = new Record(Record.Type.ARTIFACT_ADD, new HashMap<>());

    MavenContentIndexPublisher.copyComponentAttributes(mock(MavenPath.class),
        new NestedAttributesMap("maven2", raw), record);

    assertThat(record.get(Record.PACKAGING).length(), is(MAX_POM_PACKAGING_LENGTH));
    // existing upstream behaviour: description overwrites NAME; it must still be bounded
    assertThat(record.get(Record.NAME).length() <= MAX_POM_DESCRIPTION_LENGTH, is(true));
  }

  @Test
  public void keepsValuesWithinBounds() {
    Map<String, Object> raw = new HashMap<>();
    raw.put(P_PACKAGING, "jar");
    raw.put(P_POM_DESCRIPTION, "desc");
    Record record = new Record(Record.Type.ARTIFACT_ADD, new HashMap<>());

    MavenContentIndexPublisher.copyComponentAttributes(mock(MavenPath.class),
        new NestedAttributesMap("maven2", raw), record);

    assertThat(record.get(Record.PACKAGING), is("jar"));
    assertThat(record.get(Record.NAME), is("desc"));
  }
}
