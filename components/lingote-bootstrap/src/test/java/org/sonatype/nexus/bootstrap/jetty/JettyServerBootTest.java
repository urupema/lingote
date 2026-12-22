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
package org.sonatype.nexus.bootstrap.jetty;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.net.HttpURLConnection;
import java.net.ServerSocket;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import javax.servlet.Filter;
import javax.servlet.FilterChain;
import javax.servlet.FilterConfig;
import javax.servlet.ServletRequest;
import javax.servlet.ServletResponse;

import org.junit.Test;
import org.eclipse.jetty.util.Index.Mutable;
import org.eclipse.jetty.util.resource.ResourceFactory;
import org.eclipse.jetty.util.resource.PathResourceFactory;
import org.eclipse.jetty.util.resource.URLResourceFactory;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.instanceOf;
import static org.hamcrest.Matchers.startsWith;

/**
 * Boots the packaged overlay Jetty XML through {@link JettyServer} and serves a javax.servlet filter.
 */
public class JettyServerBootTest
{
  private static final File OVERLAY_JETTY =
      new File("../../assemblies/lingote-base-overlay/src/main/resources/overlay/etc/jetty");

  public static class ProbeFilter
      implements Filter
  {
    @Override
    public void init(final FilterConfig config) {
    }

    @Override
    public void destroy() {
    }

    @Override
    public void doFilter(final ServletRequest request, final ServletResponse response, final FilterChain chain)
        throws IOException
    {
      response.setContentType("text/plain");
      response.getWriter().print("servlet-" + request.getServletContext().getMajorVersion());
    }
  }

  @Test
  public void bundleResourcesUseTheUrlFactoryWhenOsgiAlreadyRegisteredTheScheme() throws Exception {
    // OSGi can expose Jetty classes through bundle: resources. Jetty's static
    // resource bootstrap then mistakes that class resource protocol for a
    // filesystem scheme and pre-registers PathResourceFactory.
    ResourceFactory.registerResourceFactory("bundle", new PathResourceFactory());
    new JettyServer(getClass().getClassLoader(), new HashMap<>(), new String[0]);
    assertThat(ResourceFactory.isSupported("bundle"), is(true));

    Class<?> internals = Class.forName("org.eclipse.jetty.util.resource.ResourceFactoryInternals");
    Field factoriesField = internals.getDeclaredField("RESOURCE_FACTORIES");
    factoriesField.setAccessible(true);
    Mutable<?> factories = (Mutable<?>) factoriesField.get(null);
    assertThat(factories.get("bundle"), instanceOf(URLResourceFactory.class));
  }

  @Test
  public void packagedJettyConfigServesJavaxServlet4OnJetty121() throws Exception {
    int port = freePort();
    Map<String, String> props = new HashMap<>();
    props.put("jetty.etc", new File(getClass().getResource("nexus-web.xml").toURI()).getParent());
    props.put("nexus-context-path", "/");
    props.put("application-host", "127.0.0.1");
    props.put("application-port", String.valueOf(port));
    props.put("lingote.docker.port", String.valueOf(freePort()));

    JettyServer server = new JettyServer(getClass().getClassLoader(), props, new String[]{
        new File(OVERLAY_JETTY, "jetty.xml").getCanonicalPath(),
        new File(OVERLAY_JETTY, "jetty-http.xml").getCanonicalPath()
    });
    server.start(true, null);
    try {
      HttpURLConnection connection = (HttpURLConnection) new URL("http://127.0.0.1:" + port + "/probe").openConnection();
      assertThat(connection.getResponseCode(), is(200));
      assertThat(connection.getHeaderField("Server"), startsWith("Jetty(12.1."));
      try (InputStream in = connection.getInputStream()) {
        assertThat(new String(in.readAllBytes(), StandardCharsets.UTF_8), is("servlet-4"));
      }
    }
    finally {
      server.stop();
    }
  }

  private static int freePort() throws IOException {
    try (ServerSocket socket = new ServerSocket(0)) {
      return socket.getLocalPort();
    }
  }
}
