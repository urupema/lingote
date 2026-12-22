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
package org.apache.shiro.nexus;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import javax.servlet.http.HttpServletRequest;

import org.sonatype.goodies.common.Time;
import org.sonatype.nexus.cache.CacheHelper;
import org.sonatype.nexus.common.event.EventManager;
import org.sonatype.nexus.security.authc.AuthenticationAttemptGuard;

import org.apache.shiro.authc.AuthenticationException;
import org.apache.shiro.authc.AuthenticationInfo;
import org.apache.shiro.authc.AuthenticationToken;
import org.apache.shiro.authc.ExcessiveAttemptsException;
import org.apache.shiro.authc.IncorrectCredentialsException;
import org.apache.shiro.authc.UsernamePasswordToken;
import org.apache.shiro.realm.SimpleAccountRealm;
import org.apache.shiro.util.ThreadContext;
import org.apache.shiro.web.subject.WebSubject;
import org.junit.Before;
import org.junit.Test;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * CVE-2026-3329: remote credential guessing through password authentication. Every password route (HTTP BASIC,
 * UI session login, re-authentication tickets, change password) converges on
 * {@link NexusWebSecurityManager#authenticate}.
 */
public class NexusWebSecurityManagerThrottleTest
{
  private static final String ATTACKER = "203.0.113.66";

  private static final String USER_HOST = "10.0.0.5";

  private final AtomicInteger realmCalls = new AtomicInteger();

  private final AtomicLong nanos = new AtomicLong(1_000L);

  private NexusWebSecurityManager manager;

  @Before
  public void setUp() {
    manager = managerWith(true, 100);
  }

  private NexusWebSecurityManager managerWith(final boolean enabled, final int maxTrackedKeys) {
    // 5 failures per account+source, 20 per source, 30s base delay doubling up to 15 minutes
    AuthenticationAttemptGuard guard = new AuthenticationAttemptGuard(enabled, 5, 20, Time.seconds(30),
        Time.minutes(15), maxTrackedKeys, nanos::get);
    NexusWebSecurityManager m = new NexusWebSecurityManager(() -> mock(EventManager.class),
        () -> mock(CacheHelper.class), () -> Time.minutes(2), guard);
    SimpleAccountRealm realm = new SimpleAccountRealm("test")
    {
      @Override
      protected AuthenticationInfo doGetAuthenticationInfo(final AuthenticationToken token) {
        realmCalls.incrementAndGet();
        return super.doGetAuthenticationInfo(token);
      }
    };
    realm.addAccount("alice", "correct-horse");
    for (int i = 0; i < 40; i++) {
      realm.addAccount("user" + i, "pw" + i);
    }
    m.setRealm(realm);
    return m;
  }

  private void advance(final long seconds) {
    nanos.addAndGet(SECONDS.toNanos(seconds));
  }

  private AuthenticationInfo login(final String user, final String password, final String host) {
    return manager.authenticate(new UsernamePasswordToken(user, password, false, host));
  }

  private void guess(final String user, final String host) {
    try {
      login(user, "guess", host);
      fail("expected failure");
    }
    catch (IncorrectCredentialsException expected) {
      // realm rejected the guess
    }
  }

  private void assertThrottled(final String user, final String password, final String host) {
    int before = realmCalls.get();
    try {
      login(user, password, host);
      fail("expected throttling");
    }
    catch (ExcessiveAttemptsException expected) {
      assertEquals("throttled attempt must not reach realms", before, realmCalls.get());
    }
  }

  @Test
  public void repeatedGuessesAreCutOffEvenForTheCorrectPassword() {
    for (int i = 0; i < 5; i++) {
      guess("alice", ATTACKER);
    }
    assertThrottled("alice", "correct-horse", ATTACKER);
    assertEquals(5, realmCalls.get());
  }

  @Test
  public void throttleExpiresAndBacksOffExponentially() {
    for (int i = 0; i < 5; i++) {
      guess("alice", ATTACKER);
    }
    advance(29);
    assertThrottled("alice", "guess", ATTACKER);
    advance(1);
    guess("alice", ATTACKER);              // 6th failure -> 60s
    advance(59);
    assertThrottled("alice", "guess", ATTACKER);
    advance(1);
    assertNotNull(login("alice", "correct-horse", ATTACKER));
  }

  @Test
  public void backoffIsCapped() {
    for (int i = 0; i < 5; i++) {
      guess("alice", ATTACKER);
    }
    for (int i = 0; i < 12; i++) {
      advance(15 * 60);
      guess("alice", ATTACKER);
    }
    advance(15 * 60);
    assertNotNull(login("alice", "correct-horse", ATTACKER));
  }

  @Test
  public void attackerDoesNotLockOutLegitimateUserFromAnotherSource() {
    for (int i = 0; i < 5; i++) {
      guess("alice", ATTACKER);
    }
    assertNotNull(login("alice", "correct-horse", USER_HOST));
  }

  @Test
  public void successResetsAccountCounterForOccasionalTypos() {
    for (int round = 0; round < 3; round++) {
      for (int i = 0; i < 4; i++) {
        guess("alice", USER_HOST);
      }
      assertNotNull(login("alice", "correct-horse", USER_HOST));
    }
  }

  @Test
  public void usernameCaseVariantsShareCounter() {
    for (int i = 0; i < 5; i++) {
      try {
        login(i % 2 == 0 ? "ALICE" : "Alice", "guess", ATTACKER);
      }
      catch (AuthenticationException expected) {
        // ignore
      }
    }
    assertThrottled("alice", "correct-horse", ATTACKER);
  }

  @Test
  public void passwordSprayingFromOneSourceIsCutOff() {
    for (int i = 0; i < 20; i++) {
      guess("user" + i, ATTACKER);
    }
    assertThrottled("user30", "pw30", ATTACKER);
    assertNotNull(login("user30", "pw30", USER_HOST));
  }

  @Test
  public void successDoesNotResetSourceCounter() {
    for (int i = 0; i < 19; i++) {
      guess("user" + i, ATTACKER);
    }
    assertNotNull(login("alice", "correct-horse", ATTACKER));
    guess("user19", ATTACKER);
    assertThrottled("user30", "pw30", ATTACKER);
  }

  @Test
  public void attemptsWithoutHostAreStillThrottled() {
    for (int i = 0; i < 5; i++) {
      guess("alice", null);
    }
    assertThrottled("alice", "correct-horse", null);
  }

  @Test
  public void hostlessFailuresDoNotBlockOtherAccounts() {
    // no shared "unknown source" key: 30 hostless failures across accounts must not block an unrelated login
    for (int i = 0; i < 30; i++) {
      try {
        login("user" + i, "guess", null);
      }
      catch (IncorrectCredentialsException expected) {
        // ignore
      }
    }
    assertNotNull(login("alice", "correct-horse", null));
  }

  @Test
  public void hostlessProgrammaticLoginsAreKeyedByRequestAddress() {
    WebSubject attacker = mock(WebSubject.class);
    HttpServletRequest attackerRequest = mock(HttpServletRequest.class);
    when(attackerRequest.getRemoteAddr()).thenReturn(ATTACKER);
    when(attacker.getServletRequest()).thenReturn(attackerRequest);
    ThreadContext.bind(attacker);
    try {
      for (int i = 0; i < 5; i++) {
        guess("alice", null);
      }
      assertThrottled("alice", "correct-horse", null);
    }
    finally {
      ThreadContext.unbindSubject();
    }
    // the same account from the real user's address (UI login, ticket, change password) is unaffected
    WebSubject owner = mock(WebSubject.class);
    HttpServletRequest ownerRequest = mock(HttpServletRequest.class);
    when(ownerRequest.getRemoteAddr()).thenReturn(USER_HOST);
    when(owner.getServletRequest()).thenReturn(ownerRequest);
    ThreadContext.bind(owner);
    try {
      assertNotNull(login("alice", "correct-horse", null));
    }
    finally {
      ThreadContext.unbindSubject();
    }
  }

  @Test
  public void trackingIsBoundedAndKeepsThrottlingActiveAttacker() {
    manager = managerWith(true, 10);
    for (int i = 0; i < 5; i++) {
      guess("alice", ATTACKER);
    }
    for (int i = 0; i < 40; i++) {
      try {
        login("user" + i, "guess", "198.51.100." + i);
      }
      catch (AuthenticationException expected) {
        // ignore
      }
    }
    // blocked entries are preferred over idle ones when evicting
    assertThrottled("alice", "correct-horse", ATTACKER);
  }

  @Test
  public void disabledGuardKeepsLegacyBehaviour() {
    manager = managerWith(false, 100);
    for (int i = 0; i < 30; i++) {
      guess("alice", ATTACKER);
    }
    assertEquals(30, realmCalls.get());
    assertNotNull(login("alice", "correct-horse", ATTACKER));
  }

  @Test
  public void nonPasswordTokensAreNotThrottled() {
    for (int i = 0; i < 5; i++) {
      guess("alice", ATTACKER);
    }
    AuthenticationToken other = new AuthenticationToken()
    {
      public Object getPrincipal() {
        return "alice";
      }

      public Object getCredentials() {
        return "x";
      }
    };
    try {
      manager.authenticate(other);
      fail();
    }
    catch (ExcessiveAttemptsException e) {
      fail("non password token must not be throttled");
    }
    catch (AuthenticationException expected) {
      assertTrue(true);
    }
  }
}
