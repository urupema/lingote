/*
 * Original browse bindings for the Lingote npm format.
 * Distributed under EPL-1.0.
 */
package org.sonatype.nexus.repository.npm.internal.browse;

import javax.inject.Named;

import org.sonatype.nexus.repository.content.browse.store.FormatBrowseModule;
import org.sonatype.nexus.repository.npm.internal.NpmFormat;

@Named(NpmFormat.NAME)
public class NpmBrowseModule extends FormatBrowseModule<NpmBrowseNodeDAO>
{
}
