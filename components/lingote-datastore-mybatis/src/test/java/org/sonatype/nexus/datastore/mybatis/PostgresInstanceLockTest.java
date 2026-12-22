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
import java.sql.SQLTransientConnectionException;
import java.util.concurrent.atomic.AtomicInteger;

import org.sonatype.goodies.testsupport.TestSupport;
import org.sonatype.nexus.datastore.DataStoreInUseException;

import org.junit.Before;
import org.junit.Test;
import org.mockito.Mock;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.junit.Assert.assertThrows;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Contract of the single-active-instance PostgreSQL lock, using a mocked dedicated connection.
 */
public class PostgresInstanceLockTest
    extends TestSupport
{
  @Mock
  private Connection connection;

  @Mock
  private PreparedStatement statement;

  @Mock
  private ResultSet resultSet;

  private final AtomicInteger lostCount = new AtomicInteger();

  private PostgresInstanceLock lock;

  @Before
  public void setUp() throws SQLException {
    when(connection.prepareStatement(anyString())).thenReturn(statement);
    when(statement.executeQuery()).thenReturn(resultSet);
    when(resultSet.next()).thenReturn(true);
    lock = new PostgresInstanceLock(() -> connection, "nexus:public", lostCount::incrementAndGet);
  }

  @Test
  public void acquiresLockOnDedicatedConnection() throws SQLException {
    when(resultSet.getBoolean(1)).thenReturn(true);

    lock.acquire();

    assertThat(lock.isHeld(), is(true));
    verify(statement).setString(1, "lingote-datastore:nexus:public");
    verify(connection, never()).close();
  }

  @Test
  public void refusesClearlyWhenAnotherInstanceHoldsLock() throws SQLException {
    when(resultSet.getBoolean(1)).thenReturn(false);

    DataStoreInUseException e = assertThrows(DataStoreInUseException.class, lock::acquire);

    assertThat(e.getMessage(), containsString("already in use by another"));
    assertThat(e.getMessage(), containsString("nexus:public"));
    assertThat(lock.isHeld(), is(false));
    verify(connection).close();
  }

  @Test
  public void fencesOnceWhenLockConnectionIsLost() throws SQLException {
    when(resultSet.getBoolean(1)).thenReturn(true);
    lock.acquire();
    when(connection.isValid(anyInt())).thenReturn(false);

    lock.check();
    lock.check();

    assertThat(lock.isHeld(), is(false));
    assertThat(lostCount.get(), is(1));
    verify(connection).close();
  }

  @Test
  public void fencesWhenLockIsNoLongerGrantedToSession() throws SQLException {
    when(resultSet.getBoolean(1)).thenReturn(true, false);
    when(connection.isValid(anyInt())).thenReturn(true);
    lock.acquire();

    lock.check();

    assertThat(lock.isHeld(), is(false));
    assertThat(lostCount.get(), is(1));
    verify(statement).setQueryTimeout(3);
  }

  @Test
  public void keepsLockWhileConnectionHealthy() throws SQLException {
    when(resultSet.getBoolean(1)).thenReturn(true);
    when(connection.isValid(anyInt())).thenReturn(true);
    lock.acquire();

    lock.check();

    assertThat(lock.isHeld(), is(true));
    assertThat(lostCount.get(), is(0));
  }

  @Test
  public void releaseClosesConnectionWithoutFencing() throws SQLException {
    when(resultSet.getBoolean(1)).thenReturn(true);
    lock.acquire();

    lock.release();

    assertThat(lock.isHeld(), is(false));
    assertThat(lostCount.get(), is(0));
    verify(connection).close();
  }

  @Test
  public void defaultWaitIsZeroSoBusyLockFailsOnFirstAttempt() throws SQLException {
    AtomicInteger connects = new AtomicInteger();
    when(resultSet.getBoolean(1)).thenReturn(false, true);
    PostgresInstanceLock failFast = new PostgresInstanceLock(() -> {
      connects.incrementAndGet();
      return connection;
    }, "nexus:public", lostCount::incrementAndGet);

    assertThrows(DataStoreInUseException.class, failFast::acquire);

    assertThat(connects.get(), is(1));
  }

  @Test
  public void passiveStandbyAcquiresWhenHolderReleasesWithinWait() throws SQLException {
    AtomicInteger connects = new AtomicInteger();
    when(resultSet.getBoolean(1)).thenReturn(false, false, true);
    PostgresInstanceLock standby = new PostgresInstanceLock(() -> {
      connects.incrementAndGet();
      return connection;
    }, "nexus:public", lostCount::incrementAndGet, 5_000, 10);

    standby.acquire();

    assertThat(standby.isHeld(), is(true));
    assertThat(connects.get(), is(3));
  }

  @Test
  public void waitExpiresWithClearMessage() throws SQLException {
    when(resultSet.getBoolean(1)).thenReturn(false);
    PostgresInstanceLock standby =
        new PostgresInstanceLock(() -> connection, "nexus:public", lostCount::incrementAndGet, 50, 10);

    DataStoreInUseException e = assertThrows(DataStoreInUseException.class, standby::acquire);

    assertThat(e.getMessage(), containsString("already in use by another"));
    assertThat(e.getMessage(), containsString("after waiting 50 ms"));
    assertThat(standby.isHeld(), is(false));
  }

  @Test
  public void waitIsInterruptibleAndKeepsInterruptFlag() throws SQLException {
    when(resultSet.getBoolean(1)).thenReturn(false);
    PostgresInstanceLock standby =
        new PostgresInstanceLock(() -> connection, "nexus:public", lostCount::incrementAndGet, 60_000, 30_000);

    Thread.currentThread().interrupt();
    try {
      DataStoreInUseException e = assertThrows(DataStoreInUseException.class, standby::acquire);
      assertThat(e.getMessage(), containsString("Interrupted"));
      assertThat(Thread.currentThread().isInterrupted(), is(true));
      assertThat(standby.isHeld(), is(false));
    }
    finally {
      Thread.interrupted();
    }
  }

  @Test
  public void passiveStandbyRetriesTransientPostgresConnectionFailures() throws SQLException {
    AtomicInteger connects = new AtomicInteger();
    when(resultSet.getBoolean(1)).thenReturn(true);
    PostgresInstanceLock standby = new PostgresInstanceLock(() -> {
      if (connects.incrementAndGet() == 1) {
        throw new SQLTransientConnectionException("database restarting", "08001");
      }
      return connection;
    }, "nexus:public", lostCount::incrementAndGet, 500, 1);

    standby.acquire();

    assertThat(standby.isHeld(), is(true));
    assertThat(connects.get(), is(2));
  }

  @Test
  public void passiveStandbyAbortsWhenLifecycleShutdownBegins() throws SQLException {
    AtomicInteger connects = new AtomicInteger();
    PostgresInstanceLock standby = new PostgresInstanceLock(() -> {
      connects.incrementAndGet();
      return connection;
    }, "nexus:public", lostCount::incrementAndGet, 60_000, 10, () -> true);

    DataStoreInUseException e = assertThrows(DataStoreInUseException.class, standby::acquire);

    assertThat(e.getMessage(), containsString("Startup canceled"));
    assertThat(connects.get(), is(0));
  }

  @Test
  public void rejectsNegativeWait() {
    assertThrows(IllegalArgumentException.class,
        () -> new PostgresInstanceLock(() -> connection, "k", () -> { }, -1, 10));
  }

  @Test
  public void appliesOnlyToPostgresUrls() {
    assertThat(PostgresInstanceLock.appliesTo("jdbc:postgresql://db/nexus"), is(true));
    assertThat(PostgresInstanceLock.appliesTo("jdbc:h2:file:/tmp/nexus"), is(false));
  }
}
