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
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;
import java.util.stream.Collectors;

import javax.inject.Inject;
import javax.inject.Named;
import javax.inject.Singleton;
import javax.ws.rs.Consumes;
import javax.ws.rs.DELETE;
import javax.ws.rs.GET;
import javax.ws.rs.POST;
import javax.ws.rs.PUT;
import javax.ws.rs.Path;
import javax.ws.rs.PathParam;
import javax.ws.rs.Produces;

import org.sonatype.nexus.capability.Capability;
import org.sonatype.nexus.capability.CapabilityDescriptor;
import org.sonatype.nexus.capability.CapabilityIdentity;
import org.sonatype.nexus.capability.CapabilityReference;
import org.sonatype.nexus.capability.CapabilityRegistry;
import org.sonatype.nexus.capability.CapabilitySecrets;
import org.sonatype.nexus.common.app.FeatureFlag;
import org.sonatype.nexus.rest.Resource;
import org.sonatype.nexus.rest.ValidationErrorsException;

import com.google.common.collect.ImmutableSet;
import org.apache.shiro.SecurityUtils;
import org.apache.shiro.authz.annotation.RequiresPermissions;

import static com.google.common.base.Preconditions.checkNotNull;
import static javax.ws.rs.core.MediaType.APPLICATION_JSON;
import static org.sonatype.nexus.capability.CapabilityIdentity.capabilityIdentity;
import static org.sonatype.nexus.capability.CapabilityType.capabilityType;

/**
 * A REST resource for capabilities.
 *
 * Note this is not fully tested as it is currently used for HA tests.
 */
@FeatureFlag(name = "nexus.internal.ha.tests")
@Named
@Singleton
@Path(CapabilityResource.RESOURCE_URI)
@Produces(APPLICATION_JSON)
@Consumes(APPLICATION_JSON)
public class CapabilityResource implements Resource
{
  static final String PASSWORD_PLACEHOLDER = "#~NXRM~PLACEHOLDER~PASSWORD~#";

  static final String RESOURCE_URI = "internal/capabilities";

  static final String SENSITIVE_TYPE_PERMISSION = "nexus:settings:update";

  /**
   * Capability types able to change security configuration (e.g. grant roles); managing them requires
   * {@link #SENSITIVE_TYPE_PERMISSION} in addition to the capability permission.
   */
  static final Set<String> SENSITIVE_TYPES = ImmutableSet.of("defaultrole");

  private final CapabilityRegistry registry;

  @Inject
  public CapabilityResource(final CapabilityRegistry registry) {
    this.registry = checkNotNull(registry);
  }

  @GET
  @RequiresPermissions("nexus:capabilities:read")
  public Collection<CapabilityDTO> list() {
    return registry.getAll().stream()
        .map(CapabilityDTO::new)
        .collect(Collectors.toList());
  }

  /**
   * Important This path should avoid triggering a potential database load of the configurations.
   *
   * This is intended for use by HA tests to validate event propagation between nodes.
   */
  @GET
  @Path("active")
  @RequiresPermissions("nexus:capabilities:read")
  public Collection<CapabilityDTO> listActive() {
    return registry.getAll().stream()
        .map(CapabilityDTO::new)
        .collect(Collectors.toList());
  }

  @POST
  @RequiresPermissions("nexus:capabilities:create")
  public CapabilityDTO create(final CapabilityDTO capability) {
    checkSensitiveType(capability.getType());
    return new CapabilityDTO(registry.add(
            capabilityType(capability.getType()),
            capability.isEnabled(),
            capability.getNotes(),
            capability.getProperties()
        ));
  }

  @PUT
  @Path("{capabilityId}")
  @RequiresPermissions("nexus:capabilities:update")
  public void update(@PathParam("capabilityId") final String capabilityId, final CapabilityDTO capabilityDto) {
    if (capabilityDto.getId() != null && !capabilityId.equals(capabilityDto.getId())) {
      throw new ValidationErrorsException("id", "Capability id in body does not match path");
    }
    CapabilityReference reference = registry.get(CapabilityIdentity.capabilityIdentity(capabilityId));
    checkSensitiveType(reference);
    registry.update(
        capabilityIdentity(capabilityId),
        capabilityDto.isEnabled(),
        capabilityDto.getNotes(),
        CapabilitySecrets.restore(capabilityDto.getProperties(), reference.context().properties(),
            PASSWORD_PLACEHOLDER::equals, reference.capability(), reference.context().descriptor())
    );
  }

  @DELETE
  @Path("{capabilityId}")
  @RequiresPermissions("nexus:capabilities:delete")
  public void delete(@PathParam("capabilityId") final String capabilityId) {
    registry.remove(capabilityIdentity(capabilityId));
  }

  private static void checkSensitiveType(final CapabilityReference reference) {
    if (reference != null) {
      checkSensitiveType(reference.context().type().toString());
    }
  }

  private static void checkSensitiveType(final String type) {
    if (type != null && SENSITIVE_TYPES.contains(type)) {
      SecurityUtils.getSubject().checkPermission(SENSITIVE_TYPE_PERMISSION);
    }
  }

  static Map<String, String> filterProperties(final Map<String, String> properties, final CapabilityReference reference) {
    Capability capability = reference.capability();
    CapabilityDescriptor descriptor = reference.context().descriptor();
    return properties.entrySet().stream()
        .collect(Collectors.toMap(Entry::getKey, entry -> {
          if (CapabilitySecrets.isSecret(entry.getKey(), capability, descriptor)) {
            if ("PKI".equals(properties.get("authenticationType"))) {
              return "";
            }
            else {
              return PASSWORD_PLACEHOLDER;
            }
          }
          return entry.getValue();
        }));
  }
}
