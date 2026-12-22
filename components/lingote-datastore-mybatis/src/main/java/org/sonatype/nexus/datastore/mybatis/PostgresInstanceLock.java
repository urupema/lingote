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
package org.sonatype.nexus.datastore.mybatis;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLRecoverableException;
import java.sql.SQLTransientConnectionException;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import javax.annotation.Nullable;

import org.sonatype.nexus.datastore.DataStoreInUseException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import static com.google.common.base.Preconditions.checkArgument;
import static com.google.common.base.Preconditions.checkNotNull;

/**
 * Single-active-instance guard for a PostgreSQL datastore.
 *
 * Holds a session-level advisory lock on a dedicated connection (outside the pool) for as long as the datastore is
 * started. A second instance pointing at the same database/store is refused before any service can write state.
 * PostgreSQL releases the lock when the holder session ends. Detection of a dead session during a network partition
 * depends on PostgreSQL server-side TCP keepalive settings. The holder periodically verifies its session still owns
 * the lock and, if not, invokes {@code onLost} exactly once so the datastore can fence itself.
 *
 * An optional bounded wait ({@code waitMillis}, default 0 = fail fast) lets a passive standby block in the STORAGE
 * phase until the active holder goes away. This is active/passive takeover, never active/active.
 *
 * Limit: detection is periodic ({@link #CHECK_INTERVAL_SECONDS}); this is single-writer protection, not HA.
 */
public class PostgresInstanceLock
{
  @FunctionalInterface
  public interface Connector
  {
    Connection connect() throws SQLException;
  }

  static final String KEY_PREFIX = "lingote-datastore:";

  static final int CHECK_INTERVAL_SECONDS = 5;

  static final long DEFAULT_RETRY_MILLIS = 1_000;

  private static final int VALIDATION_TIMEOUT_SECONDS = 3;

  private static final String TRY_LOCK_SQL = "SELECT pg_try_advisory_lock(hashtext(?))";

  private static final String STILL_HELD_SQL = "SELECT EXISTS (SELECT 1 FROM pg_locks WHERE locktype = 'advisory'"
      + " AND granted AND pid = pg_backend_pid())";

  private static final Logger log = LoggerFactory.getLogger(PostgresInstanceLock.class);

  private final Connector connector;

  private final String storeKey;

  private final Runnable onLost;

  @Nullable
  private Connection connection;

  @Nullable
  private ScheduledExecutorService checker;

  private final long waitMillis;

  private final long retryMillis;

  private final BooleanSupplier shutdownRequested;

  public PostgresInstanceLock(final Connector connector, final String storeKey, final Runnable onLost) {
    this(connector, storeKey, onLost, 0, DEFAULT_RETRY_MILLIS);
  }

  public PostgresInstanceLock(
      final Connector connector,
      final String storeKey,
      final Runnable onLost,
      final long waitMillis,
      final long retryMillis)
  {
    this(connector, storeKey, onLost, waitMillis, retryMillis, () -> false);
  }

  public PostgresInstanceLock(
      final Connector connector,
      final String storeKey,
      final Runnable onLost,
      final long waitMillis,
      final long retryMillis,
      final BooleanSupplier shutdownRequested)
  {
    checkArgument(waitMillis >= 0, "waitMillis must be >= 0");
    checkArgument(retryMillis > 0, "retryMillis must be > 0");
    this.waitMillis = waitMillis;
    this.retryMillis = retryMillis;
    this.shutdownRequested = checkNotNull(shutdownRequested);
    this.connector = checkNotNull(connector);
    this.storeKey = checkNotNull(storeKey);
    this.onLost = checkNotNull(onLost);
  }

  public static boolean appliesTo(@Nullable final String jdbcUrl) {
    return jdbcUrl != null && jdbcUrl.startsWith("jdbc:postgresql");
  }

