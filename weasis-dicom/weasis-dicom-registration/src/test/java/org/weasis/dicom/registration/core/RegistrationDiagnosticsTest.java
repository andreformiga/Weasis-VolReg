/*
 * Copyright (c) 2026 Weasis Team and other contributors.
 *
 * This program and the accompanying materials are made available under the terms of the Eclipse
 * Public License 2.0 which is available at https://www.eclipse.org/legal/epl-2.0, or the Apache
 * License, Version 2.0 which is available at https://www.apache.org/licenses/LICENSE-2.0.
 *
 * SPDX-License-Identifier: EPL-2.0 OR Apache-2.0
 */
package org.weasis.dicom.registration.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import org.itk.simple.Image;
import org.itk.simple.PixelIDValueEnum;
import org.itk.simple.VectorUInt32;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class RegistrationDiagnosticsTest {

  @BeforeAll
  static void loadSimpleItk() {
    boolean loaded;
    try {
      SimpleItkNativeLoader.ensureLoaded();
      loaded = true;
    } catch (IllegalStateException | UnsatisfiedLinkError e) {
      loaded = false;
    }
    assumeTrue(loaded, "SimpleITK native library unavailable, skipping");
  }

  @Test
  void a_match_is_plausible_and_an_error_near_unrelated_volumes_is_not() {
    assertTrue(SimpleItkRigidRegistrationService.isPlausible(0.2));
    assertFalse(SimpleItkRigidRegistrationService.isPlausible(1.9));
  }

  @Test
  void variance_is_taken_inside_the_mask() {
    Image image = new Image(new VectorUInt32(new long[] {8, 8, 8}), PixelIDValueEnum.sitkFloat32);
    Image mask = new Image(new VectorUInt32(new long[] {8, 8, 8}), PixelIDValueEnum.sitkUInt8);
    for (long x = 0; x < 8; x++) {
      for (long y = 0; y < 8; y++) {
        for (long z = 0; z < 8; z++) {
          VectorUInt32 i = new VectorUInt32(new long[] {x, y, z});
          image.setPixelAsFloat(i, x < 4 ? 0f : 100f);
          mask.setPixelAsUInt8(i, (short) (z < 4 ? 1 : 0));
        }
      }
    }
    // Half the masked voxels are 0 and half 100: sample variance about 2500 (n / (n - 1))
    assertEquals(2500.0, SimpleItkRigidRegistrationService.intensityVariance(image, mask), 50.0);
  }

  @Test
  void placeholders_are_filled_in_order() {
    assertEquals("a 1 b x c", RegistrationDiagnostics.format("a {} b {} c", 1, "x"));
  }

  @Test
  void the_description_has_numbers_but_no_text_from_the_image() {
    Image image = new Image(new VectorUInt32(new long[] {8, 8, 8}), PixelIDValueEnum.sitkFloat32);
    String text = RegistrationDiagnostics.describe("Fixed", image);
    assertTrue(text.startsWith("Fixed: size=[8,8,8]"));
    assertTrue(text.contains("p50="));
  }
}
