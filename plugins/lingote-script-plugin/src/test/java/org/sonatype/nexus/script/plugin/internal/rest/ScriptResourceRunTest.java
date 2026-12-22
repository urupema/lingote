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
package org.sonatype.nexus.script.plugin.internal.rest;

import java.util.Map;

import javax.ws.rs.WebApplicationException;

import org.sonatype.goodies.testsupport.TestSupport;
import org.sonatype.nexus.common.event.EventManager;
import org.sonatype.nexus.common.script.ScriptService;
import org.sonatype.nexus.script.Script;
import org.sonatype.nexus.script.ScriptManager;
import org.sonatype.nexus.security.SecurityHelper;

import org.junit.Before;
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

public class ScriptResourceRunTest
    extends TestSupport
{
  @Mock
  private ScriptManager scriptManager;

  @Mock
  private SecurityHelper securityHelper;

  @Mock
  private ScriptService scriptService;

  @Mock
  private EventManager eventManager;

  @Mock
  private Script script;

  private ScriptResource underTest;

  @Before
  public void setUp() {
    when(script.getName()).thenReturn("s");
    when(script.getType()).thenReturn("groovy");
    when(script.getContent()).thenReturn("return 'ok'");
    when(scriptManager.get("s")).thenReturn(script);
    underTest = new ScriptResource(scriptManager, securityHelper, scriptService, eventManager);
  }

  @Test
  public void runIsRejectedWhenScriptingDisabled() throws Exception {
    when(scriptManager.isEnabled()).thenReturn(false);
    try {
      underTest.run("s", null);
      fail("expected rejection");
    }
    catch (WebApplicationException e) {
      assertEquals(410, e.getResponse().getStatus());
    }
    verify(scriptService, never()).eval(anyString(), anyString(), anyMap());
    verify(eventManager, never()).post(any());
  }

  @Test
  public void runExecutesWhenScriptingEnabled() throws Exception {
    when(scriptManager.isEnabled()).thenReturn(true);
    when(scriptService.eval(anyString(), anyString(), any(Map.class))).thenReturn("ok");
    assertEquals("ok", underTest.run("s", null).getResult());
  }
}
