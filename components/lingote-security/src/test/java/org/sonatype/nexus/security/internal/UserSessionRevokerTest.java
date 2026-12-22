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
package org.sonatype.nexus.security.internal;

import java.io.Serializable;
import java.util.Arrays;
import java.util.Collections;

import org.sonatype.goodies.testsupport.TestSupport;
import org.sonatype.nexus.security.UserPrincipalsExpired;
import org.sonatype.nexus.security.UserPrincipalsHelper;
import org.sonatype.nexus.security.authc.UserPasswordChanged;
import org.sonatype.nexus.security.user.UserManager;

import org.apache.shiro.authz.AuthorizationInfo;
import org.apache.shiro.authz.SimpleAuthorizationInfo;
import org.apache.shiro.cache.Cache;
import org.apache.shiro.cache.MapCache;
import org.apache.shiro.mgt.RealmSecurityManager;
import org.apache.shiro.realm.AuthorizingRealm;
import org.apache.shiro.session.mgt.SimpleSession;
import org.apache.shiro.session.mgt.eis.MemorySessionDAO;
import org.apache.shiro.subject.PrincipalCollection;
import org.apache.shiro.subject.SimplePrincipalCollection;
import org.apache.shiro.subject.Subject;
import org.apache.shiro.subject.support.DefaultSubjectContext;
import org.apache.shiro.util.ThreadContext;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.Mock;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * CVE-2026-17600: sessions and cached permissions must be revoked when an account is deleted, deactivated or has its
 * password changed, without touching other users.
 */
public class UserSessionRevokerTest
    extends TestSupport
{
  private static final String REALM = "NexusAuthenticatingRealm";

  private static final String OTHER_REALM = "LdapRealm";

  @Mock
  private RealmSecurityManager realmSecurityManager;

  @Mock
  private AuthorizingRealm authorizingRealm;

  private MemorySessionDAO sessionDAO;

  private Cache<Object, AuthorizationInfo> authzCache;

  private UserSessionRevoker underTest;

  @Before
  public void setUp() {
    sessionDAO = new MemorySessionDAO();
    authzCache = new MapCache<>("authz", new java.util.HashMap<>());
    when(authorizingRealm.getAuthorizationCache()).thenReturn(authzCache);
    when(realmSecurityManager.getRealms()).thenReturn(Collections.singletonList(authorizingRealm));

    UserManager defaultManager = mock(UserManager.class);
    when(defaultManager.getSource()).thenReturn("default");
    when(defaultManager.getAuthenticationRealmName()).thenReturn(REALM);
    UserManager ldapManager = mock(UserManager.class);
    when(ldapManager.getSource()).thenReturn("LDAP");
    when(ldapManager.getAuthenticationRealmName()).thenReturn(OTHER_REALM);

    underTest = new UserSessionRevoker(() -> sessionDAO, realmSecurityManager,
        new UserPrincipalsHelper(Arrays.asList(defaultManager, ldapManager)));
  }

  @After
  public void tearDown() {
    ThreadContext.unbindSubject();
  }

  private Serializable login(final String userId, final String realm) {
    PrincipalCollection principals = new SimplePrincipalCollection(userId, realm);
    SimpleSession session = new SimpleSession();
    session.setAttribute(DefaultSubjectContext.PRINCIPALS_SESSION_KEY, principals);
    authzCache.put(principals, new SimpleAuthorizationInfo());
    return sessionDAO.create(session);
  }

  private boolean active(final Serializable id) {
    return sessionDAO.getActiveSessions().stream().anyMatch(s -> s.getId().equals(id));
  }

  private boolean permissionsCached(final String userId, final String realm) {
    return authzCache.get(new SimplePrincipalCollection(userId, realm)) != null;
  }

  @Test
  public void deletionRevokesOnlyThatUsersSessionsAndPermissions() {
    Serializable victim = login("bob", REALM);
    Serializable victim2 = login("bob", REALM);
    Serializable other = login("alice", REALM);
    Serializable sameIdOtherRealm = login("bob", OTHER_REALM);
    Serializable anonymous = sessionDAO.create(new SimpleSession());

    underTest.on(new UserPrincipalsExpired("bob", "default"));

    assertThat(active(victim), is(false));
    assertThat(active(victim2), is(false));
    assertThat(permissionsCached("bob", REALM), is(false));
    assertThat(active(other), is(true));
    assertThat(active(sameIdOtherRealm), is(true));
    assertThat(active(anonymous), is(true));
    assertThat(permissionsCached("alice", REALM), is(true));
    assertThat(permissionsCached("bob", OTHER_REALM), is(true));
  }

  @Test
  public void deactivationRevokesSessions() {
    // DefaultSecuritySystem.updateUser posts the same event when an active user changes status
    Serializable victim = login("carol", REALM);
    Serializable other = login("dave", REALM);

    underTest.on(new UserPrincipalsExpired("carol", "default"));

    assertThat(active(victim), is(false));
    assertThat(active(other), is(true));
  }

  @Test
  public void passwordChangeRevokesOtherSessionsButKeepsCurrentOne() {
    Serializable current = login("erin", REALM);
    Serializable stolen = login("erin", REALM);
    Serializable other = login("frank", REALM);
    Subject subject = mock(Subject.class);
    when(subject.getSession(false)).thenReturn(sessionDAO.readSession(current));
    ThreadContext.bind(subject);

    underTest.on(new UserPasswordChanged("erin", "default", true));

    assertThat(active(stolen), is(false));
    assertThat(active(current), is(true));
    assertThat(active(other), is(true));
    assertThat(permissionsCached("erin", REALM), is(false));
  }

  @Test
  public void adminPasswordResetRevokesAllTargetSessions() {
    Serializable victim = login("gina", REALM);
    Serializable admin = login("admin", REALM);
    Subject subject = mock(Subject.class);
    when(subject.getSession(false)).thenReturn(sessionDAO.readSession(admin));
    ThreadContext.bind(subject);

    underTest.on(new UserPasswordChanged("gina", "default", true));

    assertThat(active(victim), is(false));
    assertThat(active(admin), is(true));
  }

  @Test
  public void passwordChangeWithoutCacheClearStillRevokesSessions() {
    Serializable victim = login("hank", REALM);

    underTest.on(new UserPasswordChanged("hank", false));

    assertThat(active(victim), is(false));
  }

  @Test
  public void bulkExpiryEventIsIgnored() {
    Serializable session = login("ivy", REALM);

    underTest.on(new UserPrincipalsExpired());

    assertThat(sessionDAO.readSession(session), notNullValue());
    assertThat(authzCache.get(new SimplePrincipalCollection("ivy", REALM)), notNullValue());
    assertThat(authzCache.get("missing"), nullValue());
  }
}
