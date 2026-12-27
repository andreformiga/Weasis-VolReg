/*
 * Copyright (c) 2026 Weasis Team and other contributors.
 *
 * This program and the accompanying materials are made available under the terms of the Eclipse
 * Public License 2.0 which is available at https://www.eclipse.org/legal/epl-2.0, or the Apache
 * License, Version 2.0 which is available at https://www.apache.org/licenses/LICENSE-2.0.
 *
 * SPDX-License-Identifier: EPL-2.0 OR Apache-2.0
 */
package org.weasis.dicom.registration.ui;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.dcm4che3.data.Tag;
import org.junit.jupiter.api.Test;
import org.weasis.dicom.codec.DicomSeries;
import org.weasis.dicom.codec.TagD;

class AcceptedRegistrationTest {

  private static DicomSeries series(String uid) {
    DicomSeries series = new DicomSeries(uid);
    series.setTag(TagD.get(Tag.SeriesInstanceUID), uid);
    return series;
  }

  @Test
  void an_accepted_result_serves_the_pair_in_both_orders_and_nothing_else() {
    DicomSeries a = series("1.2.3.a");
    DicomSeries b = series("1.2.3.b");
    DicomSeries c = series("1.2.3.c");
    // Rotation of 90 degrees about Z and a translation (row-major 4x4, LPS)
    double[] m = {0, -1, 0, 10, 1, 0, 0, 20, 0, 0, 1, 30, 0, 0, 0, 1};
    RegistrationTool.remember(a, b, m);

    assertArrayEquals(m, RegistrationTool.acceptedMatrix(a, b), 1e-9);
    // The inverse maps back: R^T and -R^T t
    double[] inverse = {0, 1, 0, -20, -1, 0, 0, 10, 0, 0, 1, -30, 0, 0, 0, 1};
    assertArrayEquals(inverse, RegistrationTool.acceptedMatrix(b, a), 1e-9);
    assertNull(RegistrationTool.acceptedMatrix(a, c));
  }
}
