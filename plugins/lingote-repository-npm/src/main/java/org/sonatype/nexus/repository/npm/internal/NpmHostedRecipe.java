/*
 * Lingote npm hosted repository implementation.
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
import org.sonatype.nexus.repository.RecipeSupport;
import org.sonatype.nexus.repository.Repository;
import org.sonatype.nexus.repository.Type;
import org.sonatype.nexus.repository.content.browse.BrowseFacet;
import org.sonatype.nexus.repository.content.maintenance.DefaultMaintenanceFacet;
import org.sonatype.nexus.repository.content.search.SearchFacet;
import org.sonatype.nexus.repository.http.HttpHandlers;
import org.sonatype.nexus.repository.security.SecurityHandler;
import org.sonatype.nexus.repository.types.HostedType;
import org.sonatype.nexus.repository.view.ConfigurableViewFacet;
import org.sonatype.nexus.repository.view.Route;
import org.sonatype.nexus.repository.view.Router;
import org.sonatype.nexus.repository.view.ViewFacet;
import org.sonatype.nexus.repository.view.handlers.ExceptionHandler;
import org.sonatype.nexus.repository.view.handlers.TimingHandler;
import org.sonatype.nexus.repository.view.matchers.token.TokenMatcher;

@AvailabilityVersion(from = "1.0")
@Named(NpmHostedRecipe.NAME)
@Singleton
public class NpmHostedRecipe extends RecipeSupport {
  public static final String NAME = "npm-hosted";
  private static final TokenMatcher PATH = new TokenMatcher("{path:/.+}");

  @Inject Provider<NpmSecurityFacet> securityFacet;
  @Inject Provider<ConfigurableViewFacet> viewFacet;
  @Inject Provider<NpmContentFacet> contentFacet;
  @Inject Provider<DefaultMaintenanceFacet> maintenanceFacet;
  @Inject Provider<SearchFacet> searchFacet;
  @Inject Provider<BrowseFacet> browseFacet;
  @Inject TimingHandler timingHandler;
  @Inject SecurityHandler securityHandler;
  @Inject ExceptionHandler exceptionHandler;
  @Inject NpmHostedHandler hostedHandler;

  @Inject
  public NpmHostedRecipe(@Named(HostedType.NAME) final Type type,
                         @Named(NpmFormat.NAME) final Format format) {
    super(type, format);
  }

  @Override
  public void apply(@Nonnull final Repository repository) throws Exception {
    repository.attach(securityFacet.get());
    repository.attach(configure(viewFacet.get()));
    repository.attach(contentFacet.get());
    repository.attach(maintenanceFacet.get());
    repository.attach(searchFacet.get());
    repository.attach(browseFacet.get());
  }

  private ViewFacet configure(final ConfigurableViewFacet facet) {
    Router.Builder builder = new Router.Builder();
    builder.route(new Route.Builder()
        .matcher(PATH)
        .handler(timingHandler)
        .handler(securityHandler)
        .handler(exceptionHandler)
        .handler(hostedHandler)
        .create());
    builder.defaultHandlers(HttpHandlers.notFound());
    facet.configure(builder.create());
    return facet;
  }
}
