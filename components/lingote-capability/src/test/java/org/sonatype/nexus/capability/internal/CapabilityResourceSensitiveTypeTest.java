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
package org.sonatype.nexus.capability.internal;

import java.util.Collections;

import org.sonatype.goodies.testsupport.TestSupport;
import org.sonatype.nexus.capability.CapabilityContext;
import org.sonatype.nexus.capability.CapabilityReference;
import org.sonatype.nexus.capability.CapabilityRegistry;
import org.sonatype.nexus.rest.ValidationErrorsException;

import org.apache.shiro.authz.AuthorizationException;
import org.apache.shiro.subject.Subject;
import org.apache.shiro.util.ThreadContext;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.Mock;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.sonatype.nexus.capability.CapabilityIdentity.capabilityIdentity;
import static org.sonatype.nexus.capability.CapabilityType.capabilityType;

/**
 * Regression: security-sensitive capability types require nexus:settings:update.
 */
public class CapabilityResourceSensitiveTypeTest
    extends TestSupport
{
  @Mock
  private CapabilityRegistry registry;

  @Mock
  private Subject subject;

  @Mock
  private CapabilityReference defaultRoleRef;

  @Mock
  private CapabilityContext defaultRoleContext;

  @Mock
  private CapabilityReference ordinaryRef;

  @Mock
  private CapabilityContext ordinaryContext;

  private CapabilityResource underTest;

  @Before
  public void setUp() {
    ThreadContext.bind(subject);
    doThrow(new AuthorizationException("denied")).when(subject).checkPermission("nexus:settings:update");

    when(defaultRoleRef.context()).thenReturn(defaultRoleContext);
    when(defaultRoleContext.type()).thenReturn(capabilityType("defaultrole"));
    when(defaultRoleContext.properties()).thenReturn(Collections.emptyMap());
    when(registry.get(capabilityIdentity("dr"))).thenReturn(defaultRoleRef);

    when(ordinaryRef.context()).thenReturn(ordinaryContext);
    when(ordinaryContext.type()).thenReturn(capabilityType("webhook.global"));
    when(ordinaryContext.properties()).thenReturn(Collections.emptyMap());
    when(ordinaryContext.id()).thenReturn(capabilityIdentity("ok"));
    when(registry.get(capabilityIdentity("ok"))).thenReturn(ordinaryRef);
    when(registry.add(any(), anyBoolean(), any(), anyMap())).thenReturn(ordinaryRef);

    underTest = new CapabilityResource(registry);
  }

  @After
  public void tearDown() {
    ThreadContext.unbindSubject();
  }

  private static CapabilityDTO dto(final String id, final String type, final boolean enabled) {
    CapabilityDTO dto = new CapabilityDTO();
    dto.setId(id);
    dto.setType(type);
    dto.setEnabled(enabled);
    dto.setProperties(Collections.emptyMap());
    return dto;
  }

  @Test(expected = AuthorizationException.class)
  public void createDefaultRoleRequiresSettingsUpdate() {
    try {
      underTest.create(dto(null, "defaultrole", true));
    }
    finally {
      verify(registry, never()).add(any(), anyBoolean(), any(), anyMap());
    }
  }

  @Test(expected = AuthorizationException.class)
  public void updateOrEnableDefaultRoleRequiresSettingsUpdate() {
    try {
      underTest.update("dr", dto("dr", "defaultrole", true));
    }
    finally {
      verify(registry, never()).update(any(), anyBoolean(), any(), anyMap());
    }
  }

  @Test(expected = ValidationErrorsException.class)
  public void updateViaMismatchedPathIdCannotTargetDefaultRole() {
    try {
      underTest.update("ok", dto("dr", "webhook.global", true));
    }
    finally {
      verify(registry, never()).update(any(), anyBoolean(), any(), anyMap());
    }
  }

  @Test
  public void ordinaryCapabilityCreateAndUpdateStillWork() {
    underTest.create(dto(null, "webhook.global", true));
    verify(registry).add(capabilityType("webhook.global"), true, null, Collections.emptyMap());

    underTest.update("ok", dto("ok", "webhook.global", false));
    verify(registry).update(capabilityIdentity("ok"), false, null, Collections.emptyMap());
    verify(subject, never()).checkPermission(anyString());
  }
}
