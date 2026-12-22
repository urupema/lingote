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
package org.sonatype.nexus.internal.webhooks;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.concurrent.atomic.AtomicInteger;
import java.net.URI;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.TimeZone;


import org.sonatype.goodies.testsupport.TestSupport;
import org.sonatype.nexus.audit.InitiatorProvider;
import org.sonatype.nexus.common.node.NodeAccess;
import org.sonatype.nexus.repository.Format;
import org.sonatype.nexus.repository.Type;
import org.sonatype.nexus.repository.webhooks.GlobalRepositoryWebhook;
import org.sonatype.nexus.repository.webhooks.GlobalRepositoryWebhook.RepositoryWebhookPayload;
import org.sonatype.nexus.webhooks.Webhook;
import org.sonatype.nexus.webhooks.WebhookRequest;

import org.apache.http.StatusLine;
import org.apache.http.client.HttpResponseException;
import org.apache.http.impl.client.HttpClientBuilder;
import org.apache.http.impl.conn.BasicHttpClientConnectionManager;
import org.sonatype.nexus.httpclient.HttpClientPlan;
import org.sonatype.nexus.internal.webhooks.WebhookDestinationPolicy.BlockedDestinationException;
import com.sun.net.httpserver.HttpServer;
import org.junit.After;
import org.apache.http.client.methods.CloseableHttpResponse;
import org.apache.http.client.methods.HttpPost;
import org.apache.http.impl.client.CloseableHttpClient;
import org.apache.http.util.EntityUtils;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;

import static java.util.Collections.emptyList;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.is;
import static org.junit.Assert.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.sonatype.nexus.internal.webhooks.WebhookServiceImpl.WEBHOOK_SIGNATURE_HEADER;
import static org.sonatype.nexus.repository.webhooks.GlobalRepositoryWebhook.EventAction.CREATED;

/**
 * Tests {@link WebhookServiceImpl}
 */
