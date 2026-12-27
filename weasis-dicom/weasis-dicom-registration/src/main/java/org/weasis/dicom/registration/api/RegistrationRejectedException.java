/*
 * Copyright (c) 2026 Weasis Team and other contributors.
 *
 * This program and the accompanying materials are made available under the terms of the Eclipse
 * Public License 2.0 which is available at https://www.eclipse.org/legal/epl-2.0, or the Apache
 * License, Version 2.0 which is available at https://www.apache.org/licenses/LICENSE-2.0.
 *
 * SPDX-License-Identifier: EPL-2.0 OR Apache-2.0
 */
package org.weasis.dicom.registration.api;

/** A registration that finished but whose result is not credible, so it must not be applied. */
public class RegistrationRejectedException extends IllegalStateException {

  /** Why the result was rejected. */
  public enum Reason {
    /** Too little of the fixed head lies inside the moving volume. */
    LOW_OVERLAP,
    /** The volumes still differ about as much as unrelated volumes do. */
    POOR_MATCH
  }

  private final transient Reason reason;
  private final double value;

  public RegistrationRejectedException(Reason reason, double value, String message) {
    super(message);
    this.reason = reason;
    this.value = value;
  }

  public Reason getReason() {
    return reason;
  }

  /** The overlap fraction (0 to 1) or the error ratio, depending on the reason. */
  public double getValue() {
    return value;
  }
}
