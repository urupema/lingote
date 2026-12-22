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
package org.sonatype.nexus.content.maven.internal.tasks;

import java.util.Map;

import javax.inject.Named;

import org.sonatype.nexus.common.collect.NestedAttributesMap;
import org.sonatype.nexus.repository.Repository;
import org.sonatype.nexus.repository.RepositoryTaskSupport;
import org.sonatype.nexus.repository.content.facet.ContentFacet;
import org.sonatype.nexus.repository.content.fluent.FluentComponent;
import org.sonatype.nexus.repository.content.fluent.FluentComponents;
import org.sonatype.nexus.repository.maven.internal.Maven2Format;
import org.sonatype.nexus.repository.maven.internal.PomAttributeBounds;
import org.sonatype.nexus.repository.types.GroupType;
import org.sonatype.nexus.scheduling.Cancelable;

import com.google.common.annotations.VisibleForTesting;

import static org.sonatype.nexus.common.entity.Continuations.iterableOf;
import static org.sonatype.nexus.repository.content.AttributeOperation.OVERLAY;
import static org.sonatype.nexus.scheduling.CancelableHelper.checkCancellation;

/**
 * One-time repair for CVE-2026-77121: bounds POM name/description/packaging stored before the write-side fix.
 * The shared browse/search component listing loads component attributes outside the Maven module, so stored
 * values must be repaired at rest. Idempotent; only oversized values are rewritten.
 */
@Named
public class RepairMaven2PomAttributesTask
    extends RepositoryTaskSupport
    implements Cancelable
{
  @Override
  protected void execute(final Repository repository) {
    int repaired = repair(repository);
    log.info("Repaired {} Maven component(s) with oversized POM attributes in {}", repaired, repository.getName());
  }

  @VisibleForTesting
  int repair(final Repository repository) {
    FluentComponents components = repository.facet(ContentFacet.class).components();
    int repaired = 0;
    for (FluentComponent component : iterableOf(components::browse)) {
      checkCancellation();
      NestedAttributesMap stored = component.attributes(Maven2Format.NAME);
      Map<String, String> repairs = PomAttributeBounds.oversizedRepairs(stored);
      if (!repairs.isEmpty()) {
        component.attributes(OVERLAY, Maven2Format.NAME, repairs);
        repaired++;
      }
    }
    return repaired;
  }

  @Override
  protected boolean appliesTo(final Repository repository) {
    return Maven2Format.NAME.equals(repository.getFormat().getValue())
        && !GroupType.NAME.equals(repository.getType().getValue());
  }

  @Override
  public String getMessage() {
    return "Repair oversized Maven POM attributes of " + getRepositoryField();
  }
}
