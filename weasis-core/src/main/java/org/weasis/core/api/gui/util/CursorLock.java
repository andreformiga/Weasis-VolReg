/*
 * Copyright (c) 2026 Weasis Team and other contributors.
 *
 * This program and the accompanying materials are made available under the terms of the Eclipse
 * Public License 2.0 which is available at https://www.eclipse.org/legal/epl-2.0, or the Apache
 * License, Version 2.0 which is available at https://www.apache.org/licenses/LICENSE-2.0.
 *
 * SPDX-License-Identifier: EPL-2.0 OR Apache-2.0
 */
package org.weasis.core.api.gui.util;

import java.awt.AWTException;
import java.awt.GraphicsEnvironment;
import java.awt.MouseInfo;
import java.awt.PointerInfo;
import java.awt.Robot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Keeps the pointer inside a component while a drag adjusts a value: when it reaches an edge it is
 * put back on that edge, so that the pointer never leaves the view while the drag goes on.
 */
public final class CursorLock {
  private static final Logger LOGGER = LoggerFactory.getLogger(CursorLock.class);

  /** Distance in pixels kept between the pointer and the edge of the component. */
  public static final int MARGIN = 3;

  private static Robot robot;
  private static boolean unavailable;

  private CursorLock() {}

  /** Shift to add to a coordinate to bring it back inside {@code [MARGIN, size - MARGIN]}. */
  public static int shift(int position, int size) {
    if (size < 2 * MARGIN) {
      return 0;
    }
    if (position < MARGIN) {
      return MARGIN - position;
    }
    return position > size - MARGIN ? size - MARGIN - position : 0;
  }

  /** Moves the pointer by the given offset in screen pixels; returns false when it cannot. */
  public static synchronized boolean movePointer(int dx, int dy) {
    if (unavailable || GraphicsEnvironment.isHeadless()) {
      return false;
    }
    PointerInfo info = MouseInfo.getPointerInfo();
    if (info == null) {
      return false;
    }
    try {
      if (robot == null) {
        robot = new Robot();
      }
      var p = info.getLocation();
      robot.mouseMove(p.x + dx, p.y + dy);
      return true;
    } catch (AWTException | SecurityException e) {
      LOGGER.warn("Cannot move the pointer, the cursor will not be locked during window/level", e);
      unavailable = true;
      return false;
    }
  }
}
