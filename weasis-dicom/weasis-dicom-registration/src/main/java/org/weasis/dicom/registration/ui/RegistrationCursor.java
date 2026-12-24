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

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.Toolkit;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import org.weasis.core.api.gui.util.GuiUtils;

/**
 * Pointer shown while the series to register are picked: an arrow with a badge giving the step (1
 * for the fixed series, 2 for the series registered onto it), outlined to stay legible on dark and
 * light views.
 */
final class RegistrationCursor {

  static final int FIXED_STEP = 1;
  static final int MOVING_STEP = 2;

  private static final int BASE_SIZE = 32;
  private static final Color FIXED_COLOR = new Color(0x6e6e6e);
  private static final Color MOVING_COLOR = new Color(0x389fd6);

  private RegistrationCursor() {}

  /** Returns the cursor of a step, or null when no cursor can be created (no display). */
  static Cursor create(int step) {
    if (GraphicsEnvironment.isHeadless()) {
      return null;
    }
    Toolkit toolkit = Toolkit.getDefaultToolkit();
    Dimension best = toolkit.getBestCursorSize(BASE_SIZE, BASE_SIZE);
    int size = GuiUtils.getScaleLength(BASE_SIZE);
    if (best.width > 0 && best.height > 0) {
      size = Math.min(size, Math.min(best.width, best.height));
    }
    return toolkit.createCustomCursor(
        draw(step, size),
        new Point(1, 1),
        step == FIXED_STEP ? "registration-fixed" : "registration-moving"); // NON-NLS
  }

  static BufferedImage draw(int step, int size) {
    BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
    var g = image.createGraphics();
    try {
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
      double u = size / (double) BASE_SIZE;
      g.scale(u, u);
      drawArrow(g);
      drawBadge(g, step);
    } finally {
      g.dispose();
    }
    return image;
  }

  private static void drawArrow(java.awt.Graphics2D g) {
    Path2D arrow = new Path2D.Double();
    arrow.moveTo(1, 1);
    arrow.lineTo(1, 17);
    arrow.lineTo(5.2, 13.2);
    arrow.lineTo(8.2, 19.5);
    arrow.lineTo(11, 18.2);
    arrow.lineTo(8.1, 12);
    arrow.lineTo(13.5, 12);
    arrow.closePath();
    g.setColor(Color.WHITE);
    g.fill(arrow);
    g.setColor(new Color(0x1e1f22));
    g.setStroke(new BasicStroke(1.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
    g.draw(arrow);
  }

  private static void drawBadge(java.awt.Graphics2D g, int step) {
    int d = 14;
    int x = 16;
    int y = 16;
    g.setColor(step == FIXED_STEP ? FIXED_COLOR : MOVING_COLOR);
    g.fillOval(x, y, d, d);
    g.setColor(Color.WHITE);
    g.setStroke(new BasicStroke(1.6f));
    g.drawOval(x, y, d, d);
    g.setColor(new Color(0x1e1f22));
    g.setStroke(new BasicStroke(0.8f));
    g.drawOval(x - 1, y - 1, d + 2, d + 2);
    g.setColor(Color.WHITE);
    g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 11));
    String text = String.valueOf(step);
    var fm = g.getFontMetrics();
    g.drawString(
        text, x + (d - fm.stringWidth(text)) / 2f + 0.5f, y + (d + fm.getAscent()) / 2f - 1.5f);
  }
}
