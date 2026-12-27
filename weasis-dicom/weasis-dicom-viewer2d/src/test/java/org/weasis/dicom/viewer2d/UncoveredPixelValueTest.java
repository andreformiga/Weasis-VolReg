/*
 * Copyright (c) 2026 Weasis Team and other contributors.
 *
 * This program and the accompanying materials are made available under the terms of the Eclipse
 * Public License 2.0 which is available at https://www.eclipse.org/legal/epl-2.0, or the Apache
 * License, Version 2.0 which is available at https://www.apache.org/licenses/LICENSE-2.0.
 *
 * SPDX-License-Identifier: EPL-2.0 OR Apache-2.0
 */
package org.weasis.dicom.viewer2d;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class UncoveredPixelValueTest {

  @Test
  void the_range_limit_of_a_float_volume_has_no_value_to_show() {
    assertTrue(View2d.isUncoveredVoxel(-Float.MAX_VALUE));
    assertTrue(View2d.isUncoveredVoxel(Float.MAX_VALUE));
    assertTrue(View2d.isUncoveredVoxel(Double.NaN));
    assertFalse(View2d.isUncoveredVoxel(-1024));
    assertFalse(View2d.isUncoveredVoxel(3071));
  }
}
