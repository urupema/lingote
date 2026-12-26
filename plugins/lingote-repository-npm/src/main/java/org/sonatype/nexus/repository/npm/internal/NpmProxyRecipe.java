/*
 * Lingote npm proxy repository implementation.
 * Distributed under EPL-1.0.
 */
package org.sonatype.nexus.repository.npm.internal;

import javax.annotation.Nonnull;
import javax.inject.Inject;
import javax.inject.Named;
import javax.inject.Provider;
import javax.inject.Singleton;

import org.sonatype.nexus.common.upgrade.AvailabilityVersion;
import org.sonatype.nexus.repository.Format;
import org.sonatype.nexus.repository.Repository;
import org.sonatype.nexus.repository.Type;
import org.sonatype.nexus.repository.cache.NegativeCacheFacet;
import org.sonatype.nexus.repository.cache.NegativeCacheHandler;
import org.sonatype.nexus.repository.http.HttpHandlers;
import org.sonatype.nexus.repository.httpclient.HttpClientFacet;
import org.sonatype.nexus.repository.proxy.ProxyHandler;
import org.sonatype.nexus.repository.purge.PurgeUnusedFacet;
import org.sonatype.nexus.repository.types.ProxyType;
import org.sonatype.nexus.repository.view.ConfigurableViewFacet;
import org.sonatype.nexus.repository.view.Route;
import org.sonatype.nexus.repository.view.Router;
import org.sonatype.nexus.repository.view.ViewFacet;
import org.sonatype.nexus.repository.view.handlers.ExceptionHandler;
import org.sonatype.nexus.repository.view.handlers.TimingHandler;
import org.sonatype.nexus.repository.view.matchers.token.TokenMatcher;
import org.sonatype.nexus.repository.security.SecurityHandler;
import org.sonatype.nexus.repository.routing.RoutingRuleHandler;
import org.sonatype.nexus.repository.content.browse.BrowseFacet;
import org.sonatype.nexus.repository.content.maintenance.DefaultMaintenanceFacet;
import org.sonatype.nexus.repository.content.search.SearchFacet;

import static com.google.common.base.Preconditions.checkNotNull;

@AvailabilityVersion(from = "1.0")
@Named(NpmProxyRecipe.NAME)
@Singleton
public class NpmProxyRecipe extends org.sonatype.nexus.repository.RecipeSupport {
  public static final String NAME = "npm-proxy";
  private static final TokenMatcher PATH = new TokenMatcher("{path:/.+}");

  private final Provider<NpmSecurityFacet> securityFacet;
  private final Provider<ConfigurableViewFacet> viewFacet;
  private final Provider<HttpClientFacet> httpClientFacet;
  private final Provider<NegativeCacheFacet> negativeCacheFacet;
  private final Provider<NpmProxyFacet> proxyFacet;
  private final Provider<NpmContentFacet> contentFacet;
  private final Provider<DefaultMaintenanceFacet> maintenanceFacet;
  private final Provider<SearchFacet> searchFacet;
  private final Provider<BrowseFacet> browseFacet;
  private final Provider<PurgeUnusedFacet> purgeUnusedFacet;
  private final NegativeCacheHandler negativeCacheHandler;
  private final ProxyHandler proxyHandler;
  private final RoutingRuleHandler routingRuleHandler;
  private final TimingHandler timingHandler;
  private final SecurityHandler securityHandler;
  private final ExceptionHandler exceptionHandler;

  @Inject
  public NpmProxyRecipe(@Named(ProxyType.NAME) final Type type, @Named(NpmFormat.NAME) final Format format,
      final Provider<NpmSecurityFacet> securityFacet, final Provider<ConfigurableViewFacet> viewFacet,
      final Provider<HttpClientFacet> httpClientFacet, final Provider<NegativeCacheFacet> negativeCacheFacet,
      final Provider<NpmProxyFacet> proxyFacet, final Provider<NpmContentFacet> contentFacet,
      final Provider<DefaultMaintenanceFacet> maintenanceFacet, final Provider<SearchFacet> searchFacet,
      final Provider<BrowseFacet> browseFacet, final Provider<PurgeUnusedFacet> purgeUnusedFacet,
      final NegativeCacheHandler negativeCacheHandler, final ProxyHandler proxyHandler,
      final RoutingRuleHandler routingRuleHandler, final TimingHandler timingHandler,
      final SecurityHandler securityHandler, final ExceptionHandler exceptionHandler) {
    super(type, format);
    this.securityFacet = checkNotNull(securityFacet);
    this.viewFacet = checkNotNull(viewFacet);
    this.httpClientFacet = checkNotNull(httpClientFacet);
    this.negativeCacheFacet = checkNotNull(negativeCacheFacet);
    this.proxyFacet = checkNotNull(proxyFacet);
    this.contentFacet = checkNotNull(contentFacet);
    this.maintenanceFacet = checkNotNull(maintenanceFacet);
    this.searchFacet = checkNotNull(searchFacet);
    this.browseFacet = checkNotNull(browseFacet);
    this.purgeUnusedFacet = checkNotNull(purgeUnusedFacet);
    this.negativeCacheHandler = checkNotNull(negativeCacheHandler);
    this.proxyHandler = checkNotNull(proxyHandler);
    this.routingRuleHandler = checkNotNull(routingRuleHandler);
    this.timingHandler = checkNotNull(timingHandler);
    this.securityHandler = checkNotNull(securityHandler);
    this.exceptionHandler = checkNotNull(exceptionHandler);
  }

  @Override
  public void apply(@Nonnull final Repository repository) throws Exception {
    repository.attach(securityFacet.get());
    repository.attach(configure(viewFacet.get()));
    repository.attach(httpClientFacet.get());
    repository.attach(negativeCacheFacet.get());
    repository.attach(proxyFacet.get());
    repository.attach(contentFacet.get());
    repository.attach(maintenanceFacet.get());
    repository.attach(searchFacet.get());
    repository.attach(browseFacet.get());
    repository.attach(purgeUnusedFacet.get());
  }

  private ViewFacet configure(final ConfigurableViewFacet facet) {
    Router.Builder builder = new Router.Builder();
    builder.route(new Route.Builder().matcher(PATH).handler(timingHandler).handler(securityHandler)
        .handler(routingRuleHandler).handler(exceptionHandler).handler(negativeCacheHandler).handler(proxyHandler).create());
    builder.defaultHandlers(HttpHandlers.notFound());
    facet.configure(builder.create());
    return facet;
  }
}
