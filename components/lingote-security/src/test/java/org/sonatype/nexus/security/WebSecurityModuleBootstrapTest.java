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
package org.sonatype.nexus.security;

import java.util.Collections;

import javax.servlet.ServletContext;

import org.sonatype.goodies.testsupport.TestSupport;
import org.sonatype.nexus.common.event.EventManager;
import org.sonatype.nexus.common.guice.TimeTypeConverter;
import org.sonatype.nexus.security.authc.AuthenticationAttemptGuard;

import com.google.inject.AbstractModule;
import com.google.inject.Guice;
import com.google.inject.Injector;
import org.apache.shiro.nexus.NexusWebSecurityManager;
import org.apache.shiro.web.mgt.WebSecurityManager;
import org.eclipse.sisu.inject.MutableBeanLocator;
import org.eclipse.sisu.inject.DefaultBeanLocator;
import org.eclipse.sisu.space.SpaceModule;
import org.eclipse.sisu.wire.ParameterKeys;
import org.eclipse.sisu.wire.WireModule;
import org.junit.Test;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.instanceOf;
import static org.mockito.Mockito.mock;

/**
 * Regression: production installs {@link WebSecurityModule} from NexusContextModule without a {@link SpaceModule},
 * so the eager {@link NexusWebSecurityManager} must be able to obtain {@link AuthenticationAttemptGuard}
 * from explicit bindings alone.
 */
public class WebSecurityModuleBootstrapTest
    extends TestSupport
{
  @Test
  public void bootstrapsWithoutClassSpaceScanning() {
    Injector injector = Guice.createInjector(new WireModule(new AbstractModule()
    {
      @Override
      protected void configure() {
        bind(ParameterKeys.PROPERTIES).toInstance(Collections.emptyMap());
        bind(MutableBeanLocator.class).toInstance(new DefaultBeanLocator());
        bind(EventManager.class).toInstance(mock(EventManager.class));
        install(new TimeTypeConverter());
        install(new WebSecurityModule(mock(ServletContext.class)));
      }
    }));

    assertThat(injector.getInstance(WebSecurityManager.class), instanceOf(NexusWebSecurityManager.class));
  }
}
