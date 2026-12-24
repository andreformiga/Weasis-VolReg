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
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.MouseInfo;
import java.awt.Point;
import java.awt.PointerInfo;
import java.awt.Robot;
import java.awt.Toolkit;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.lang.ref.WeakReference;
import java.util.Optional;
import java.util.function.UnaryOperator;
import javax.swing.JComponent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Keeps the pointer inside a component while a drag adjusts a value. When the pointer touches an
 * edge, the real cursor is hidden and put back at the center of the component after every event, so
 * the drag keeps its full range of movement whatever the position of the view on the screen. The
 * cursor reappears where it touched the edge when the drag ends.
 */
public final class CursorLock {
  private static final Logger LOGGER = LoggerFactory.getLogger(CursorLock.class);

  /** Distance in pixels from the edge of the component at which the lock starts. */
  public static final int MARGIN = 3;

  private static final String LOCK_STATE = "weasis.cursorLock.state";

  private record LockState(
      Point contact, Point local, Cursor previous, Optional<Feature.CursorImage> image) {}

  private static Robot robot;
  private static boolean unavailable;
  private static Cursor blankCursor;
  private static WeakReference<MouseEvent> lastEvent = new WeakReference<>(null);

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

  /**
   * Keeps the pointer of a drag event inside its component and returns the shift applied to the
   * pointer position (in component pixels), or (0, 0) when nothing moved. The pointer is moved once
   * per event, whatever the number of listeners that ask for it.
   */
  public static synchronized Point confine(MouseEvent e) {
    if (!(e.getComponent() instanceof JComponent c)) {
      return new Point();
    }
    var center = new Point(c.getWidth() / 2 - e.getX(), c.getHeight() / 2 - e.getY());
    if (c.getClientProperty(LOCK_STATE) instanceof LockState) {
      return moveOnce(e, center);
    }
    var edge = new Point(shift(e.getX(), c.getWidth()), shift(e.getY(), c.getHeight()));
    if (edge.x == 0 && edge.y == 0) {
      return edge;
    }
    var moved = moveOnce(e, center);
    if (moved.x != 0 || moved.y != 0) {
      var contact = new Point(e.getXOnScreen() + edge.x, e.getYOnScreen() + edge.y);
      var local = new Point(e.getX() + edge.x, e.getY() + edge.y);
      var shown = c.getCursor();
      var state =
          new LockState(
              contact, local, c.isCursorSet() ? shown : null, Feature.getCursorImage(shown));
      c.putClientProperty(LOCK_STATE, state);
      c.setCursor(blankCursor());
      c.repaint();
    }
    return moved;
  }

  private static Point moveOnce(MouseEvent e, Point shift) {
    if (shift.x == 0 && shift.y == 0) {
      return shift;
    }
    if (lastEvent.get() == e) {
      return shift;
    }
    if (!move(p -> new Point(p.x + shift.x, p.y + shift.y))) {
      return new Point();
    }
    lastEvent = new WeakReference<>(e);
    return shift;
  }

  /** Puts the cursor back where it touched the edge and shows it again once the drag is over. */
  public static synchronized void release(Component component) {
    if (component instanceof JComponent c
        && c.getClientProperty(LOCK_STATE) instanceof LockState state) {
      c.putClientProperty(LOCK_STATE, null);
      move(p -> state.contact());
      c.setCursor(state.previous());
      c.repaint();
    }
  }

  /** Draws the cursor of the action at the point where the pointer touched the edge. */
  public static void paint(Graphics2D g, JComponent c) {
    if (c.getClientProperty(LOCK_STATE) instanceof LockState state) {
      state
          .image()
          .ifPresentOrElse(
              i ->
                  g.drawImage(
                      i.image(),
                      state.local().x - i.hotSpot().x,
                      state.local().y - i.hotSpot().y,
                      null),
              () -> {
                g.setColor(Color.WHITE);
                g.drawOval(state.local().x - 4, state.local().y - 4, 8, 8);
              });
    }
  }

  private static Cursor blankCursor() {
    if (blankCursor == null) {
      blankCursor =
          Toolkit.getDefaultToolkit()
              .createCustomCursor(
                  new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB), new Point(), "blank");
    }
    return blankCursor;
  }

  /** Moves the pointer from its current screen position to the one given; false when it cannot. */
  private static boolean move(UnaryOperator<Point> target) {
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
      var to = target.apply(info.getLocation());
      robot.mouseMove(to.x, to.y);
      return true;
    } catch (AWTException | SecurityException e) {
      LOGGER.warn("Cannot move the pointer, the cursor will not be locked during a drag", e);
      unavailable = true;
      return false;
    }
  }
}
