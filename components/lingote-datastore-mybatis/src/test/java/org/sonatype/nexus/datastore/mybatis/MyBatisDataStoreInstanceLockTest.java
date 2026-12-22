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

import java.nio.file.Files;
import java.sql.Connection;
import java.util.HashMap;
import java.util.Map;

import org.sonatype.goodies.testsupport.TestSupport;
import org.sonatype.nexus.common.app.ManagedLifecycleManager;
import org.sonatype.nexus.datastore.api.DataStoreConfiguration;

import org.junit.Test;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.junit.Assert.assertThrows;
import static org.junit.Assume.assumeTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * Datastore lifecycle contract for the single-instance lock: a second instance on the same PostgreSQL store fails
 * to start; H2 stores are not locked. PostgreSQL cases are opt-in via {@code -Dlingote.test.postgres.url}.
 */
public class MyBatisDataStoreInstanceLockTest
    extends TestSupport
{
  private static MyBatisDataStore store(final String name, final Map<String, String> attributes) {
    DataStoreConfiguration config = new DataStoreConfiguration();
    config.setName(name);
    config.setSource("test");
    config.setType("jdbc");
    config.setAttributes(attributes);
    MyBatisDataStore store = new MyBatisDataStore();
    store.setConfiguration(config);
    return store;
  }

  private static Map<String, String> postgres(final String schema) {
    String url = System.getProperty("lingote.test.postgres.url");
    assumeTrue("PostgreSQL URL not configured", url != null && !url.isEmpty());
    Map<String, String> attributes = new HashMap<>();
    attributes.put("jdbcUrl", url);
    attributes.put("username", System.getProperty("lingote.test.postgres.user"));
    attributes.put("password", System.getProperty("lingote.test.postgres.password"));
    attributes.put("schema", schema);
    return attributes;
  }

  @Test
  public void secondPostgresInstanceFailsToStartOnSameDatabaseSchemaEvenWithDifferentStoreNames() throws Exception {
    MyBatisDataStore first = store("lockstore", postgres("public"));
    MyBatisDataStore second = store("lockstore-alias", postgres("public"));
    first.start();
    try {
      Exception e = assertThrows(Exception.class, second::start);
      assertThat(rootMessage(e), containsString("already in use by another"));
      assertThat(second.isStarted(), is(false));
    }
    finally {
      first.stop();
    }
    second.start();
    second.stop();
  }

  @Test
  public void postgresStoreIsFencedWhenLockSessionIsLost() throws Exception {
    MyBatisDataStore first = store("fencestore", postgres("public"));
    first.start();
    try {
      try (Connection admin = first.openConnection()) {
        admin.createStatement().execute("SELECT pg_terminate_backend(l.pid) FROM pg_locks l WHERE"
            + " l.locktype = 'advisory' AND l.granted AND l.pid <> pg_backend_pid()");
      }
      first.checkInstanceLock();
      assertThrows(Exception.class, () -> first.openConnection().close());
      // a replacement instance can now take over
      MyBatisDataStore second = store("fencestore", postgres("public"));
      second.start();
      second.stop();
    }
    finally {
      first.stop();
    }
  }

  @Test
  public void failedStartReleasesLockSoStoreCanRestart() throws Exception {
    Map<String, String> broken = postgres("public");
    broken.put("connectionInitSql", "SELECT no_such_column_for_lock_test");
    MyBatisDataStore failed = store("retrystore", broken);
    assertThrows(Exception.class, failed::start);

    MyBatisDataStore healthy = store("retrystore", postgres("public"));
    healthy.start();
    healthy.stop();
  }

  @Test
  public void h2StoresAreNotLocked() throws Exception {
    Map<String, String> attributes = new HashMap<>();
    attributes.put("jdbcUrl", "jdbc:h2:" + Files.createTempDirectory("lock").resolve("db") + ";AUTO_SERVER=TRUE");
    MyBatisDataStore first = store("h2store", attributes);
    MyBatisDataStore second = store("h2store", attributes);
    first.start();
    second.start();
    second.stop();
    first.stop();
  }

  @Test
  public void losingLockRequestsProcessShutdownAfterFencingThePool() throws Exception {
    MyBatisDataStore underTest = new MyBatisDataStore();
    ManagedLifecycleManager lifecycleManager = mock(ManagedLifecycleManager.class);
    underTest.setManagedLifecycleManager(lifecycleManager);

    underTest.fenceAfterLockLoss();

    verify(lifecycleManager).shutdownWithExitCode(1);
  }

  private static String rootMessage(final Throwable e) {
    Throwable t = e;
    while (t.getCause() != null) {
      t = t.getCause();
    }
    return t.getMessage();
  }

  @Test
  public void instanceLockWaitDefaultsToFailFastAndIsExplicitlyConfigurable() {
    String key = MyBatisDataStore.INSTANCE_LOCK_WAIT_PROPERTY;
    try {
      System.clearProperty(key);
      org.junit.Assert.assertEquals(0L, MyBatisDataStore.instanceLockWaitMillis());
      System.setProperty(key, "30");
      org.junit.Assert.assertEquals(30_000L, MyBatisDataStore.instanceLockWaitMillis());
      System.setProperty(key, "-1");
      org.junit.Assert.assertThrows(IllegalArgumentException.class, MyBatisDataStore::instanceLockWaitMillis);
    }
    finally {
      System.clearProperty(key);
    }
  }
}
