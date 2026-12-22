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
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

import javax.inject.Inject;
import javax.inject.Named;
import javax.inject.Singleton;

import org.sonatype.goodies.common.ComponentSupport;
import org.sonatype.nexus.common.event.EventAware;
import org.sonatype.nexus.security.UserPrincipalsExpired;
import org.sonatype.nexus.security.UserPrincipalsHelper;
import org.sonatype.nexus.security.authc.UserPasswordChanged;

import com.google.common.eventbus.Subscribe;
import org.apache.shiro.SecurityUtils;
import org.apache.shiro.authz.AuthorizationInfo;
import org.apache.shiro.cache.Cache;
import org.apache.shiro.mgt.RealmSecurityManager;
import org.apache.shiro.realm.AuthorizingRealm;
import org.apache.shiro.realm.Realm;
import org.apache.shiro.mgt.SessionsSecurityManager;
import org.apache.shiro.session.Session;
import org.apache.shiro.session.mgt.DefaultSessionManager;
import org.apache.shiro.session.mgt.eis.SessionDAO;
import org.apache.shiro.subject.PrincipalCollection;
import org.apache.shiro.subject.support.DefaultSubjectContext;

import static com.google.common.base.Preconditions.checkNotNull;

/**
 * Revokes the sessions and cached permissions of a single account when it is deleted, deactivated or its password
 * changes (CVE-2026-17600). Only sessions whose primary principal is the account's userId from the account's
 * authentication realm are revoked; other users, including same-named users from other realms, are untouched.
 *
 * On a password change the caller's own session is kept, so a user changing their own password stays signed in while
 * all their other sessions are revoked.
 */
@Named
@Singleton
public class UserSessionRevoker
    extends ComponentSupport
    implements EventAware
{
  private final Supplier<SessionDAO> sessionDAO;

  private final RealmSecurityManager realmSecurityManager;

  private final UserPrincipalsHelper principalsHelper;

  @Inject
  public UserSessionRevoker(
      final RealmSecurityManager realmSecurityManager,
      final UserPrincipalsHelper principalsHelper)
  {
    // the SessionDAO is resolved via the security manager, as injecting it here would duplicate its binding
    this(() -> sessionDAOOf(realmSecurityManager), realmSecurityManager, principalsHelper);
  }

  UserSessionRevoker(
      final Supplier<SessionDAO> sessionDAO,
      final RealmSecurityManager realmSecurityManager,
      final UserPrincipalsHelper principalsHelper)
  {
    this.sessionDAO = checkNotNull(sessionDAO);
    this.realmSecurityManager = checkNotNull(realmSecurityManager);
    this.principalsHelper = checkNotNull(principalsHelper);
  }

  private static SessionDAO sessionDAOOf(final RealmSecurityManager securityManager) {
    if (securityManager instanceof SessionsSecurityManager) {
      Object sessionManager = ((SessionsSecurityManager) securityManager).getSessionManager();
      if (sessionManager instanceof DefaultSessionManager) {
        return ((DefaultSessionManager) sessionManager).getSessionDAO();
      }
    }
    return null;
  }

  /**
   * Fired for account deletion and for deactivation (status change of an active user).
   */
  @Subscribe
  public void on(final UserPrincipalsExpired event) {
    if (event.getUserId() == null) {
      return; // bulk expiry of unknown principals; caches are flushed elsewhere
    }
    revoke(event.getUserId(), event.getSource(), null);
  }

  @Subscribe
  public void on(final UserPasswordChanged event) {
    if (event.getUserId() == null) {
      return;
    }
    revoke(event.getUserId(), event.getSource(), currentSessionId());
  }

  private void revoke(final String userId, final String source, final Serializable keepSessionId) {
    // unknown/absent source: fall back to userId only, preferring over-revocation to leaving a session alive
    String realmName = principalsHelper.findAuthenticationRealmName(source).orElse(null);

    SessionDAO dao = sessionDAO.get();
    List<Session> doomed = new ArrayList<>();
    for (Session session : dao == null ? new ArrayList<Session>() : dao.getActiveSessions()) {
      if (keepSessionId != null && keepSessionId.equals(session.getId())) {
        continue;
      }
      Object principals = session.getAttribute(DefaultSubjectContext.PRINCIPALS_SESSION_KEY);
      if (principals instanceof PrincipalCollection && matches((PrincipalCollection) principals, userId, realmName)) {
        doomed.add(session);
      }
    }
    for (Session session : doomed) {
      log.debug("Revoking session {} of user {}", session.getId(), userId);
      try {
        session.stop();
      }
      catch (RuntimeException e) {
        log.debug("Failed to stop session {}", session.getId(), e);
      }
      dao.delete(session);
    }

    clearAuthorizationCache(userId, realmName);
  }

  private void clearAuthorizationCache(final String userId, final String realmName) {
    Collection<Realm> realms = realmSecurityManager.getRealms();
    if (realms == null) {
      return;
    }
    for (Realm realm : realms) {
      if (!(realm instanceof AuthorizingRealm)) {
        continue;
      }
      Cache<Object, AuthorizationInfo> cache = ((AuthorizingRealm) realm).getAuthorizationCache();
      if (cache == null) {
        continue;
      }
      List<Object> stale = new ArrayList<>();
      for (Object key : cache.keys()) {
        if (key instanceof PrincipalCollection && matches((PrincipalCollection) key, userId, realmName)) {
          stale.add(key);
        }
      }
      stale.forEach(cache::remove);
    }
  }

  private static boolean matches(final PrincipalCollection principals, final String userId, final String realmName) {
    if (principals.isEmpty() || !userId.equals(String.valueOf(principals.getPrimaryPrincipal()))) {
      return false;
    }
    return realmName == null || principals.getRealmNames().contains(realmName);
  }

  private static Serializable currentSessionId() {
    try {
      return Optional.ofNullable(SecurityUtils.getSubject().getSession(false)).map(Session::getId).orElse(null);
    }
    catch (RuntimeException e) {
      return null; // no subject bound (e.g. background task)
    }
  }
}
