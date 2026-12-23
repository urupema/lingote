/*
 * Lingote — security interceptors for OSGi plugin bundles.
 * Made available under the terms of the Eclipse Public License Version 1.0,
 * which accompanies this distribution and is available at http://www.eclipse.org/legal/epl-v10.html.
 */
package org.sonatype.nexus.extender.modules;

import java.io.IOException;
import java.io.InputStream;

import org.sonatype.goodies.testsupport.TestSupport;

import com.google.inject.Guice;
import org.apache.shiro.authz.UnauthenticatedException;
import org.apache.shiro.authz.annotation.RequiresAuthentication;
import org.apache.shiro.authz.annotation.RequiresPermissions;
import org.apache.shiro.mgt.DefaultSecurityManager;
import org.apache.shiro.util.ThreadContext;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertThrows;

/**
 * A plugin may extend a class from another bundle without importing every type that class mentions. Guice repeats the
 * inherited methods on the proxy it defines in the plugin's class loader, where those types cannot be resolved.
 */
public class SecurityAopModuleTest
    extends TestSupport
{
  @Before
  public void bindSecurityManager() {
    ThreadContext.bind(new DefaultSecurityManager());
  }

  @After
  public void unbindSecurityManager() {
    ThreadContext.remove();
  }

  @Test
  public void unguardedMethodWorksWhenThePluginCannotSeeAnInheritedType() throws Exception {
    BaseResource resource = pluginResource();

    resource.setHidden(new HiddenType());

    assertEquals("open", resource.open());
  }

  @Test
  public void inheritedGuardIsStillEnforced() throws Exception {
    BaseResource resource = pluginResource();

    assertThrows(UnauthenticatedException.class, resource::inheritedGuard);
  }

  @Test
  public void guardDeclaredByThePluginIsStillEnforced() throws Exception {
    BaseResource resource = pluginResource();

    assertThrows(UnauthenticatedException.class, resource::pluginGuard);
  }

  @Test
  public void typeLevelGuardCoversInheritedMethods() {
    OpenBase resource = Guice.createInjector(new SecurityAopModule()).getInstance(GuardedType.class);

    assertThrows(UnauthenticatedException.class, resource::inherited);
  }

  @Test
  public void interfaceGuardCoversAnImplementationInheritedFromAnUnrelatedClass() {
    OpenBase resource = Guice.createInjector(new SecurityAopModule()).getInstance(GuardedByInterface.class);

    assertThrows(UnauthenticatedException.class, resource::inherited);
  }

  @Test
  public void overridingWithoutTheAnnotationKeepsTheGuard() {
    GuardedMethod resource = Guice.createInjector(new SecurityAopModule()).getInstance(Overriding.class);

    assertThrows(UnauthenticatedException.class, resource::guarded);
  }

  private static BaseResource pluginResource() throws Exception {
    Class<?> type = new PluginClassLoader().loadClass(SecurityAopPluginResource.class.getName());
    assertNotSame("the plugin class must come from its own loader", SecurityAopPluginResource.class, type);
    return (BaseResource) Guice.createInjector(new SecurityAopModule()).getInstance(type);
  }

  /** Not imported by the "plugin". */
  public static class HiddenType
  {
  }

  public abstract static class BaseResource
  {
    private HiddenType hidden = createHidden();

    /** Called while constructing, as ComponentSupport does with createLogger(). */
    protected HiddenType createHidden() {
      return new HiddenType();
    }

    public void setHidden(final HiddenType hidden) {
      this.hidden = hidden;
    }

    @RequiresPermissions("test:hidden")
    public HiddenType guardedHidden() {
      return hidden;
    }

    public String open() {
      return "open";
    }

    @RequiresAuthentication
    public String inheritedGuard() {
      return "secret";
    }

    public abstract String pluginGuard();
  }

  public static class OpenBase
  {
    public String inherited() {
      return "secret";
    }
  }

  @RequiresAuthentication
  public static class GuardedType
      extends OpenBase
  {
  }

  public interface GuardedContract
  {
    @RequiresAuthentication
    String inherited();
  }

  public static class GuardedByInterface
      extends OpenBase
      implements GuardedContract
  {
  }

  public static class GuardedMethod
  {
    @RequiresAuthentication
    public String guarded() {
      return "secret";
    }
  }

  public static class Overriding
      extends GuardedMethod
  {
    @Override
    public String guarded() {
      return "secret";
    }
  }

  private static class PluginClassLoader
      extends ClassLoader
  {
    PluginClassLoader() {
      super(SecurityAopModuleTest.class.getClassLoader());
    }

    @Override
    protected Class<?> loadClass(final String name, final boolean resolve) throws ClassNotFoundException {
      if (name.equals(HiddenType.class.getName())) {
        throw new ClassNotFoundException(name);
      }
      if (name.equals(SecurityAopPluginResource.class.getName())) {
        Class<?> loaded = findLoadedClass(name);
        return loaded != null ? loaded : definePlugin(name);
      }
      return super.loadClass(name, resolve);
    }

    private Class<?> definePlugin(final String name) throws ClassNotFoundException {
      try (InputStream in = getParent().getResourceAsStream(name.replace('.', '/') + ".class")) {
        byte[] bytes = in.readAllBytes();
        return defineClass(name, bytes, 0, bytes.length);
      }
      catch (IOException e) {
        throw new ClassNotFoundException(name, e);
      }
    }
  }
}

/** Top level because a nested class cannot come from a different loader than its outer class. */
class SecurityAopPluginResource
    extends SecurityAopModuleTest.BaseResource
{
  @Override
  @RequiresAuthentication
  public String pluginGuard() {
    return "secret";
  }
}
