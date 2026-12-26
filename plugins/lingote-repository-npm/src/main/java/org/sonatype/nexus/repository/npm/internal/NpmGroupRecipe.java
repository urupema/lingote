/*
 * Lingote npm group repository implementation.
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
import org.sonatype.nexus.repository.group.GroupFacet;
import org.sonatype.nexus.repository.group.GroupHandler;
import org.sonatype.nexus.repository.http.HttpHandlers;
import org.sonatype.nexus.repository.types.GroupType;
import org.sonatype.nexus.repository.view.ConfigurableViewFacet;
import org.sonatype.nexus.repository.view.Route;
import org.sonatype.nexus.repository.view.Router;
import org.sonatype.nexus.repository.view.ViewFacet;
import org.sonatype.nexus.repository.view.handlers.ExceptionHandler;
import org.sonatype.nexus.repository.view.handlers.TimingHandler;
import org.sonatype.nexus.repository.view.matchers.token.TokenMatcher;
import org.sonatype.nexus.repository.security.SecurityHandler;
import org.sonatype.nexus.repository.content.browse.BrowseFacet;

import static com.google.common.base.Preconditions.checkNotNull;

@AvailabilityVersion(from = "1.0")
@Named(NpmGroupRecipe.NAME)
@Singleton
public class NpmGroupRecipe extends org.sonatype.nexus.repository.RecipeSupport {
  public static final String NAME = "npm-group";
  private static final TokenMatcher PATH = new TokenMatcher("{path:/.+}");
  private final Provider<NpmSecurityFacet> securityFacet;
  private final Provider<ConfigurableViewFacet> viewFacet;
  private final Provider<GroupFacet> groupFacet;
  private final Provider<NpmContentFacet> contentFacet;
  private final Provider<BrowseFacet> browseFacet;
  private final GroupHandler groupHandler;
  private final TimingHandler timingHandler;
  private final SecurityHandler securityHandler;
  private final ExceptionHandler exceptionHandler;

  @Inject
  public NpmGroupRecipe(@Named(GroupType.NAME) final Type type, @Named(NpmFormat.NAME) final Format format,
      final Provider<NpmSecurityFacet> securityFacet, final Provider<ConfigurableViewFacet> viewFacet,
      @Named("default") final Provider<GroupFacet> groupFacet, final Provider<NpmContentFacet> contentFacet,
      final Provider<BrowseFacet> browseFacet, @Named("default") final GroupHandler groupHandler,
      final TimingHandler timingHandler, final SecurityHandler securityHandler,
      final ExceptionHandler exceptionHandler) {
    super(type, format);
    this.securityFacet = checkNotNull(securityFacet);
    this.viewFacet = checkNotNull(viewFacet);
    this.groupFacet = checkNotNull(groupFacet);
    this.contentFacet = checkNotNull(contentFacet);
    this.browseFacet = checkNotNull(browseFacet);
    this.groupHandler = checkNotNull(groupHandler);
    this.timingHandler = checkNotNull(timingHandler);
    this.securityHandler = checkNotNull(securityHandler);
    this.exceptionHandler = checkNotNull(exceptionHandler);
  }

  @Override
  public void apply(@Nonnull final Repository repository) throws Exception {
    repository.attach(securityFacet.get());
    repository.attach(configure(viewFacet.get()));
    repository.attach(groupFacet.get());
    repository.attach(contentFacet.get());
    repository.attach(browseFacet.get());
  }

  private ViewFacet configure(final ConfigurableViewFacet facet) {
    Router.Builder builder = new Router.Builder();
    builder.route(new Route.Builder().matcher(PATH).handler(timingHandler).handler(securityHandler)
        .handler(exceptionHandler).handler(groupHandler).create());
    builder.defaultHandlers(HttpHandlers.badRequest());
    facet.configure(builder.create());
    return facet;
  }
}
