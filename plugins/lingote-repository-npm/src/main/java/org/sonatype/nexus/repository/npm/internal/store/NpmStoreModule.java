/*
 * Original store bindings for the Lingote npm format.
 * Distributed under EPL-1.0.
 */
package org.sonatype.nexus.repository.npm.internal.store;

import javax.inject.Named;

import org.sonatype.nexus.repository.content.store.FormatStoreModule;
import org.sonatype.nexus.repository.npm.internal.NpmFormat;

@Named(NpmFormat.NAME)
public class NpmStoreModule extends FormatStoreModule<NpmContentRepositoryDAO, NpmComponentDAO, NpmAssetDAO, NpmAssetBlobDAO>
{
}
