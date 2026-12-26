/* Lingote npm group converter, EPL-1.0. */
package org.sonatype.nexus.repository.npm.rest;

import javax.inject.Named;

import org.sonatype.nexus.repository.rest.GroupRepositoryApiRequestToConfigurationConverter;

@Named
public class NpmGroupRepositoryApiRequestToConfigurationConverter
    extends GroupRepositoryApiRequestToConfigurationConverter<NpmGroupRepositoryApiRequest> {
}
