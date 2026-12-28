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

import java.awt.Component;
import java.awt.Graphics;
import javax.swing.ButtonGroup;
import javax.swing.Icon;
import javax.swing.JPopupMenu;
import javax.swing.JRadioButtonMenuItem;
import javax.swing.SwingUtilities;
import org.weasis.core.ui.editor.image.ImageViewerPlugin;
import org.weasis.core.ui.editor.image.ViewButton;
import org.weasis.dicom.codec.DicomImageElement;
import org.weasis.dicom.viewer2d.mpr.InPlaceMpr;
import org.weasis.dicom.viewer2d.mpr.MprContainer;
import org.weasis.dicom.viewer2d.mpr.MprView;
import org.weasis.dicom.viewer2d.mpr.MprView.Plane;

/**
 * The plane name in the bottom left corner of a view, as a button that chooses the orientation of
 * the slices: axial, coronal or sagittal. The info layer sets its frame while painting the label.
 */
public class PlaneLabelButton extends ViewButton {
  private static final Icon NO_ICON =
      new Icon() {
        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
          // The info layer paints the label
        }

        @Override
        public int getIconWidth() {
          return 0;
        }

        @Override
        public int getIconHeight() {
          return 0;
        }
      };

  private final View2d view;

  public PlaneLabelButton(View2d view) {
    super((_, _, _) -> {}, NO_ICON, "plane");
    this.view = view;
    setVisible(false);
  }

  @Override
  public void showPopup(Component invoker, int x, int y) {
    Plane current = view instanceof MprView mprView ? mprView.getPlane() : null;
    JPopupMenu menu = new JPopupMenu();
    ButtonGroup group = new ButtonGroup();
    for (Plane plane : new Plane[] {Plane.AXIAL, Plane.CORONAL, Plane.SAGITTAL}) {
      JRadioButtonMenuItem item =
          new JRadioButtonMenuItem(
              Messages.getString(plane.name().toLowerCase()), plane == current);
      item.addActionListener(_ -> choose(plane));
      group.add(item);
      menu.add(item);
    }
    menu.show(invoker, x, y);
  }

  /** The orientation of a view can be chosen when its slices can be reconstructed in any plane. */
  public boolean isApplicable() {
    if (view instanceof MprView mprView) {
      return mprView.getMprController().getVolume() != null
          && SwingUtilities.getAncestorOfClass(MprContainer.class, view) == null;
    }
    return InPlaceMpr.canOpen(view);
  }

  private void choose(Plane plane) {
    if (view instanceof MprView mprView) {
      InPlaceMpr.changePlane(mprView, plane);
      return;
    }
    EventManager eventManager = EventManager.getInstance();
    ImageViewerPlugin<DicomImageElement> container = eventManager.getSelectedView2dContainer();
    if (container != null) {
      InPlaceMpr.open(eventManager, container, view, mpr -> InPlaceMpr.changePlane(mpr, plane));
    }
  }
}
