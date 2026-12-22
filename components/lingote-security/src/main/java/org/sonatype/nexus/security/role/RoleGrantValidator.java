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
package org.sonatype.nexus.security.role;

import java.util.HashSet;
import java.util.Set;

import javax.annotation.Nullable;

import org.sonatype.nexus.security.authz.AuthorizationManager;
import org.sonatype.nexus.security.privilege.NoSuchPrivilegeException;
import org.sonatype.nexus.security.privilege.Privilege;

import org.apache.shiro.authz.Permission;
import org.apache.shiro.authz.UnauthorizedException;
import org.apache.shiro.subject.Subject;

/**
 * Prevents privilege escalation through role management: a caller may only add privileges, directly or through
 * contained roles, whose permissions the caller already holds. Grants already present on an updated role are not
 * re-checked, so editing a role does not require holding everything it already grants.
 *
 * Addresses CVE-2026-97712.
 */
public final class RoleGrantValidator
{
  private RoleGrantValidator() {
  }

  public static void validate(
      final AuthorizationManager authorizationManager,
      final Subject subject,
      final Role requested,
      @Nullable final Role existing) throws NoSuchRoleException, NoSuchPrivilegeException
  {
    Set<String> roles = added(requested.getRoles(), existing == null ? null : existing.getRoles());
    Set<String> privileges = added(requested.getPrivileges(), existing == null ? null : existing.getPrivileges());

    Set<String> visitedRoles = new HashSet<>();
    if (existing != null) {
      visitedRoles.add(existing.getRoleId());
    }
    for (String roleId : roles) {
      collectPrivileges(authorizationManager, roleId, visitedRoles, privileges);
    }

    for (String privilegeId : privileges) {
      Privilege privilege = authorizationManager.getPrivilege(privilegeId);
      if (privilege == null) {
        throw new NoSuchPrivilegeException(privilegeId);
      }
      Permission permission = privilege.getPermission();
      if (permission == null || !subject.isPermitted(permission)) {
        throw new UnauthorizedException("Not permitted to grant privilege '" + privilegeId + "'");
      }
    }
  }

  private static Set<String> added(@Nullable final Set<String> requested, @Nullable final Set<String> current) {
    Set<String> result = requested == null ? new HashSet<>() : new HashSet<>(requested);
    if (current != null) {
      result.removeAll(current);
    }
    return result;
  }

  private static void collectPrivileges(
      final AuthorizationManager authorizationManager,
      final String roleId,
      final Set<String> visited,
      final Set<String> privileges) throws NoSuchRoleException
  {
    if (!visited.add(roleId)) {
      return;
    }
    Role role = authorizationManager.getRole(roleId);
    if (role == null) {
      throw new NoSuchRoleException(roleId);
    }
    if (role.getPrivileges() != null) {
      privileges.addAll(role.getPrivileges());
    }
    if (role.getRoles() != null) {
      for (String child : role.getRoles()) {
        collectPrivileges(authorizationManager, child, visited, privileges);
      }
    }
  }
}
