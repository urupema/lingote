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
package org.sonatype.nexus.internal.script;

import java.util.Map;

import org.sonatype.goodies.testsupport.TestSupport;
import org.sonatype.nexus.common.script.ScriptService;
import org.sonatype.nexus.scheduling.TaskConfiguration;

import org.junit.Test;
import org.mockito.Mock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class ScriptTaskTest
    extends TestSupport
{
  @Mock
  private ScriptService scriptService;

  private ScriptTask task(final boolean allowCreation) {
    ScriptTask task = new ScriptTask(scriptService, allowCreation);
    TaskConfiguration config = new TaskConfiguration();
    config.setId("id");
    config.setTypeId(ScriptTaskDescriptor.TYPE_ID);
    config.setString(ScriptTaskDescriptor.LANGUAGE, "groovy");
    config.setString(ScriptTaskDescriptor.SOURCE, "return 'ok'");
    task.configure(config);
    return task;
  }

  @Test
  public void executionIsRejectedWhenScriptingDisabled() throws Exception {
    try {
      task(false).call();
      fail("expected rejection");
    }
    catch (IllegalStateException e) {
      // expected
    }
    verify(scriptService, never()).eval(anyString(), anyString(), anyMap());
  }

  @Test
  public void executionRunsWhenScriptingEnabled() throws Exception {
    when(scriptService.eval(anyString(), anyString(), any(Map.class))).thenReturn("ok");
    assertEquals("ok", task(true).call());
  }
}
