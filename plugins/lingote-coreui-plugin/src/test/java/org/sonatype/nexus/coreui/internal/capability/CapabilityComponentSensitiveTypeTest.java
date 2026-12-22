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
package org.sonatype.nexus.coreui.internal.capability;

import java.util.Collections;

import org.sonatype.goodies.testsupport.TestSupport;
import org.sonatype.nexus.capability.Capability;
import org.sonatype.nexus.capability.CapabilityContext;
import org.sonatype.nexus.capability.CapabilityDescriptor;
import org.sonatype.nexus.capability.CapabilityDescriptorRegistry;
import org.sonatype.nexus.capability.CapabilityReference;
import org.sonatype.nexus.capability.CapabilityRegistry;

import org.apache.shiro.authz.AuthorizationException;
import org.apache.shiro.subject.Subject;
import org.apache.shiro.util.ThreadContext;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.Mock;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.sonatype.nexus.capability.CapabilityIdentity.capabilityIdentity;
import static org.sonatype.nexus.capability.CapabilityType.capabilityType;

/**
 * Regression: UI routes able to create/enable/update/disable security-sensitive capability types
 * (Default Role) require nexus:settings:update in addition to the capability permission.
 */
public class CapabilityComponentSensitiveTypeTest
    extends TestSupport
{
  private static final String SETTINGS_UPDATE = "nexus:settings:update";

  @Mock
  private CapabilityDescriptorRegistry descriptorRegistry;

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

  @Mock
  private CapabilityDescriptor descriptor;

  @Mock
  private Capability capability;

  private CapabilityComponent underTest;

  @Before
  public void setUp() {
    ThreadContext.bind(subject);
    doThrow(new AuthorizationException("denied")).when(subject).checkPermission(SETTINGS_UPDATE);

    when(descriptor.type()).thenReturn(capabilityType("webhook.global"));

    stub(defaultRoleRef, defaultRoleContext, "dr", "defaultrole");
    stub(ordinaryRef, ordinaryContext, "ok", "webhook.global");

    when(registry.add(any(), anyBoolean(), any(), any())).thenReturn(ordinaryRef);
    when(registry.update(any(), anyBoolean(), any(), any())).thenReturn(ordinaryRef);
    underTest = new CapabilityComponent(descriptorRegistry, registry);
  }

  private void stub(final CapabilityReference ref, final CapabilityContext ctx, final String id, final String type) {
    when(ref.context()).thenReturn(ctx);
    when(ref.capability()).thenReturn(capability);
    when(ctx.type()).thenReturn(capabilityType(type));
    when(ctx.id()).thenReturn(capabilityIdentity(id));
    when(ctx.descriptor()).thenReturn(descriptor);
    when(ctx.properties()).thenReturn(Collections.emptyMap());
    when(registry.get(capabilityIdentity(id))).thenReturn(ref);
  }

  @After
  public void tearDown() {
    ThreadContext.unbindSubject();
  }

  private static CapabilityXO xo(final String id, final String typeId) {
    CapabilityXO xo = new CapabilityXO();
    xo.setId(id);
    xo.setTypeId(typeId);
    xo.setEnabled(true);
    xo.setProperties(Collections.singletonMap("role", "nx-admin"));
    return xo;
  }

  @Test(expected = AuthorizationException.class)
  public void createDefaultRoleRequiresSettingsUpdate() {
    try {
      underTest.create(xo(null, "defaultrole"));
    }
    finally {
      verify(registry, never()).add(any(), anyBoolean(), any(), any());
    }
  }

  @Test(expected = AuthorizationException.class)
  public void updateDefaultRoleRequiresSettingsUpdate() {
    try {
      underTest.update(xo("dr", "webhook.global"));
    }
    finally {
      verify(registry, never()).update(any(), anyBoolean(), any(), any());
    }
  }

  @Test(expected = AuthorizationException.class)
  public void enableDefaultRoleRequiresSettingsUpdate() {
    try {
      underTest.enable("dr");
    }
    finally {
      verify(registry, never()).enable(any());
    }
  }

  @Test
  public void ordinaryCapabilityRoutesDoNotRequireSettingsUpdate() {
    underTest.create(xo(null, "webhook.global"));
    underTest.update(xo("ok", "webhook.global"));
    underTest.enable("ok");
    underTest.disable("ok");

    verify(registry).add(any(), anyBoolean(), any(), any());
    verify(registry).update(any(), anyBoolean(), any(), any());
    verify(registry).enable(capabilityIdentity("ok"));
    verify(registry).disable(capabilityIdentity("ok"));
    verify(subject, never()).checkPermission(anyString());
  }

  @Test
  public void disablingDefaultRoleDoesNotRequireSettingsUpdate() {
    underTest.disable("dr");

    verify(registry).disable(capabilityIdentity("dr"));
    verify(subject, never()).checkPermission(anyString());
  }

  @Test
  public void defaultRoleRoutesAllowedWithSettingsUpdate() {
    doNothingOnCheck();
    underTest.create(xo(null, "defaultrole"));
    underTest.update(xo("dr", "defaultrole"));
    underTest.enable("dr");

    verify(registry).add(any(), anyBoolean(), any(), any());
    verify(registry).enable(capabilityIdentity("dr"));
  }

  private void doNothingOnCheck() {
    org.mockito.Mockito.doNothing().when(subject).checkPermission(SETTINGS_UPDATE);
  }
}