  /**
 * Acquires the lock or fails with a clear {@link DataStoreInUseException} when another instance holds it.
   *
   * With a positive wait this instance acts as a passive standby: it retries {@code pg_try_advisory_lock} every
   * {@code retryMillis} until the holder's session ends or the wait expires. The caller (STORAGE phase) stays blocked
   * meanwhile, so no service of this instance starts or writes while it waits. Interruption aborts the wait.
   */
  public synchronized void acquire() throws SQLException {
    long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(waitMillis);
    boolean logged = false;
    SQLException lastConnectionError = null;
    while (true) {
      if (shutdownRequested.getAsBoolean()) {
        throw new DataStoreInUseException("Startup canceled while waiting for datastore '" + storeKey + "'.");
      }
      try {
        if (tryAcquireOnce()) {
          break;
        }
      }
      catch (SQLException e) {
        if (waitMillis == 0 || !isRetryableConnectionFailure(e)) {
          throw e;
        }
        lastConnectionError = e;
      }
      long remainingMillis = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime());
      if (remainingMillis <= 0) {
        DataStoreInUseException expired = new DataStoreInUseException(inUseMessage()
            + " Gave up after waiting " + waitMillis + " ms for it to be released.");
        if (lastConnectionError != null) {
          expired.initCause(lastConnectionError);
        }
        throw expired;
      }
      if (!logged) {
        log.info("Datastore {} is in use by another instance; waiting up to {} ms as passive standby", storeKey,
            waitMillis);
        logged = true;
      }
      try {
        Thread.sleep(Math.min(retryMillis, remainingMillis));
      }
      catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        throw new DataStoreInUseException("Interrupted while waiting for datastore '" + storeKey
            + "' to be released by another Lingote instance.");
      }
    }
    log.info("Acquired single-instance lock for datastore {}", storeKey);
  }

  private static boolean isRetryableConnectionFailure(final SQLException e) {
    String sqlState = e.getSQLState();
    return e instanceof SQLTransientConnectionException || e instanceof SQLRecoverableException
        || (sqlState != null && (sqlState.startsWith("08") || "57P01".equals(sqlState)
        || "57P02".equals(sqlState) || "57P03".equals(sqlState)));
  }

  private boolean tryAcquireOnce() throws SQLException {
    Connection candidate = connector.connect();
    boolean locked = false;
    try (PreparedStatement statement = candidate.prepareStatement(TRY_LOCK_SQL)) {
      statement.setString(1, KEY_PREFIX + storeKey);
      try (ResultSet result = statement.executeQuery()) {
        locked = result.next() && result.getBoolean(1);
      }
    }
    finally {
      if (!locked) {
        closeQuietly(candidate);
      }
    }
    if (locked) {
      connection = candidate;
    }
    return locked;
  }

  private String inUseMessage() {
    return "Datastore '" + storeKey + "' is already in use by another Lingote instance"
        + " (PostgreSQL advisory lock '" + KEY_PREFIX + storeKey + "' is held). Only one active instance may share"
        + " a datastore; stop the other instance or point this one at a different database/schema.";
  }

  /**
   * Starts the periodic background verification of the held lock.
   */
  public synchronized void startMonitoring() {
    if (connection != null && checker == null) {
      checker = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread thread = new Thread(r, "datastore-instance-lock-" + storeKey);
        thread.setDaemon(true);
        return thread;
      });
      checker.scheduleWithFixedDelay(this::check, CHECK_INTERVAL_SECONDS, CHECK_INTERVAL_SECONDS, TimeUnit.SECONDS);
    }
  }

  public synchronized boolean isHeld() {
    return connection != null;
  }

  /**
   * Verifies the lock is still owned by this session; on loss closes the connection and fences once.
   */
  public void check() {
    synchronized (this) {
      if (connection == null || stillHeld(connection)) {
        return;
      }
      closeQuietly(connection);
      connection = null;
    }
    log.error("Lost single-instance lock for datastore {}; fencing this instance from the database", storeKey);
    try {
      onLost.run();
    }
    catch (RuntimeException e) {
      log.error("Failed to fence datastore {} after lock loss", storeKey, e);
    }
  }

  public void release() {
    ScheduledExecutorService toStop;
    synchronized (this) {
      toStop = checker;
      checker = null;
      if (connection != null) {
        // closing the session releases the session-level advisory lock
        closeQuietly(connection);
        connection = null;
      }
    }
    if (toStop != null) {
      toStop.shutdownNow();
    }
  }

  private static boolean stillHeld(final Connection connection) {
    try {
      if (!connection.isValid(VALIDATION_TIMEOUT_SECONDS)) {
        return false;
      }
      try (PreparedStatement statement = connection.prepareStatement(STILL_HELD_SQL)) {
        statement.setQueryTimeout(VALIDATION_TIMEOUT_SECONDS);
        try (ResultSet result = statement.executeQuery()) {
          return result.next() && result.getBoolean(1);
        }
      }
    }
    catch (SQLException e) {
      log.debug("Lock verification failed", e);
      return false;
    }
  }

  private static void closeQuietly(final Connection connection) {
    try {
      connection.close();
    }
    catch (SQLException e) {
      log.debug("Failed to close lock connection", e);
    }
  }
}
