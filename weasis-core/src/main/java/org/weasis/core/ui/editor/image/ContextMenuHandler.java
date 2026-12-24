/*
 * Copyright (c) 2023 Weasis Team and other contributors.
 *
 * This program and the accompanying materials are made available under the terms of the Eclipse
 * Public License 2.0 which is available at https://www.eclipse.org/legal/epl-2.0, or the Apache
 * License, Version 2.0 which is available at https://www.apache.org/licenses/LICENSE-2.0.
 *
 * SPDX-License-Identifier: EPL-2.0 OR Apache-2.0
 */
package org.weasis.core.ui.editor.image;

import java.awt.Point;
import java.awt.event.MouseEvent;
import java.util.List;
import javax.swing.JPopupMenu;
import javax.swing.SwingUtilities;
import org.weasis.core.api.gui.util.MouseActionAdapter;
import org.weasis.core.api.media.data.ImageElement;
import org.weasis.core.ui.model.graphic.Graphic;

public class ContextMenuHandler<E extends ImageElement> extends MouseActionAdapter {
  private static final int CLICK_TOLERANCE = 4;

  private final ViewCanvas<E> viewCanvas;
  private boolean clickOnly;
  private Point pressedAt;

  public ContextMenuHandler(ViewCanvas<E> viewCanvas) {
    this.viewCanvas = viewCanvas;
  }

  /** In click mode the menu opens on a right click without drag, so the button can also drag. */
  public void setClickOnly(boolean clickOnly) {
    this.clickOnly = clickOnly;
  }

  @Override
  public void mousePressed(final MouseEvent evt) {
    if (clickOnly) {
      pressedAt = SwingUtilities.isRightMouseButton(evt) ? evt.getPoint() : null;
      return;
    }
    showPopup(evt);
  }

  @Override
  public void mouseReleased(final MouseEvent evt) {
    if (!clickOnly) {
      showPopup(evt);
      return;
    }
    Point start = pressedAt;
    pressedAt = null;
    if (start != null
        && !evt.isConsumed()
        && SwingUtilities.isRightMouseButton(evt)
        && start.distance(evt.getPoint()) <= CLICK_TOLERANCE) {
      showMenu(evt);
    }
  }

  private void showPopup(final MouseEvent evt) {
    if (evt.isConsumed()) {
      return;
    }
    if ((evt.getModifiersEx() & getButtonMaskEx()) != 0) {
      showMenu(evt);
    }
  }

  private void showMenu(final MouseEvent evt) {
    JPopupMenu popupMenu = null;
    final List<Graphic> selected = viewCanvas.getGraphicManager().getSelectedGraphics();
    if (!selected.isEmpty() && viewCanvas.isDrawActionActive()) {
      popupMenu = viewCanvas.buildGraphicContextMenu(evt, selected);
    } else if (viewCanvas.hasValidContent()) {
      popupMenu = viewCanvas.buildContextMenu(evt);
    }
    if (popupMenu != null) {
      popupMenu.show(evt.getComponent(), evt.getX(), evt.getY());
    }
  }
}
