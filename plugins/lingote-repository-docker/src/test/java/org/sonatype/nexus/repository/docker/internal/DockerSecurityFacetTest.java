/*
 * Lingote — Docker Registry v2 hosted format.
 * Made available under the terms of the Eclipse Public License Version 1.0,
 * which accompanies this distribution and is available at http://www.eclipse.org/legal/epl-v10.html.
 */
package org.sonatype.nexus.repository.docker.internal;

import java.util.HashMap;
import java.util.Map;

import org.sonatype.goodies.testsupport.TestSupport;
import org.sonatype.nexus.repository.Repository;
import org.sonatype.nexus.repository.config.Configuration;
import org.sonatype.nexus.repository.security.ContentPermissionChecker;
import org.sonatype.nexus.repository.security.VariableResolverAdapter;
import org.sonatype.nexus.repository.view.Request;
import org.sonatype.nexus.common.collect.NestedAttributesMap;
import org.sonatype.nexus.security.anonymous.AnonymousPrincipalCollection;

import org.apache.shiro.authz.AuthorizationException;
import org.apache.shiro.subject.PrincipalCollection;
import org.apache.shiro.subject.SimplePrincipalCollection;
import org.apache.shiro.subject.Subject;
import org.apache.shiro.util.ThreadContext;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.Mock;

import static org.junit.Assert.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/** {@code forceBasicAuth} keeps anonymous clients out even where anonymous access may read the repository. */
public class DockerSecurityFacetTest
    extends TestSupport
{
  private static final Request PULL = new Request.Builder().action("GET").path("/v2/project/app/manifests/1").build();

  @Mock
  private DockerFormatSecurityContributor contributor;

  @Mock
  private VariableResolverAdapter variables;

  @Mock
  private ContentPermissionChecker permissions;

  @Mock
  private Repository repository;

  @Mock
  private Configuration configuration;

  @Mock
  private Subject subject;

  private final Map<String, Object> docker = new HashMap<>();

  private DockerSecurityFacet underTest;

  @Before
  public void setUp() throws Exception {
    when(repository.getName()).thenReturn("lingote");
    when(repository.getFormat()).thenReturn(new DockerFormat());
    when(repository.getConfiguration()).thenReturn(configuration);
    when(configuration.attributes("docker")).thenReturn(new NestedAttributesMap("docker", docker));
    when(permissions.isPermitted(anyString(), anyString(), anyString(), any())).thenReturn(true);
    underTest = new DockerSecurityFacet(contributor, variables, permissions);
    underTest.attach(repository);
    ThreadContext.bind(subject);
  }

  @After
  public void tearDown() {
    ThreadContext.unbindSubject();
  }

  private void requestedBy(final PrincipalCollection principals) {
    when(subject.getPrincipals()).thenReturn(principals);
  }

  @Test
  public void anonymousIsRefusedWhenBasicAuthIsForced() {
    docker.put("forceBasicAuth", true);
    requestedBy(new AnonymousPrincipalCollection("anonymous", "realm"));
    assertThrows(AuthorizationException.class, () -> underTest.ensurePermitted(PULL));
  }

  @Test
  public void anonymousIsRefusedWhenTheSettingIsMissing() {
    requestedBy(new AnonymousPrincipalCollection("anonymous", "realm"));
    assertThrows(AuthorizationException.class, () -> underTest.ensurePermitted(PULL));
  }

  @Test
  public void anonymousMayPullWhenBasicAuthIsNotForced() {
    docker.put("forceBasicAuth", false);
    requestedBy(new AnonymousPrincipalCollection("anonymous", "realm"));
    underTest.ensurePermitted(PULL);
  }

  @Test
  public void usersStillNeedAPermission() {
    docker.put("forceBasicAuth", true);
    requestedBy(new SimplePrincipalCollection("forja", "realm"));
    underTest.ensurePermitted(PULL);
    when(permissions.isPermitted(anyString(), anyString(), anyString(), any())).thenReturn(false);
    assertThrows(AuthorizationException.class, () -> underTest.ensurePermitted(PULL));
  }
}
