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
 * moved to the opposite side, so that the drag never stops at the border of the view.
 */
public final class CursorWrap {
  private static final Logger LOGGER = LoggerFactory.getLogger(CursorWrap.class);

  /** Distance in pixels from the edge at which the pointer is moved. */
  public static final int MARGIN = 3;

  private static Robot robot;
  private static boolean unavailable;

  private CursorWrap() {}

  /**
   * Shift to add to a coordinate to bring it back inside {@code [MARGIN, size - MARGIN]} by whole
   * periods, or 0 when it is already inside or the size is too small to wrap.
   */
  public static int shift(int position, int size) {
    int span = size - 2 * MARGIN;
    if (span < 2 * MARGIN || (position >= MARGIN && position <= size - MARGIN)) {
      return 0;
    }
    return Math.floorMod(position - MARGIN, span) + MARGIN - position;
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
      LOGGER.warn("Cannot move the pointer, the cursor will not wrap during window/level", e);
      unavailable = true;
      return false;
    }
  }
}
