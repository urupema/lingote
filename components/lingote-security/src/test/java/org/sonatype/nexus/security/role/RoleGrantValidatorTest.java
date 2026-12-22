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

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

import org.sonatype.goodies.testsupport.TestSupport;
import org.sonatype.nexus.security.authz.AuthorizationManager;
import org.sonatype.nexus.security.privilege.Privilege;

import org.apache.shiro.authz.Permission;
import org.apache.shiro.authz.UnauthorizedException;
import org.apache.shiro.authz.permission.WildcardPermission;
import org.apache.shiro.subject.Subject;
import org.junit.Before;
import org.junit.Test;
import org.mockito.Mock;

import static java.util.Arrays.asList;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

public class RoleGrantValidatorTest
    extends TestSupport
{
  @Mock
  private AuthorizationManager authorizationManager;

  @Mock
  private Subject subject;

  private final Permission held = new WildcardPermission("nexus:held:read");

  private final Permission notHeld = new WildcardPermission("nexus:*");

  @Before
  public void setup() throws Exception {
    when(authorizationManager.getPrivilege("held")).thenReturn(priv("held", held));
    when(authorizationManager.getPrivilege("admin")).thenReturn(priv("admin", notHeld));
    when(authorizationManager.getRole("safe-role")).thenReturn(role("safe-role", set(), set("held")));
    when(authorizationManager.getRole("admin-role")).thenReturn(role("admin-role", set(), set("admin")));
    when(authorizationManager.getRole("wrapper")).thenReturn(role("wrapper", set("admin-role"), set()));
    when(subject.isPermitted(held)).thenReturn(true);
    when(subject.isPermitted(notHeld)).thenReturn(false);
  }

  @Test
  public void allowsGrantingHeldPrivilegesAndRoles() throws Exception {
    RoleGrantValidator.validate(authorizationManager, subject, role("new", set("safe-role"), set("held")), null);
  }

  @Test(expected = UnauthorizedException.class)
  public void rejectsCreateWithUnheldPrivilege() throws Exception {
    RoleGrantValidator.validate(authorizationManager, subject, role("new", set(), set("admin")), null);
  }

  @Test(expected = UnauthorizedException.class)
  public void rejectsCreateWithRoleContainingUnheldPrivilege() throws Exception {
    RoleGrantValidator.validate(authorizationManager, subject, role("new", set("admin-role"), set()), null);
  }

  @Test(expected = UnauthorizedException.class)
  public void rejectsNestedRoleEscalation() throws Exception {
    RoleGrantValidator.validate(authorizationManager, subject, role("new", set("wrapper"), set()), null);
  }

  @Test(expected = UnauthorizedException.class)
  public void rejectsUpdateAddingUnheldPrivilege() throws Exception {
    Role existing = role("r", set(), set("held"));
    RoleGrantValidator.validate(authorizationManager, subject, role("r", set(), set("held", "admin")), existing);
  }

  @Test(expected = UnauthorizedException.class)
  public void rejectsUpdateAddingUnheldRole() throws Exception {
    Role existing = role("r", set(), set());
    RoleGrantValidator.validate(authorizationManager, subject, role("r", set("admin-role"), set()), existing);
  }

  @Test
  public void updateKeepingExistingGrantsIsAllowed() throws Exception {
    Role existing = role("r", set("admin-role"), set("admin"));
    RoleGrantValidator.validate(authorizationManager, subject,
        role("r", set("admin-role", "safe-role"), set("admin", "held")), existing);
  }

  @Test
  public void administratorMayGrantAnything() throws Exception {
    when(subject.isPermitted(any(Permission.class))).thenReturn(true);
    RoleGrantValidator.validate(authorizationManager, subject, role("new", set("wrapper"), set("admin")), null);
  }

  @Test(expected = UnauthorizedException.class)
  public void privilegeWithoutPermissionIsRejected() throws Exception {
    when(authorizationManager.getPrivilege("odd")).thenReturn(priv("odd", null));
    when(subject.isPermitted(any(Permission.class))).thenReturn(true);
    RoleGrantValidator.validate(authorizationManager, subject, role("new", set(), set("odd")), null);
  }

  private static Set<String> set(final String... values) {
    return new HashSet<>(asList(values));
  }

  private static Role role(final String id, final Set<String> roles, final Set<String> privileges) {
    return new Role(id, id, id, "default", false, roles, privileges);
  }

  private static Privilege priv(final String id, final Permission permission) {
    Privilege privilege = new Privilege(id, id, id, "wildcard", Collections.emptyMap(), false);
    privilege.setPermission(permission);
    return privilege;
  }
}
