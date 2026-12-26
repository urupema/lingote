/*
 * Lingote npm proxy repository implementation.
 * Distributed under EPL-1.0.
 */
package org.sonatype.nexus.repository.npm.internal;

import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;

import javax.inject.Named;

import org.sonatype.nexus.common.template.EscapeHelper;
import org.sonatype.nexus.repository.content.facet.ContentProxyFacetSupport;
import org.sonatype.nexus.repository.view.Content;
import org.sonatype.nexus.repository.view.Context;
import org.sonatype.nexus.repository.view.matchers.token.TokenMatcher;

import com.google.common.collect.ImmutableSet;

@Named
public class NpmProxyFacet extends ContentProxyFacetSupport {
  private static final ImmutableSet<String> CHARS_TO_ENCODE = ImmutableSet.of("^", "#", "?", "\u202F", "[", "]");

  @Override
  protected Content getCachedContent(final Context context) throws IOException {
    return content().get(assetPath(context)).orElse(null);
  }

  @Override
  protected Content store(final Context context, final Content payload) throws IOException {
    return content().put(assetPath(context), payload);
  }

  @Override
  protected String getUrl(final Context context) {
    String path = assetPath(context);
    return new EscapeHelper().uriSegments(path.startsWith("/") ? path.substring(1) : path);
  }

  @Override
  protected String encodeUrl(final String url) throws UnsupportedEncodingException {
    String encodedUrl = url;
    for (String character : CHARS_TO_ENCODE) {
      encodedUrl = encodedUrl.replace(character, URLEncoder.encode(character, "UTF-8"));
    }
    return encodedUrl;
  }

  private NpmContentFacet content() {
    return getRepository().facet(NpmContentFacet.class);
  }

  private String assetPath(final Context context) {
    TokenMatcher.State state = context.getAttributes().require(TokenMatcher.State.class);
    return state.getTokens().get("path");
  }
}
