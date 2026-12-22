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
package org.sonatype.nexus.internal.security.apikey;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import org.sonatype.goodies.testsupport.TestSupport;
import org.sonatype.nexus.common.db.DatabaseCheck;
import org.sonatype.nexus.common.event.EventManager;
import org.sonatype.nexus.crypto.secrets.Secret;
import org.sonatype.nexus.crypto.secrets.SecretsFactory;
import org.sonatype.nexus.crypto.secrets.SecretsService;
import org.sonatype.nexus.datastore.api.DataSessionSupplier;
import org.sonatype.nexus.datastore.mybatis.handlers.SecretTypeHandler;
import org.sonatype.nexus.internal.security.apikey.store.ApiKeyStoreImpl;
import org.sonatype.nexus.internal.security.apikey.store.ApiKeyStoreV2Impl;
import org.sonatype.nexus.internal.security.apikey.store.ApiKeyV2DAO;
import org.sonatype.nexus.kv.GlobalKeyValueStore;
import org.sonatype.nexus.security.UserPrincipalsExpired;
import org.sonatype.nexus.security.UserPrincipalsHelper;
import org.sonatype.nexus.security.authc.apikey.ApiKeyFactory;
import org.sonatype.nexus.security.user.User;
import org.sonatype.nexus.security.user.UserManager;
import org.sonatype.nexus.security.user.UserStatus;
import org.sonatype.nexus.testdb.DataSessionRule;
import org.sonatype.nexus.transaction.TransactionModule;

import com.google.inject.Guice;
import com.google.inject.Provides;
import org.apache.shiro.subject.PrincipalCollection;
import org.apache.shiro.subject.SimplePrincipalCollection;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.mockito.Mock;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Regression: a persisted bearer token of a deleted local user must not authenticate a later user re-created with
 * the same user ID, while tokens of other users (including same ID in another realm) stay valid.
 */
public class ApiKeyServiceImplRecreatedUserTest
    extends TestSupport
{
  private static final String LOCAL_SOURCE = "default";

  private static final String LOCAL_REALM = "NexusAuthenticatingRealm";

  private static final String LDAP_SOURCE = "LDAP";

  private static final String LDAP_REALM = "LdapAuthenticatingRealm";

  private static final String NPM = "npm";

  private static final String NUGET = "NuGet";

  private static final PrincipalCollection LOCAL_BOB = new SimplePrincipalCollection("bob", LOCAL_REALM);

  private static final PrincipalCollection LOCAL_ALICE = new SimplePrincipalCollection("alice", LOCAL_REALM);

  private static final PrincipalCollection LDAP_BOB = new SimplePrincipalCollection("bob", LDAP_REALM);

  private static final char[] BOB_NPM = "bobnpmaccesssecret01".toCharArray();

  private static final char[] BOB_NUGET = "bobnugetaccesssecret".toCharArray();

  private static final char[] ALICE_NPM = "alicenpmaccesssecret".toCharArray();

  private static final char[] LDAP_BOB_NPM = "ldapbobnpmaccesssecr".toCharArray();

  private final Map<Integer, Secret> secrets = new HashMap<>();

  private final SecretsFactory factory = mock(SecretsFactory.class);

  @Mock
  private EventManager eventManager;

  @Mock
  private SecretsService secretsService;

  @Mock
  private DatabaseCheck check;

  @Mock
  private GlobalKeyValueStore kv;

  @Mock
  private ApiKeyStoreImpl v1;

  @Mock
  private DefaultApiKeyFactory defaultApiKeyFactory;

  @Mock
  private UserManager localUsers;

  @Mock
  private UserManager ldapUsers;

  @Rule
  public DataSessionRule sessionRule =
      new DataSessionRule().access(ApiKeyV2DAO.class).handle(new SecretTypeHandler(factory));

  private ApiKeyServiceImpl underTest;

  @Before
  public void setup() throws Exception {
    when(secretsService.encrypt(any(), any(), any())).thenAnswer(invocation -> {
      Secret secret = mock(Secret.class);
      when(secret.getId()).thenReturn("" + secrets.size());
      when(secret.decrypt()).thenReturn(invocation.getArgument(1, char[].class));
      secrets.put(secrets.size(), secret);
      return secret;
    });
    when(factory.from(any()))
        .thenAnswer(invocation -> secrets.get(Integer.valueOf(invocation.getArgument(0, String.class))));

    when(localUsers.getSource()).thenReturn(LOCAL_SOURCE);
    when(localUsers.getAuthenticationRealmName()).thenReturn(LOCAL_REALM);
    when(ldapUsers.getSource()).thenReturn(LDAP_SOURCE);
    when(ldapUsers.getAuthenticationRealmName()).thenReturn(LDAP_REALM);
    User active = new User();
    active.setStatus(UserStatus.active);
    when(localUsers.getUser(anyString())).thenReturn(active);
    when(ldapUsers.getUser(anyString())).thenReturn(active);

    when(check.isAtLeast(anyString())).thenReturn(true);
    when(kv.getBoolean(any())).thenReturn(Optional.of(true));

    ApiKeyStoreV2Impl v2 = Guice.createInjector(new TransactionModule()
    {
      @Provides
      DataSessionSupplier getDataSessionSupplier() {
        return sessionRule;
      }

      @Provides
      EventManager getEventManager() {
        return eventManager;
      }

      @Provides
      SecretsService getSecretsService() {
        return secretsService;
      }
    }).getInstance(ApiKeyStoreV2Impl.class);

    UserPrincipalsHelper principalsHelper = new UserPrincipalsHelper(Arrays.asList(localUsers, ldapUsers));
    Map<String, ApiKeyFactory> factories = new HashMap<>();
    underTest = new ApiKeyServiceImpl(v1, v2, check, kv, principalsHelper, factories, defaultApiKeyFactory);
    underTest.start();
  }

  @Test
  public void deletedLocalUserTokensDoNotAuthenticateRecreatedUser() {
    underTest.persistApiKey(NPM, LOCAL_BOB, BOB_NPM, null);
    underTest.persistApiKey(NUGET, LOCAL_BOB, BOB_NUGET, null);
    underTest.persistApiKey(NPM, LOCAL_ALICE, ALICE_NPM, null);
    underTest.persistApiKey(NPM, LDAP_BOB, LDAP_BOB_NPM, null);

    // DefaultSecuritySystem.deleteUser posts the user ID with the UserManager *source*
    underTest.on(new UserPrincipalsExpired("bob", LOCAL_SOURCE));

    // bob is re-created locally with the same ID (localUsers.getUser("bob") answers again)
    assertFalse(underTest.getApiKeyByToken(NPM, BOB_NPM).isPresent());
    assertFalse(underTest.getApiKeyByToken(NUGET, BOB_NUGET).isPresent());

    // unrelated users keep their tokens
    assertTrue(underTest.getApiKeyByToken(NPM, ALICE_NPM).isPresent());
    assertTrue(underTest.getApiKeyByToken(NPM, LDAP_BOB_NPM).isPresent());
  }
}
