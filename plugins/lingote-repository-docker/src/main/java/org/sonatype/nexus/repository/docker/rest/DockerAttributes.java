/*
 * Lingote — Docker Registry v2 hosted format.
 * Made available under the terms of the Eclipse Public License Version 1.0,
 * which accompanies this distribution and is available at http://www.eclipse.org/legal/epl-v10.html.
 */
package org.sonatype.nexus.repository.docker.rest;

import javax.validation.constraints.Max;
import javax.validation.constraints.Min;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

/** The `docker` block of a Docker repository's API configuration. */
public class DockerAttributes
{
  static final String KEY = "docker";

  private final boolean v1Enabled;

  private final boolean forceBasicAuth;

  @Min(1)
  @Max(65535)
  private final Integer httpPort;

  @JsonCreator
  public DockerAttributes(
      @JsonProperty("v1Enabled") final Boolean v1Enabled,
      @JsonProperty("forceBasicAuth") final Boolean forceBasicAuth,
      @JsonProperty("httpPort") final Integer httpPort)
  {
    this.v1Enabled = Boolean.TRUE.equals(v1Enabled);
    this.forceBasicAuth = forceBasicAuth == null || forceBasicAuth;
    this.httpPort = httpPort;
  }

  public boolean getV1Enabled() {
    return v1Enabled;
  }

  public boolean getForceBasicAuth() {
    return forceBasicAuth;
  }

  public Integer getHttpPort() {
    return httpPort;
  }
}
