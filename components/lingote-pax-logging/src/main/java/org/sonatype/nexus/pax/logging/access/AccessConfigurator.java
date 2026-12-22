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
package org.sonatype.nexus.pax.logging.access;

import ch.qos.logback.core.joran.JoranConfiguratorBase;
import ch.qos.logback.core.joran.ModelClassToModelHandlerLinkerBase;
import ch.qos.logback.core.joran.action.AppenderRefAction;
import ch.qos.logback.core.joran.action.BaseModelAction;
import ch.qos.logback.core.joran.spi.ElementSelector;
import ch.qos.logback.core.joran.spi.RuleStore;
import ch.qos.logback.core.joran.spi.SaxEventInterpretationContext;
import ch.qos.logback.core.model.AppenderModel;
import ch.qos.logback.core.model.AppenderRefModel;
import ch.qos.logback.core.model.Model;
import ch.qos.logback.core.model.processor.AppenderDeclarationAnalyser;
import ch.qos.logback.core.model.processor.AppenderModelHandler;
import ch.qos.logback.core.model.processor.AppenderRefDependencyAnalyser;
import ch.qos.logback.core.model.processor.AppenderRefModelHandler;
import ch.qos.logback.core.model.processor.DefaultProcessor;
import ch.qos.logback.core.model.processor.FileCollisionAnalyser;
import ch.qos.logback.core.model.processor.ModelHandlerBase;
import ch.qos.logback.core.model.processor.ModelInterpretationContext;
import org.xml.sax.Attributes;

/**
 * Reads logback-access.xml into a {@link ch.qos.logback.access.jetty.RequestLogImpl2}: appenders plus top-level
 * appender references.
 *
 * @since 3.0
 */
public class AccessConfigurator
    extends JoranConfiguratorBase<AccessEvent>
{
  @Override
  protected void addElementSelectorAndActionAssociations(final RuleStore rs) {
    super.addElementSelectorAndActionAssociations(rs);
    rs.addRule(new ElementSelector("configuration"), ConfigurationAction::new);
    rs.addRule(new ElementSelector("configuration/appender-ref"), AppenderRefAction::new);
  }

  @Override
  protected void addModelHandlerAssociations(final DefaultProcessor processor) {
    new ModelClassToModelHandlerLinkerBase(context)
    {
      @Override
      public void link(final DefaultProcessor p) {
        super.link(p);
        p.addHandler(ConfigurationModel.class, ConfigurationHandler::new);
        p.addHandler(AppenderModel.class, AppenderModelHandler::makeInstance);
        p.addHandler(AppenderRefModel.class, AppenderRefModelHandler::makeInstance);
        p.addAnalyser(ConfigurationModel.class, () -> new AppenderRefDependencyAnalyser(context));
        p.addAnalyser(AppenderModel.class, () -> new AppenderRefDependencyAnalyser(context));
        p.addAnalyser(AppenderModel.class, () -> new FileCollisionAnalyser(context));
        p.addAnalyser(AppenderModel.class, () -> new AppenderDeclarationAnalyser(context));
        sealModelFilters(p);
      }
    }.link(processor);
  }

  public static class ConfigurationModel
      extends Model
  {
    private static final long serialVersionUID = 1L;
  }

  public static class ConfigurationAction
      extends BaseModelAction
  {
    @Override
    protected Model buildCurrentModel(
        final SaxEventInterpretationContext interpretationContext,
        final String name,
        final Attributes attributes)
    {
      return new ConfigurationModel();
    }
  }

  /**
   * Makes the request log the target of top-level appender references.
   */
  public static class ConfigurationHandler
      extends ModelHandlerBase
  {
    public ConfigurationHandler(final ch.qos.logback.core.Context context, final ModelInterpretationContext mic) {
      super(context);
    }

    @Override
    protected Class<ConfigurationModel> getSupportedModelClass() {
      return ConfigurationModel.class;
    }

    @Override
    public void handle(final ModelInterpretationContext mic, final Model model) {
      mic.pushObject(context);
    }

    @Override
    public void postHandle(final ModelInterpretationContext mic, final Model model) {
      mic.popObject();
    }
  }
}