public class WebhookServiceImplTest
    extends TestSupport
{
  private static final String SIGNATURE = "918cb6e16fcf197f2c3df5af2cf41b20974ec8a2";

  private static final WebhookDestinationPolicy.Resolver PUBLIC_DNS =
      host -> new InetAddress[]{InetAddress.getByName("93.184.216.34")};

  private HttpServer server;

  @Mock
  private CloseableHttpClient httpClient;

  @Mock
  private NodeAccess nodeAccess;

  @Mock
  private InitiatorProvider initiatorProvider;

  private ArgumentCaptor<HttpPost> postCaptor;

  private WebhookServiceImpl underTest;

  private static class TestFormat
      extends Format
  {
    public TestFormat() {
      super("format");
    }
  }

  private static class TestType
      extends Type
  {
    public TestType() {
      super("value");
    }

    @Override
    public Class<?> getValidationGroup() {
      return null;
    }
  }

  @Before
  public void setup() throws IOException {
    List<Webhook> webhooks = emptyList();

    underTest = new WebhookServiceImpl(customizer -> httpClient, new BasicHttpClientConnectionManager(), webhooks, 1,
        new WebhookDestinationPolicy(false), PUBLIC_DNS);

    postCaptor = ArgumentCaptor.forClass(HttpPost.class);
    CloseableHttpResponse response = mock(CloseableHttpResponse.class);
    StatusLine statusLine = mock(StatusLine.class);
    when(statusLine.getStatusCode()).thenReturn(200);
    when(response.getStatusLine()).thenReturn(statusLine);
    when(httpClient.execute(postCaptor.capture())).thenReturn(response);
  }

  @Test
  public void properlyMarshalsAndSignsPayload() throws Exception {
    String expectedDate = "2016-08-18T18:18:30.326+0000";
    SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS+0000");
    dateFormat.setTimeZone(TimeZone.getTimeZone("UTC"));
    Date timestamp = dateFormat.parse(expectedDate);

    RepositoryWebhookPayload.RepositoryPayload repository = new RepositoryWebhookPayload.RepositoryPayload("name",
        new TestType(), new TestFormat());

    RepositoryWebhookPayload payload =
        new RepositoryWebhookPayload(CREATED, repository, "nodeId", timestamp, "initiator");

    WebhookRequest request = new WebhookRequest();
    request.setUrl(new URI("https://hooks.example.test/uri"));
    request.setSecret("secret");
    request.setWebhook(new GlobalRepositoryWebhook(nodeAccess, initiatorProvider));
    request.setPayload(payload);

    underTest.send(request);

    HttpPost post = postCaptor.getValue();

    String expectedPayload = "{\"timestamp\":\"2016-08-18T18:18:30.326+00:00\",\"nodeId\":\"nodeId\"," +
        "\"initiator\":\"initiator\",\"action\":\"CREATED\",\"repository\":{\"format\":\"format\",\"name\":\"name\"," +
        "\"type\":\"value\"}}";
    assertThat(EntityUtils.toString(post.getEntity()), equalTo(expectedPayload));
    assertThat(post.getFirstHeader(WEBHOOK_SIGNATURE_HEADER).getValue(), equalTo(SIGNATURE));
  }

  @After
  public void stopServer() {
    if (server != null) {
      server.stop(0);
    }
  }

  private WebhookRequest request(final String url) throws Exception {
    WebhookRequest request = new WebhookRequest();
    request.setUrl(new URI(url));
    request.setWebhook(new GlobalRepositoryWebhook(nodeAccess, initiatorProvider));
    request.setPayload(new RepositoryWebhookPayload(CREATED,
        new RepositoryWebhookPayload.RepositoryPayload("r", new TestType(), new TestFormat()), "n", new Date(), "i"));
    return request;
  }

  @Test
  public void refusesInternalLiteralDestinationsBeforeSending() throws Exception {
    underTest = new WebhookServiceImpl(customizer -> httpClient, new BasicHttpClientConnectionManager(), emptyList(),
        1, new WebhookDestinationPolicy(false), InetAddress::getAllByName);
    for (String url : new String[]{"http://169.254.169.254/latest/meta-data/", "http://127.0.0.1:8081/service/rest",
        "http://[::1]/", "http://[::ffff:169.254.169.254]/", "http://10.0.0.5/", "http://[fd00:ec2::254]/"}) {
      WebhookRequest request = request(url);
      assertThrows(url, BlockedDestinationException.class, () -> underTest.send(request));
    }
    assertThat(postCaptor.getAllValues(), empty());
  }

  @Test
  public void refusesHostNameResolvingToInternalAddress() throws Exception {
    underTest = new WebhookServiceImpl(customizer -> httpClient, new BasicHttpClientConnectionManager(), emptyList(),
        1, new WebhookDestinationPolicy(false), host -> new InetAddress[]{InetAddress.getByName("169.254.169.254")});
    WebhookRequest request = request("https://metadata.attacker.test/");
    assertThrows(BlockedDestinationException.class, () -> underTest.send(request));
    assertThat(postCaptor.getAllValues(), empty());
  }

  private int startServer(final AtomicInteger hits, final AtomicInteger redirectHits) throws IOException {
    server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    server.createContext("/hook", exchange -> {
      hits.incrementAndGet();
      exchange.getResponseHeaders().add("Location", "/internal");
      exchange.sendResponseHeaders(303, -1);
      exchange.close();
    });
    server.createContext("/internal", exchange -> {
      redirectHits.incrementAndGet();
      exchange.sendResponseHeaders(200, 2);
      try (OutputStream out = exchange.getResponseBody()) {
        out.write("ok".getBytes());
      }
    });
    server.start();
    return server.getAddress().getPort();
  }

  /** Real client built through the same customizer used in production. */
  private WebhookServiceImpl realClientService(
      final WebhookDestinationPolicy policy,
      final WebhookDestinationPolicy.Resolver resolver)
  {
    return new WebhookServiceImpl(customizer -> {
      HttpClientPlan plan = new HttpClientPlan();
      customizer.customize(plan);
      HttpClientBuilder builder = plan.getClient();
      return builder.build();
    }, new BasicHttpClientConnectionManager(), emptyList(), 1, policy, resolver);
  }

  @Test
  public void doesNotFollowRedirects() throws Exception {
    AtomicInteger hits = new AtomicInteger();
    AtomicInteger redirectHits = new AtomicInteger();
    int port = startServer(hits, redirectHits);
    // permit loopback only to observe redirect handling against a local server
    WebhookDestinationPolicy permitAll = new WebhookDestinationPolicy(true)
    {
      @Override
      boolean isPermitted(final InetAddress address) {
        return true;
      }
    };
    WebhookServiceImpl service = realClientService(permitAll, InetAddress::getAllByName);

    HttpResponseException e =
        assertThrows(HttpResponseException.class, () -> service.send(request("http://127.0.0.1:" + port + "/hook")));
    assertThat(e.getStatusCode(), is(303));
    assertThat(hits.get(), is(1));
    assertThat(redirectHits.get(), is(0));
  }

  @Test
  public void refusesConnectionWhenDnsAnswerChangesAfterValidation() throws Exception {
    AtomicInteger hits = new AtomicInteger();
    AtomicInteger redirectHits = new AtomicInteger();
    int port = startServer(hits, redirectHits);
    // pre-flight sees a public address; the real connect resolves "localhost" to loopback (rebinding)
    WebhookServiceImpl service = realClientService(new WebhookDestinationPolicy(false), PUBLIC_DNS);

    assertThrows(BlockedDestinationException.class,
        () -> service.send(request("http://localhost:" + port + "/hook")));
    assertThat(hits.get(), is(0));
  }
}
