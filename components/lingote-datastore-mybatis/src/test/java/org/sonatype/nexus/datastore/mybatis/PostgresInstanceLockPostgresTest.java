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
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.concurrent.atomic.AtomicInteger;

import org.sonatype.goodies.testsupport.TestSupport;

import org.junit.Before;
import org.junit.Test;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.junit.Assert.assertThrows;
import static org.junit.Assume.assumeTrue;

/**
 * Exercises the lock against a real PostgreSQL. Opt-in: set {@code -Dlingote.test.postgres.url=jdbc:postgresql://...}
 * (with {@code lingote.test.postgres.user} / {@code lingote.test.postgres.password}); skipped otherwise.
 */
public class PostgresInstanceLockPostgresTest
    extends TestSupport
{
  private String url;

  @Before
  public void setUp() {
    url = System.getProperty("lingote.test.postgres.url");
    assumeTrue("PostgreSQL URL not configured", url != null && !url.isEmpty());
  }

  private Connection connect() throws SQLException {
    return DriverManager.getConnection(url, System.getProperty("lingote.test.postgres.user"),
        System.getProperty("lingote.test.postgres.password"));
  }

  @Test
  public void secondInstanceIsRefusedUntilFirstReleases() throws Exception {
    PostgresInstanceLock first = new PostgresInstanceLock(this::connect, "it-store", () -> { });
    PostgresInstanceLock second = new PostgresInstanceLock(this::connect, "it-store", () -> { });
    first.acquire();
    try {
      IllegalStateException e = assertThrows(IllegalStateException.class, second::acquire);
      assertThat(e.getMessage(), containsString("already in use by another"));
    }
    finally {
      first.release();
    }
    second.acquire();
    second.release();
  }

  @Test
  public void lockIsReleasedAndHolderFencedWhenSessionIsKilled() throws Exception {
    AtomicInteger lost = new AtomicInteger();
    PostgresInstanceLock first = new PostgresInstanceLock(this::connect, "it-kill", lost::incrementAndGet);
    first.acquire();

    try (Connection admin = connect(); Statement s = admin.createStatement()) {
      // simulate network loss/DBA kill of the holder session
      s.execute("SELECT pg_terminate_backend(l.pid) FROM pg_locks l WHERE l.locktype = 'advisory' "
          + "AND l.granted AND l.pid <> pg_backend_pid()");
    }

    first.check();
    assertThat(first.isHeld(), is(false));
    assertThat(lost.get(), is(1));

    PostgresInstanceLock second = new PostgresInstanceLock(this::connect, "it-kill", () -> { });
    second.acquire();
    second.release();
  }
}
