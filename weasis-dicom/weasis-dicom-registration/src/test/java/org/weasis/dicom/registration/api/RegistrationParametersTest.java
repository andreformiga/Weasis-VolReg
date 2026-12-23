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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class RegistrationParametersTest {

  @Test
  void multimodalDefaultsKeepThePyramidLevelsAligned() {
    RegistrationParameters p = RegistrationParameters.multimodalDefaults();
    assertEquals(3, p.shrinkFactors().length);
    assertEquals(p.shrinkFactors().length, p.smoothingSigmasMm().length);
  }

  @Test
  void rejectsInvalidValues() {
    long[] shrink = {2L, 1L};
    double[] sigma = {1.0, 0.0};
    assertThrows(
        IllegalArgumentException.class,
        () -> new RegistrationParameters(4, 0.1, 2, 1e-4, 100, 0.5, shrink, sigma, true));
    assertThrows(
        IllegalArgumentException.class,
        () -> new RegistrationParameters(50, 0.0, 2, 1e-4, 100, 0.5, shrink, sigma, true));
    assertThrows(
        IllegalArgumentException.class,
        () -> new RegistrationParameters(50, 1.5, 2, 1e-4, 100, 0.5, shrink, sigma, true));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new RegistrationParameters(
                50, 0.1, 2, 1e-4, 100, 0.5, shrink, new double[] {1.0}, true));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new RegistrationParameters(
                50, 0.1, 2, 1e-4, 100, 0.5, new long[0], new double[0], true));
  }

  @Test
  void copiesTheArraysItIsGiven() {
    long[] shrink = {2L, 1L};
    RegistrationParameters p =
        new RegistrationParameters(50, 0.1, 2, 1e-4, 100, 0.5, shrink, new double[] {1, 0}, true);
    shrink[0] = 99L;
    assertArrayEquals(new long[] {2L, 1L}, p.shrinkFactors());
  }
}
