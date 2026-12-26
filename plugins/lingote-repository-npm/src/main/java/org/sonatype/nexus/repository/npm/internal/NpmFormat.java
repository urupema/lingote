/*
 * Lingote npm hosted repository implementation.
 * Distributed under EPL-1.0.
 */
package org.sonatype.nexus.repository.npm.internal;

import javax.inject.Named;
import javax.inject.Singleton;

import org.sonatype.nexus.repository.Format;

@Named(NpmFormat.NAME)
@Singleton
public class NpmFormat extends Format {
  public static final String NAME = "npm";

  public NpmFormat() {
    super(NAME);
  }
}
