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
package org.sonatype.nexus.security.authc;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

import javax.inject.Inject;
import javax.inject.Named;
import javax.inject.Singleton;

import org.sonatype.goodies.common.Time;

import com.google.common.annotations.VisibleForTesting;
import org.apache.shiro.authc.AuthenticationToken;
import org.apache.shiro.authc.ExcessiveAttemptsException;
import org.apache.shiro.authc.HostAuthenticationToken;
import org.apache.shiro.authc.UsernamePasswordToken;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import static com.google.common.base.Preconditions.checkArgument;
import static com.google.common.base.Preconditions.checkNotNull;

/**
 * Limits remote password guessing (CVE-2026-3329).
 *
 * Failed password attempts are counted per (normalized username, client host) and per client host. Once a counter
 * reaches its threshold the key is refused for a delay that doubles with each further failure, up to a cap; refused
 * attempts never reach the realms, so they reveal nothing about the password. A successful login clears only its
 * (username, host) counter, so a valid account cannot be used to reset password-spraying counters. Because the
 * account counter includes the host, an attacker cannot block the owner of an account from a different host.
 *
 * State lives on this node only: Lingote supports a single active node (see SEGURANCA-HA.md). Tracking is bounded;
 * when full, idle counters are dropped before active blocks.
 *
 * @since 3.76.1-lingote
 *
 * Bound explicitly by WebSecurityModule (installed without index scanning), hence not {@code @Named}.
 */
@Singleton
public class AuthenticationAttemptGuard
{
  private static final Logger log = LoggerFactory.getLogger(AuthenticationAttemptGuard.class);

  private static final String NO_HOST = "-";

  private final boolean enabled;

  private final int maxAccountFailures;

  private final int maxSourceFailures;

  private final long baseDelayNanos;

  private final long maxDelayNanos;

  private final int maxTrackedKeys;

  private final LongSupplier clock;

  private final Map<String, Counter> counters = new ConcurrentHashMap<>();

  private static final class Counter
  {
    int failures;

    long lastFailure;

    long blockedUntil;

    boolean blockedAt(final long now) {
      return now - blockedUntil < 0;
    }
  }

  @Inject
  public AuthenticationAttemptGuard(
      @Named("${nexus.security.authc.guard.enabled:-true}") final boolean enabled,
      @Named("${nexus.security.authc.guard.maxAccountFailures:-5}") final int maxAccountFailures,
      @Named("${nexus.security.authc.guard.maxSourceFailures:-50}") final int maxSourceFailures,
      @Named("${nexus.security.authc.guard.baseDelay:-30s}") final Time baseDelay,
      @Named("${nexus.security.authc.guard.maxDelay:-15m}") final Time maxDelay,
      @Named("${nexus.security.authc.guard.maxTrackedKeys:-10000}") final int maxTrackedKeys)
  {
    this(enabled, maxAccountFailures, maxSourceFailures, baseDelay, maxDelay, maxTrackedKeys, System::nanoTime);
  }

  @VisibleForTesting
  public AuthenticationAttemptGuard(
      final boolean enabled,
      final int maxAccountFailures,
      final int maxSourceFailures,
      final Time baseDelay,
      final Time maxDelay,
      final int maxTrackedKeys,
      final LongSupplier clock)
  {
    checkArgument(maxAccountFailures > 0 && maxSourceFailures > 0 && maxTrackedKeys > 0, "limits must be positive");
    checkArgument(baseDelay.toNanos() > 0 && maxDelay.toNanos() >= baseDelay.toNanos(), "invalid delays");
    this.enabled = enabled;
    this.maxAccountFailures = maxAccountFailures;
    this.maxSourceFailures = maxSourceFailures;
    this.baseDelayNanos = baseDelay.toNanos();
    this.maxDelayNanos = maxDelay.toNanos();
    this.maxTrackedKeys = maxTrackedKeys;
    this.clock = checkNotNull(clock);
  }

  /**
   * @throws ExcessiveAttemptsException when the token's account or source is currently refused
   */
  public void checkAllowed(final AuthenticationToken token) {
    if (!applies(token)) {
      return;
    }
    long now = clock.getAsLong();
    if (blocked(accountKey(token), now) || (hasHost(token) && blocked(sourceKey(token), now))) {
      log.debug("Refusing password authentication for {} from {}: too many failures", token.getPrincipal(),
          host(token));
      throw new ExcessiveAttemptsException("Too many failed authentication attempts");
    }
  }

  public void recordFailure(final AuthenticationToken token) {
    if (!applies(token)) {
      return;
    }
    long now = clock.getAsLong();
    fail(accountKey(token), maxAccountFailures, now);
    if (hasHost(token)) {
      // without a known client there is no meaningful source; one shared key would let anyone block every login
      fail(sourceKey(token), maxSourceFailures, now);
    }
    if (counters.size() > maxTrackedKeys) {
      prune(now);
    }
  }

  public void recordSuccess(final AuthenticationToken token) {
    if (applies(token)) {
      counters.remove(accountKey(token));
    }
  }

  private boolean applies(final AuthenticationToken token) {
    return enabled && token instanceof UsernamePasswordToken && token.getPrincipal() != null;
  }

  private boolean blocked(final String key, final long now) {
    Counter counter = counters.get(key);
    if (counter == null) {
      return false;
    }
    synchronized (counter) {
      return counter.blockedAt(now);
    }
  }

  private void fail(final String key, final int threshold, final long now) {
    Counter counter = counters.computeIfAbsent(key, k -> new Counter());
    synchronized (counter) {
      // forget stale counters so that sporadic typos never accumulate into a block
      if (counter.failures > 0 && now - counter.lastFailure > 2 * maxDelayNanos && !counter.blockedAt(now)) {
        counter.failures = 0;
      }
      counter.failures++;
      counter.lastFailure = now;
      int excess = counter.failures - threshold;
      if (excess >= 0) {
        long delay = excess >= 62 ? maxDelayNanos : Math.min(maxDelayNanos, baseDelayNanos << Math.min(excess, 62));
        if (delay <= 0) {
          delay = maxDelayNanos; // shift overflow
        }
        counter.blockedUntil = now + delay;
      }
    }
  }

  /**
   * Drop idle counters first; if still over capacity, drop the blocks that expire soonest.
   */
  private synchronized void prune(final long now) {
    if (counters.size() <= maxTrackedKeys) {
      return;
    }
    counters.entrySet().removeIf(e -> {
      synchronized (e.getValue()) {
        return !e.getValue().blockedAt(now);
      }
    });
    int target = maxTrackedKeys - maxTrackedKeys / 10;
    if (counters.size() > target) {
      List<Map.Entry<String, Counter>> entries = new ArrayList<>(counters.entrySet());
      entries.sort(Comparator.comparingLong(e -> e.getValue().blockedUntil - now));
      for (int i = 0; i < entries.size() && counters.size() > target; i++) {
        counters.remove(entries.get(i).getKey());
      }
    }
    log.debug("Authentication attempt tracking pruned to {} keys", counters.size());
  }

  private static String host(final AuthenticationToken token) {
    String host = token instanceof HostAuthenticationToken ? ((HostAuthenticationToken) token).getHost() : null;
    return host == null || host.isEmpty() ? NO_HOST : host;
  }

  private static boolean hasHost(final AuthenticationToken token) {
    return !NO_HOST.equals(host(token));
  }

  private static String accountKey(final AuthenticationToken token) {
    return "a\u0000" + token.getPrincipal().toString().toLowerCase(Locale.ROOT) + "\u0000" + host(token);
  }

  private static String sourceKey(final AuthenticationToken token) {
    return "s\u0000" + host(token);
  }
}
