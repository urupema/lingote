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
package org.sonatype.nexus.coreui.service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.sonatype.goodies.testsupport.TestSupport;
import org.sonatype.nexus.common.app.BaseUrlHolder;
import org.sonatype.nexus.common.app.GlobalComponentLookupHelper;
import org.sonatype.nexus.common.entity.EntityId;
import org.sonatype.nexus.common.event.EventManager;
import org.sonatype.nexus.coreui.RepositoryReferenceXO;
import org.sonatype.nexus.coreui.RepositoryXO;
import org.sonatype.nexus.extdirect.model.StoreLoadParameters;
import org.sonatype.nexus.repository.Format;
import org.sonatype.nexus.repository.Recipe;
import org.sonatype.nexus.repository.Repository;
import org.sonatype.nexus.repository.cache.RepositoryCacheInvalidationService;
import org.sonatype.nexus.repository.config.Configuration;
import org.sonatype.nexus.repository.config.ConfigurationStore;
import org.sonatype.nexus.repository.httpclient.HttpClientFacet;
import org.sonatype.nexus.repository.manager.RepositoryManager;
import org.sonatype.nexus.repository.rest.api.RepositoryMetricsDTO;
import org.sonatype.nexus.repository.rest.api.RepositoryMetricsService;
import org.sonatype.nexus.repository.security.RepositoryPermissionChecker;
import org.sonatype.nexus.repository.types.HostedType;
import org.sonatype.nexus.scheduling.TaskScheduler;
import org.sonatype.nexus.security.SecurityHelper;

import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import org.mockito.Mock;

import org.apache.shiro.authz.AuthorizationException;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Test for {@link RepositoryUiServiceImpl}
 */
