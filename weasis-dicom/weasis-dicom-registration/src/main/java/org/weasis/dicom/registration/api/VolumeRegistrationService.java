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

import java.util.function.BooleanSupplier;
import java.util.function.DoubleConsumer;
import org.weasis.dicom.codec.DicomSeries;

/** OSGi service for 3D volume registration between two DICOM series loaded in Weasis. */
public interface VolumeRegistrationService {

  /**
   * Runs the 3D rigid registration (6 degrees of freedom) between {@code fixedSeries} and {@code
   * movingSeries}.
   *
   * @param fixedSeries the reference series (target space)
   * @param movingSeries the series to align onto the reference
   * @param parameters the mutual information metric and multiresolution pyramid settings
   * @param progressListener optional callback receiving the estimated progress in [0.0, 1.0]
   * @param cancelRequested optional supplier polled at each iteration to stop the optimizer
   * @return the forward and inverse LPS 4x4 matrices and the final convergence metrics
   */
  RegistrationResult registerRigid3D(
      DicomSeries fixedSeries,
      DicomSeries movingSeries,
      RegistrationParameters parameters,
      DoubleConsumer progressListener,
      BooleanSupplier cancelRequested);
}
