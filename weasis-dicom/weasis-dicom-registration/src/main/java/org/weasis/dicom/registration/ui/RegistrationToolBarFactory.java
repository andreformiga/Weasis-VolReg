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

import java.util.Hashtable;
import org.osgi.service.component.annotations.Component;
import org.weasis.core.api.gui.Insertable;
import org.weasis.core.api.gui.InsertableFactory;
import org.weasis.dicom.viewer2d.EventManager;
import org.weasis.dicom.viewer2d.mpr.MprToolBar;

/** Adds the {@link RegistrationToolBar} to the 2D and MPR viewer containers. */
@Component(
    service = InsertableFactory.class,
    property = {
      "org.weasis.dicom.viewer2d.View2dContainer=true",
      "org.weasis.dicom.viewer2d.mpr.MprContainer=true"
    })
public class RegistrationToolBarFactory implements InsertableFactory {

  @Override
  public Insertable createInstance(Hashtable<String, Object> properties) {
    var toolBar =
        new RegistrationToolBar(
            65,
            text -> {
              RegistrationTool tool = RegistrationTool.getInstance();
              if (tool != null) {
                tool.showStatus(text);
              }
            },
            (fixed, movings) -> {
              RegistrationTool tool = RegistrationTool.getInstance();
              if (tool != null) {
                tool.registerPairs(fixed, movings);
              }
            });
    toolBar.setOnPickStart(
        () -> MprToolBar.stopFreeRotation(EventManager.getInstance().getSelectedView2dContainer()));
    return toolBar;
  }

  @Override
  public void dispose(Insertable component) {
    // Nothing to release
  }

  @Override
  public boolean isComponentCreatedByThisFactory(Insertable component) {
    return component instanceof RegistrationToolBar;
  }

  @Override
  public Insertable.Type getType() {
    return Insertable.Type.TOOLBAR;
  }
}
