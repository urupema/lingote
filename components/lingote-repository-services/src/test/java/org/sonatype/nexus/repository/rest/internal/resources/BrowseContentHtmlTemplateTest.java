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
package org.sonatype.nexus.repository.rest.internal.resources;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.sonatype.goodies.testsupport.TestSupport;

import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;

/**
 * Regression coverage for HTML injection in the repository browse index template: every reference to a value an
 * attacker can influence (request path, item name, item description) must be rendered through {@code $esc.html(..)}.
 */
public class BrowseContentHtmlTemplateTest
    extends TestSupport
{
  private static final Pattern ESCAPED = Pattern.compile("\\$esc\\.html\\(\\s*\\$\\{?[A-Za-z.]+\\}?\\s*\\)");

  private String unescapedBody;

  @Before
  public void setUp() throws Exception {
    try (InputStream in = RepositoryBrowseResource.class.getResourceAsStream("browseContentHtml.vm")) {
      assertNotNull(in);
      String template = new String(in.readAllBytes(), StandardCharsets.UTF_8);
      // drop Velocity comments, then the safely escaped references; whatever is left is rendered raw
      String code = template.replaceAll("(?s)#\\*.*?\\*#", "").replaceAll("(?m)##.*$", "");
      unescapedBody = ESCAPED.matcher(code).replaceAll("");
    }
  }

  @Test
  public void requestPathIsAlwaysHtmlEscaped() {
    assertNoRawReference("requestPath");
  }

  @Test
  public void listItemNameIsAlwaysHtmlEscaped() {
    assertNoRawReference("listItem.name");
  }

  @Test
  public void listItemDescriptionIsAlwaysHtmlEscaped() {
    assertNoRawReference("listItem.description");
  }

  private void assertNoRawReference(final String reference) {
    Matcher raw = Pattern.compile("\\$!?\\{?" + Pattern.quote(reference) + "\\b").matcher(unescapedBody);
    assertFalse("Unescaped reference to $" + reference + " in browseContentHtml.vm", raw.find());
  }
}
