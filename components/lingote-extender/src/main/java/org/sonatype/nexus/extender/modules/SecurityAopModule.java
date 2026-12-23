/*
 * Lingote — security interceptors for OSGi plugin bundles.
 * Made available under the terms of the Eclipse Public License Version 1.0,
 * which accompanies this distribution and is available at http://www.eclipse.org/legal/epl-v10.html.
 */
package org.sonatype.nexus.extender.modules;

import java.lang.annotation.Annotation;
import java.lang.reflect.Method;

import com.google.inject.matcher.Matcher;
import com.google.inject.matcher.Matchers;
import org.aopalliance.intercept.MethodInterceptor;
import org.apache.shiro.aop.AnnotationHierarchy;
import org.apache.shiro.aop.AnnotationResolver;
import org.apache.shiro.aop.MethodInvocation;
import org.apache.shiro.authz.aop.AuthorizationAnnotations;
import org.apache.shiro.guice.aop.ShiroAopModule;

/**
 * Shiro's interceptors, made safe for classes that extend a class from another bundle.
 *
 * Shiro 3 proxies every method of a guarded class. The proxy lives in the plugin's class loader, so repeating an
 * inherited method there fails with {@link NoClassDefFoundError} when the plugin does not import a type it mentions.
 * This module proxies only the methods a guard can apply to, and looks annotations up on the class the plugin wrote
 * instead of on its proxy. Neither changes which guard applies.
 */
class SecurityAopModule
    extends ShiroAopModule
{
  private static final String GUICE_PROXY = "$$EnhancerByGuice$$";

  @Override
  protected void bindInterceptor(
      final Matcher<? super Class<?>> classes,
      final Matcher<? super Method> methods,
      final MethodInterceptor... interceptors)
  {
    Matcher<Class<?>> anyMethodMayBeGuarded = SecurityAopModule::anyMethodMayBeGuarded;
    Matcher<Method> guarded = SecurityAopModule::isGuarded;

    super.bindInterceptor(anyMethodMayBeGuarded.and(classes), methods, interceptors);
    super.bindInterceptor(Matchers.not(anyMethodMayBeGuarded).and(classes), guarded.and(methods), interceptors);
  }

  @Override
  protected AnnotationResolver createAnnotationResolver() {
    return SecurityAopModule::findAnnotation;
  }

  /** A guard on a type, or on an interface method, can cover methods whose own declaring class knows nothing of it. */
  private static boolean anyMethodMayBeGuarded(final Class<?> type) {
    return AnnotationHierarchy.hierarchy(type).stream()
        .anyMatch(declaring -> AuthorizationAnnotations.shiroTypes().stream()
            .anyMatch(annotation -> AnnotationHierarchy.findDeclared(declaring, annotation) != null ||
                declaring.isInterface() && AnnotationHierarchy.isPresent(declaring, annotation)));
  }

  private static boolean isGuarded(final Method method) {
    return AuthorizationAnnotations.shiroTypes().stream()
        .anyMatch(annotation -> AnnotationHierarchy.findAnnotation(method, null, annotation) != null);
  }

  private static Annotation findAnnotation(final MethodInvocation call, final Class<? extends Annotation> annotation) {
    Object target = call.getThis();
    return AnnotationHierarchy.findAnnotation(call.getMethod(), target == null ? null : withoutProxy(target.getClass()),
        annotation);
  }

  private static Class<?> withoutProxy(final Class<?> type) {
    return type.getName().contains(GUICE_PROXY) ? type.getSuperclass() : type;
  }
}