public class RepositoryUiServiceTest
    extends TestSupport
{
  @Mock
  private RepositoryCacheInvalidationService repositoryCacheInvalidationService;

  @Mock
  private RepositoryManager repositoryManager;

  @Mock
  private RepositoryMetricsService repositoryMetricsService;

  @Mock
  private ConfigurationStore configurationStore;

  @Mock
  private SecurityHelper securityHelper;

  @Mock
  private Map<String, Recipe> recipes;

  @Mock
  private Recipe recipe;

  @Mock
  private TaskScheduler taskScheduler;

  @Mock
  private GlobalComponentLookupHelper typeLookup;

  @Mock
  private List<Format> formats;

  @Mock
  private RepositoryPermissionChecker repositoryPermissionChecker;

  @Mock
  private Format format;

  @Mock
  private EventManager eventManager;

  @Mock
  private Repository repository;

  @Mock
  private RepositoryXO repositoryXO;

  @Mock
  private Configuration configuration;

  private RepositoryUiService underTest;

  @Before
  public void setup() {
    mockRepository();
    mockRecipes();
    BaseUrlHolder.set("http://nexus-url", "");
    when(format.getValue()).thenReturn("format");
    when(repositoryManager.browse()).thenReturn(Collections.singleton(repository));
    when(configurationStore.list()).thenReturn(Collections.singletonList(configuration));
    when(repositoryManager.get(anyString())).thenReturn(repository);
    when(repository.getConfiguration()).thenReturn(configuration);
    when(configuration.copy()).thenReturn(configuration);

    underTest = new RepositoryUiService(repositoryCacheInvalidationService, repositoryManager, repositoryMetricsService,
        configurationStore, securityHelper, recipes, taskScheduler, typeLookup, formats, repositoryPermissionChecker)
    {
      @Override
      RepositoryXO asRepository(final Repository input) {
        return repositoryXO;
      }
    };
  }

  @Test
  public void checkUserPermissionsOnFilter() {
    underTest.filter(createParameters());
    verify(repositoryPermissionChecker).userCanBrowseRepositories(configuration);
  }

  @Test
  public void filterForAutocomplete() {
    List<RepositoryReferenceXO> repositories = getTestRepositories();
    StoreLoadParameters storeLoadParameters = createParameters();
    storeLoadParameters.setQuery("nug");
    List<RepositoryReferenceXO> result =
        RepositoryUiService.filterForAutocomplete(storeLoadParameters, repositories);
    assertThat(result, hasSize(2));
    assertThat(result.get(0).getName(), is("nuget-proxy"));
    assertThat(result.get(1).getName(), is("nuget-hosted"));
  }

  @Test
  public void testRoutingRuleSet() throws Exception {
    when(repositoryXO.getName()).thenReturn("test");
    when(repositoryXO.getFormat()).thenReturn("format");

    Map<String, Map<String, Object>> testAttributes = new HashMap<>();
    when(repositoryXO.getOnline()).thenReturn(true);
    when(repositoryXO.getRoutingRuleId()).thenReturn("test");
    when(repositoryXO.getAttributes()).thenReturn(testAttributes);

    underTest.update(repositoryXO);

    verify(configuration).setOnline(true);
    verify(configuration).setRoutingRuleId(any(EntityId.class));
    verify(configuration).setAttributes(testAttributes);
  }

  @Test
  public void testRoutingRuleCleared() throws Exception {
    when(repositoryXO.getName()).thenReturn("test");
    when(repositoryXO.getFormat()).thenReturn("format");

    Map<String, Map<String, Object>> testAttributes = new HashMap<>();
    when(repositoryXO.getOnline()).thenReturn(true);
    when(repositoryXO.getRoutingRuleId()).thenReturn(null);
    when(repositoryXO.getAttributes()).thenReturn(testAttributes);

    underTest.update(repositoryXO);

    verify(configuration).setOnline(true);
    verify(configuration).setRoutingRuleId(null);
    verify(configuration).setAttributes(testAttributes);
  }

  @Test
  public void testReadContainsRepoSize() {
    String repoName = "testRepo";
    String recipeName = "testRecipe";
    Long repoSize = 123456L;
    RepositoryMetricsDTO repoMetrics = new RepositoryMetricsDTO(repoName, repoSize);

    when(configuration.getRecipeName()).thenReturn(recipeName);
    when(repositoryMetricsService.get(anyString())).thenReturn(Optional.of(repoMetrics));
    when(configuration.getRepositoryName()).thenReturn(repoName);
    when(repositoryPermissionChecker.userHasRepositoryAdminPermissionFor(any(Iterable.class), anyString()))
        .thenReturn(Collections.singletonList(configuration));
    List<RepositoryXO> repos = underTest.read();
    Assert.assertEquals(1, repos.size());
    RepositoryXO repoXo = repos.get(0);
    Assert.assertEquals(repoName, repoXo.getName());
    Assert.assertEquals(Long.valueOf(123456), repoXo.getSize());
    Assert.assertEquals("maven2", repoXo.getFormat());
    Assert.assertEquals("hosted", repoXo.getType());
  }

  private static Map<String, Map<String, Object>> proxyAttributes(
      final String remoteUrl, final String password, final String bearerToken)
  {
    Map<String, Object> authentication = new HashMap<>();
    authentication.put("type", "username");
    authentication.put("username", "upstream-user");
    if (password != null) {
      authentication.put("password", password);
    }
    if (bearerToken != null) {
      authentication.put("bearerToken", bearerToken);
    }
    Map<String, Object> httpclient = new HashMap<>();
    httpclient.put("authentication", authentication);
    Map<String, Object> proxy = new HashMap<>();
    proxy.put("remoteUrl", remoteUrl);
    Map<String, Map<String, Object>> attributes = new HashMap<>();
    attributes.put("httpclient", httpclient);
    attributes.put("proxy", proxy);
    return attributes;
  }

  @SuppressWarnings("unchecked")
  private static Map<String, Object> authOf(final Map<String, Map<String, Object>> attributes) {
    return (Map<String, Object>) attributes.get("httpclient").get("authentication");
  }

  @Test
  public void readMasksStoredUpstreamSecretsForRepositoryScopedAdmin() {
    when(configuration.getRecipeName()).thenReturn("testRecipe");
    when(configuration.getRepositoryName()).thenReturn("proxy-repo");
    when(repositoryMetricsService.get(anyString())).thenReturn(Optional.empty());
    when(configuration.getAttributes())
        .thenReturn(proxyAttributes("https://upstream", "stored-password", "stored-token"));
    when(repositoryPermissionChecker.userHasRepositoryAdminPermissionFor(any(Iterable.class), anyString()))
        .thenReturn(Collections.singletonList(configuration));

    Map<String, Object> auth = authOf(underTest.read().get(0).getAttributes());

    assertThat(auth.get("username"), is("upstream-user"));
    assertThat(org.sonatype.nexus.rapture.PasswordPlaceholder.is((String) auth.get("password")), is(true));
    assertThat(org.sonatype.nexus.rapture.PasswordPlaceholder.is((String) auth.get("bearerToken")), is(true));
  }

  @Test
  public void updateRejectsReuseOfStoredSecretsWhenRemoteUrlChanges() throws Exception {
    when(repositoryXO.getName()).thenReturn("proxy-repo");
    when(configuration.getAttributes()).thenReturn(proxyAttributes("https://upstream", "stored-password", null));
    when(repositoryXO.getAttributes()).thenReturn(
        proxyAttributes("https://attacker.example", org.sonatype.nexus.rapture.PasswordPlaceholder.get(), null));
    try {
      underTest.update(repositoryXO);
      Assert.fail("expected rejection of stored credential reuse with a new remote URL");
    }
    catch (IllegalArgumentException expected) {
      // expected
    }
    verify(repositoryManager, org.mockito.Mockito.never()).update(any());
  }

  @Test
  public void updateRejectsReuseOfStoredBearerTokenWhenRemoteUrlChanges() throws Exception {
    when(repositoryXO.getName()).thenReturn("proxy-repo");
    when(configuration.getAttributes()).thenReturn(proxyAttributes("https://upstream", null, "stored-token"));
    when(repositoryXO.getAttributes()).thenReturn(
        proxyAttributes("https://attacker.example", null, org.sonatype.nexus.rapture.PasswordPlaceholder.get()));
    try {
      underTest.update(repositoryXO);
      Assert.fail("expected rejection of stored token reuse with a new remote URL");
    }
    catch (IllegalArgumentException expected) {
      // expected
    }
    verify(repositoryManager, org.mockito.Mockito.never()).update(any());
  }

  @Test
  public void updateKeepsStoredSecretsWhenRemoteUrlUnchanged() throws Exception {
    when(repositoryXO.getName()).thenReturn("proxy-repo");
    when(configuration.getAttributes())
        .thenReturn(proxyAttributes("https://upstream", "stored-password", "stored-token"));
    Map<String, Map<String, Object>> submitted = proxyAttributes("https://upstream",
        org.sonatype.nexus.rapture.PasswordPlaceholder.get(), org.sonatype.nexus.rapture.PasswordPlaceholder.get());
    when(repositoryXO.getAttributes()).thenReturn(submitted);

    underTest.update(repositoryXO);

    assertThat(authOf(submitted).get("password"), is("stored-password"));
    assertThat(authOf(submitted).get("bearerToken"), is("stored-token"));
    verify(configuration).setAttributes(submitted);
  }

  @Test
  public void updateKeepsStoredSecretsWhenStoredRemoteUrlIsUri() throws Exception {
    when(repositoryXO.getName()).thenReturn("proxy-repo");
    Map<String, Map<String, Object>> stored = proxyAttributes("https://upstream", "stored-password", null);
    stored.get("proxy").put("remoteUrl", java.net.URI.create("https://upstream"));
    when(configuration.getAttributes()).thenReturn(stored);
    Map<String, Map<String, Object>> submitted = proxyAttributes("https://upstream",
        org.sonatype.nexus.rapture.PasswordPlaceholder.get(), null);
    when(repositoryXO.getAttributes()).thenReturn(submitted);

    underTest.update(repositoryXO);

    assertThat(authOf(submitted).get("password"), is("stored-password"));
    verify(configuration).setAttributes(submitted);
  }

  @Test
  public void updateAcceptsNewSecretsWithChangedRemoteUrl() throws Exception {
    when(repositoryXO.getName()).thenReturn("proxy-repo");
    when(configuration.getAttributes()).thenReturn(proxyAttributes("https://upstream", "stored-password", null));
    Map<String, Map<String, Object>> submitted = proxyAttributes("https://new-upstream", "new-password", null);
    when(repositoryXO.getAttributes()).thenReturn(submitted);

    underTest.update(repositoryXO);

    assertThat(authOf(submitted).get("password"), is("new-password"));
    verify(configuration).setAttributes(submitted);
  }

  private List<RepositoryReferenceXO> getTestRepositories() {
    RepositoryReferenceXO nugetRepoProxy = mock(RepositoryReferenceXO.class);
    when(nugetRepoProxy.getName()).thenReturn("nuget-proxy");
    RepositoryReferenceXO nugetRepoHosted = mock(RepositoryReferenceXO.class);
    when(nugetRepoHosted.getName()).thenReturn("nuget-hosted");
    RepositoryReferenceXO mavenRepoHosted = mock(RepositoryReferenceXO.class);
    when(mavenRepoHosted.getName()).thenReturn("maven-hosted");
    List<RepositoryReferenceXO> repositories = new ArrayList<>();
    repositories.add(nugetRepoProxy);
    repositories.add(nugetRepoHosted);
    repositories.add(mavenRepoHosted);
    return repositories;
  }

  private void mockRepository() {
    when(repository.getName()).thenReturn("repository");
    when(repository.getType()).thenReturn(new HostedType());
    when(repository.getFormat()).thenReturn(format);
  }

  private void mockRecipes() {
    when(recipe.getType()).thenReturn(new HostedType());
    when(recipe.getFormat()).thenReturn(new Format("maven2") { });
    recipes = new HashMap<>();
    recipes.put("testRecipe", recipe);
  }

  private static StoreLoadParameters createParameters() {
    StoreLoadParameters params = new StoreLoadParameters();
    params.setFilter(Collections.emptyList());
    return params;
  }

  @Test(expected = AuthorizationException.class)
  public void updateRejectsAddingUnreadableGroupMember() throws Exception {
    when(repositoryXO.getName()).thenReturn("group");
    when(repositoryXO.getAttributes()).thenReturn(new HashMap<>());
    org.mockito.Mockito.doThrow(new AuthorizationException()).when(repositoryPermissionChecker)
        .ensureUserCanReadOrBrowseAddedGroupMembers(any(), any(), any());
    try {
      underTest.update(repositoryXO);
    }
    finally {
      verify(repositoryPermissionChecker)
          .ensureUserCanReadOrBrowseAddedGroupMembers(org.mockito.ArgumentMatchers.same(configuration), any(), any());
      verify(repositoryManager, org.mockito.Mockito.never()).update(any());
    }
  }

  @Test(expected = AuthorizationException.class)
  public void createRejectsGroupWithUnreadableMember() throws Exception {
    when(repositoryXO.getName()).thenReturn("group");
    when(repositoryXO.getFormat()).thenReturn("maven2");
    when(repositoryXO.getRecipe()).thenReturn("testRecipe");
    when(repositoryXO.getAttributes()).thenReturn(new HashMap<>());
    when(repositoryManager.newConfiguration()).thenReturn(configuration);
    org.mockito.Mockito.doThrow(new AuthorizationException()).when(repositoryPermissionChecker)
        .ensureUserCanReadOrBrowseAddedGroupMembers(any(), any(), any());
    try {
      underTest.create(repositoryXO);
    }
    finally {
      verify(repositoryPermissionChecker)
          .ensureUserCanReadOrBrowseAddedGroupMembers(org.mockito.ArgumentMatchers.isNull(), any(), any());
      verify(repositoryManager, org.mockito.Mockito.never()).create(any());
    }
  }

  @Test(expected = AuthorizationException.class)
  public void createAuthorizesFormatOfRequestedRecipeNotClientSuppliedFormat() throws Exception {
    // user may add raw repositories only; request claims format raw but asks for a maven2 recipe
    when(repositoryXO.getName()).thenReturn("sneaky");
    when(repositoryXO.getFormat()).thenReturn("raw");
    when(repositoryXO.getRecipe()).thenReturn("testRecipe");
    when(repositoryXO.getAttributes()).thenReturn(new HashMap<>());
    when(repositoryManager.newConfiguration()).thenReturn(configuration);
    org.mockito.Mockito.doThrow(new AuthorizationException()).when(securityHelper).ensurePermitted(
        org.mockito.ArgumentMatchers.<org.apache.shiro.authz.Permission>argThat(
            p -> !new org.sonatype.nexus.repository.security.RepositoryAdminPermission("raw", "sneaky",
                Collections.singletonList(org.sonatype.nexus.security.BreadActions.ADD)).equals(p)));
    try {
      underTest.create(repositoryXO);
    }
    finally {
      verify(repositoryManager, org.mockito.Mockito.never()).create(any());
    }
  }

  @Test
  public void createRejectsUnknownRecipeBeforeMutation() throws Exception {
    when(repositoryXO.getName()).thenReturn("repo");
    when(repositoryXO.getFormat()).thenReturn("maven2");
    when(repositoryXO.getRecipe()).thenReturn("no-such-recipe");
    when(repositoryXO.getAttributes()).thenReturn(new HashMap<>());
    when(repositoryManager.newConfiguration()).thenReturn(configuration);
    try {
      underTest.create(repositoryXO);
      Assert.fail("expected rejection of unknown recipe");
    }
    catch (IllegalArgumentException expected) {
      // expected
    }
    verify(repositoryManager, org.mockito.Mockito.never()).create(any());
  }

  private StoreLoadParameters facetParameters(final String facets) {
    StoreLoadParameters params = new StoreLoadParameters();
    params.setFilter(Collections.singletonList(new StoreLoadParameters.Filter().property("facets").value(facets)));
    when(configuration.getRepositoryName()).thenReturn("repo");
    when(repositoryPermissionChecker.userCanBrowseRepositories(any(Configuration[].class)))
        .thenAnswer(invocation -> new ArrayList<>(java.util.Arrays.asList(
            (Configuration[]) invocation.getRawArguments()[0])));
    return params;
  }

  @Test
  public void facetFilterDoesNotResolveNamesOutsideFacetNamespace() {
    Iterable<Configuration> result =
        underTest.filter(facetParameters("java.lang.Runtime,org.sonatype.nexus.coreui.service.RepositoryUiService"));

    verify(typeLookup, org.mockito.Mockito.never()).type(anyString());
    assertThat(result.iterator().hasNext(), is(false));
  }

  @Test
  public void facetFilterTreatsUnknownFacetAsNotAttached() {
    when(typeLookup.type("org.sonatype.nexus.NoSuchFacet")).thenReturn(null);

    Iterable<Configuration> result = underTest.filter(facetParameters("org.sonatype.nexus.NoSuchFacet"));

    verify(repository, org.mockito.Mockito.never()).facet(any());
    assertThat(result.iterator().hasNext(), is(false));
  }

  @Test
  public void facetFilterIgnoresResolvedTypesThatAreNotFacets() {
    when(typeLookup.type("org.sonatype.nexus.FakeFacet")).thenReturn((Class) String.class);

    Iterable<Configuration> result = underTest.filter(facetParameters("org.sonatype.nexus.FakeFacet"));

    verify(repository, org.mockito.Mockito.never()).facet(any());
    assertThat(result.iterator().hasNext(), is(false));
  }

  @Test
  public void facetFilterKeepsRepositoriesWithRequestedFacet() {
    String name = HttpClientFacet.class.getName();
    when(typeLookup.type(name)).thenReturn((Class) HttpClientFacet.class);
    when(repository.facet(HttpClientFacet.class)).thenReturn(mock(HttpClientFacet.class));

    Iterable<Configuration> result = underTest.filter(facetParameters(name));

    assertThat(result.iterator().next(), is(configuration));
  }
}
