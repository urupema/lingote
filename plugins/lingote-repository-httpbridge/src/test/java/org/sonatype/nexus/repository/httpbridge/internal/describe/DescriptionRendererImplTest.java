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
package org.sonatype.nexus.repository.httpbridge.internal.describe;

import java.io.InputStreamReader;
import java.io.Reader;
import java.io.StringWriter;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Collections;

import org.sonatype.goodies.testsupport.TestSupport;
import org.sonatype.nexus.common.template.EscapeHelper;
import org.sonatype.nexus.common.template.TemplateHelper;
import org.sonatype.nexus.common.template.TemplateParameters;
import org.sonatype.nexus.repository.view.Request;

import org.apache.velocity.VelocityContext;
import org.apache.velocity.app.VelocityEngine;
import org.junit.Test;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;

/**
 * Regression tests ensuring untrusted request data is HTML-escaped in rendered describe pages.
 */
public class DescriptionRendererImplTest
    extends TestSupport
{
  private static final String PARAM_NAME = "<script>alert('param')</script>";

  private static final String HEADER_NAME = "x-<img src=x onerror=alert(1)>";

  @Test
  public void requestParameterAndHeaderNamesAreHtmlEscaped() {
    Request request = new Request.Builder()
        .action("GET")
        .path("/foo")
        .parameter(PARAM_NAME, "value")
        .header(HEADER_NAME, "value")
        .build();

    Description description = new Description(Collections.emptyMap());
    new DescriptionHelper().describeRequest(description, request);

    String html = new DescriptionRendererImpl(new VelocityTemplateHelper()).renderHtml(description);

    assertThat(html, not(containsString(PARAM_NAME)));
    assertThat(html, not(containsString("<img src=x")));
    assertThat(html, containsString("&lt;script&gt;alert("));
    assertThat(html, containsString("x-&lt;img src=x onerror=alert(1)&gt;"));
  }

  /**
   * Minimal {@link TemplateHelper} that renders with a real Velocity engine.
   */
  private static class VelocityTemplateHelper
      implements TemplateHelper
  {
    private final VelocityEngine engine = new VelocityEngine();

    @Override
    public TemplateParameters parameters() {
      TemplateParameters params = new TemplateParameters();
      params.set("relativePath", "");
      params.set("urlSuffix", "test");
      params.set("esc", new EscapeHelper());
      return params;
    }

    @Override
    public String render(final URL template, final TemplateParameters parameters) {
      try (Reader input = new InputStreamReader(template.openStream(), StandardCharsets.UTF_8)) {
        StringWriter out = new StringWriter();
        engine.evaluate(new VelocityContext(parameters.get()), out, template.getFile(), input);
        return out.toString();
      }
      catch (Exception e) {
        throw new RuntimeException(e);
      }
    }
  }
}
