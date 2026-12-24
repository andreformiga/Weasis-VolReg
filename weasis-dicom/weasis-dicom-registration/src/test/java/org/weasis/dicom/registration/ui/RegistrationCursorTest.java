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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import org.junit.jupiter.api.Test;

class RegistrationCursorTest {

  private static int alphaAt(BufferedImage image, int x, int y) {
    return image.getRGB(x, y) >>> 24;
  }

  @Test
  void image_has_the_requested_size_and_a_pointer_tip_at_the_hotspot() {
    BufferedImage image = RegistrationCursor.draw(RegistrationCursor.FIXED_STEP, 48);
    assertEquals(48, image.getWidth());
    assertEquals(48, image.getHeight());
    assertTrue(alphaAt(image, 2, 3) > 0);
    assertEquals(0, alphaAt(image, 47, 0));
  }

  @Test
  void each_step_has_its_own_badge() {
    BufferedImage fixed = RegistrationCursor.draw(RegistrationCursor.FIXED_STEP, 32);
    BufferedImage moving = RegistrationCursor.draw(RegistrationCursor.MOVING_STEP, 32);
    // Left of the digit, inside the disc: the glyph itself depends on the platform font.
    assertNotEquals(fixed.getRGB(18, 23), moving.getRGB(18, 23));
  }
}
