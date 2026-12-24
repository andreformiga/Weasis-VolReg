/*
 * Copyright (c) 2026 Weasis Team and other contributors.
 *
 * This program and the accompanying materials are made available under the terms of the Eclipse
 * Public License 2.0 which is available at https://www.eclipse.org/legal/epl-2.0, or the Apache
 * License, Version 2.0 which is available at https://www.apache.org/licenses/LICENSE-2.0.
 *
 * SPDX-License-Identifier: EPL-2.0 OR Apache-2.0
 */
package org.weasis.dicom.viewer2d.mpr;

import javax.swing.JToggleButton;
import org.weasis.core.api.util.ResourceUtil;
import org.weasis.core.api.util.ResourceUtil.ActionIcon;
import org.weasis.core.ui.editor.SeriesViewerEvent;
import org.weasis.core.ui.editor.SeriesViewerEvent.EVENT;
import org.weasis.core.ui.editor.SeriesViewerListener;
import org.weasis.core.ui.editor.image.ImageViewerEventManager;
import org.weasis.core.ui.util.WtoolBar;
import org.weasis.dicom.codec.DicomImageElement;
import org.weasis.dicom.viewer2d.Messages;

/** Tools that act on the three planes of the reconstruction as a whole. */
public class MprToolBar extends WtoolBar implements SeriesViewerListener {

  private final ImageViewerEventManager<DicomImageElement> eventManager;
  private final JToggleButton freeRotation = new JToggleButton();

  public MprToolBar(ImageViewerEventManager<DicomImageElement> eventManager, int index) {
    super(Messages.getString("MprToolBar.title"), index);
    this.eventManager = eventManager;
    freeRotation.setIcon(ResourceUtil.getToolBarIcon(ActionIcon.ROTATION));
    freeRotation.setToolTipText(Messages.getString("MprToolBar.free.rotation.tip"));
    freeRotation
        .getAccessibleContext()
        .setAccessibleName(Messages.getString("MprToolBar.free.rotation"));
    freeRotation.addActionListener(_ -> applyToSelectedController());
    freeRotation.setEnabled(false);
    add(freeRotation);
    eventManager.addSeriesViewerListener(this);
  }

  private void applyToSelectedController() {
    if (eventManager.getSelectedViewPane() instanceof MprView view) {
      view.getMprController().setFreeRotation(freeRotation.isSelected());
    }
  }

  @Override
  public void changingViewContentEvent(SeriesViewerEvent event) {
    EVENT type = event.getEventType();
    if (type == EVENT.SELECT_VIEW || type == EVENT.SELECT || type == EVENT.LAYOUT) {
      MprView view = eventManager.getSelectedViewPane() instanceof MprView mprView ? mprView : null;
      freeRotation.setEnabled(view != null);
      freeRotation.setSelected(view != null && view.getMprController().isFreeRotation());
    }
  }
}
