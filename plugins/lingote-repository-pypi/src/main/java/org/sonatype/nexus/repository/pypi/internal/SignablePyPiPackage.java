/*
 * Sonatype Nexus (TM) Open Source Version
 * Copyright (c) 2008-present Sonatype, Inc.
 *
 * This program and the accompanying materials are made available under the terms of the Eclipse Public License Version 1.0.
 */
package org.sonatype.nexus.repository.pypi.internal;

import java.util.Map;

import javax.annotation.Nullable;

import org.sonatype.nexus.repository.view.payloads.TempBlobPartPayload;

import static com.google.common.base.Preconditions.checkNotNull;

/** Represents a wheel upload, its package metadata, and an optional GPG signature. */
public final class SignablePyPiPackage
{
  private final TempBlobPartPayload wheelPayload;

  private final Map<String, String> attributes;

  @Nullable
  private final TempBlobPartPayload gpgSignature;

  public SignablePyPiPackage(final TempBlobPartPayload wheelPayload,
                             final Map<String, String> attributes,
                             @Nullable final TempBlobPartPayload gpgSignature)
  {
    this.wheelPayload = checkNotNull(wheelPayload);
    this.attributes = checkNotNull(attributes);
    this.gpgSignature = gpgSignature;
  }

  public TempBlobPartPayload getWheelPayload() {
    return wheelPayload;
  }

  public Map<String, String> getAttributes() {
    return attributes;
  }

  @Nullable
  public TempBlobPartPayload getGpgSignature() {
    return gpgSignature;
  }
}
