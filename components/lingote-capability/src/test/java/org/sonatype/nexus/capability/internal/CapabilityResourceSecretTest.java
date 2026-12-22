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

import java.util.Collection;
import java.util.List;
import java.util.Map;

import org.sonatype.goodies.testsupport.TestSupport;
import org.sonatype.nexus.capability.Capability;
import org.sonatype.nexus.capability.CapabilityContext;
import org.sonatype.nexus.capability.CapabilityDescriptor;
import org.sonatype.nexus.capability.CapabilityReference;
import org.sonatype.nexus.capability.CapabilityRegistry;
import org.sonatype.nexus.formfields.PasswordFormField;
import org.sonatype.nexus.rest.ValidationErrorsException;

import com.google.common.collect.ImmutableMap;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.junit.Assert.fail;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.sonatype.nexus.capability.CapabilityIdentity.capabilityIdentity;
import static org.sonatype.nexus.capability.CapabilityType.capabilityType;

/**
 * Regression for CVE-2026-77123: capability read API must not disclose webhook shared secrets.
 */
public class CapabilityResourceSecretTest
    extends TestSupport
{
  private static final String SECRET = "s3cr3t-shared-key";

  @Mock
  private CapabilityRegistry registry;

  @Mock
  private CapabilityReference reference;

  @Mock
  private CapabilityContext context;

  @Mock
  private CapabilityDescriptor descriptor;

  @Mock
  private Capability capability;

  private CapabilityResource underTest;

  @Before
  public void setUp() {
    when(reference.context()).thenReturn(context);
    when(reference.capability()).thenReturn(capability);
    when(context.id()).thenReturn(capabilityIdentity("hook"));
    when(context.type()).thenReturn(capabilityType("webhook.global"));
    when(context.descriptor()).thenReturn(descriptor);
    when(context.properties()).thenReturn(ImmutableMap.of("url", "https://hook", "secret", SECRET));
    when(descriptor.formFields()).thenReturn(List.of(new PasswordFormField("secret")));
    when(registry.getAll()).thenReturn((Collection) List.of(reference));
    when(registry.get(capabilityIdentity("hook"))).thenReturn(reference);
    underTest = new CapabilityResource(registry);
  }

  @Test
  public void readSurfacesMaskSecretDeclaredAsPasswordField() {
    for (Collection<CapabilityDTO> dtos : List.of(underTest.list(), underTest.listActive())) {
      Map<String, String> properties = dtos.iterator().next().getProperties();
      assertThat(properties.get("url"), is("https://hook"));
      assertThat(properties.get("secret"), not(SECRET));
      assertThat(properties.get("secret"), is(CapabilityResource.PASSWORD_PLACEHOLDER));
    }
  }

  @Test
  public void updateWithMaskedOrOmittedSecretRetainsStoredSecret() {
    underTest.update("hook", dto(ImmutableMap.of("url", "https://new", "secret", CapabilityResource.PASSWORD_PLACEHOLDER)));
    underTest.update("hook", dto(ImmutableMap.of("url", "https://new")));

    ArgumentCaptor<Map<String, String>> saved = ArgumentCaptor.forClass(Map.class);
    verify(registry, times(2)).update(any(), anyBoolean(), any(), saved.capture());
    for (Map<String, String> properties : saved.getAllValues()) {
      assertThat(properties.get("url"), is("https://new"));
      assertThat(properties.get("secret"), is(SECRET));
    }
  }

  @Test
  public void updateWithNewSecretReplacesStoredSecret() {
    underTest.update("hook", dto(ImmutableMap.of("url", "https://hook", "secret", "rotated")));

    ArgumentCaptor<Map<String, String>> saved = ArgumentCaptor.forClass(Map.class);
    verify(registry).update(any(), anyBoolean(), any(), saved.capture());
    assertThat(saved.getValue().get("secret"), is("rotated"));
  }

  @Test
  public void updateRejectsBodyIdMismatchWithoutMutation() {
    CapabilityDTO other = dto(ImmutableMap.of("url", "https://evil", "secret", CapabilityResource.PASSWORD_PLACEHOLDER));
    other.setId("other");
    try {
      underTest.update("hook", other);
      fail("expected ValidationErrorsException");
    }
    catch (ValidationErrorsException expected) {
      // expected
    }
    verify(registry, never()).update(any(), anyBoolean(), any(), any());
  }

  @Test
  public void updateTargetsPathIdentity() {
    underTest.update("hook", dto(ImmutableMap.of("url", "https://new")));
    verify(registry).update(eq(capabilityIdentity("hook")), anyBoolean(), any(), any());
  }

  private static CapabilityDTO dto(final Map<String, String> properties) {
    CapabilityDTO dto = new CapabilityDTO();
    dto.setId("hook");
    dto.setType("webhook.global");
    dto.setEnabled(true);
    dto.setProperties(properties);
    return dto;
  }
}
