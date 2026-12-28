/*
 * Copyright (c) 2009-2026 Weasis Team and other contributors.
 *
 * This program and the accompanying materials are made available under the terms of the Eclipse
 * Public License 2.0 which is available at https://www.eclipse.org/legal/epl-2.0, or the Apache
 * License, Version 2.0 which is available at https://www.apache.org/licenses/LICENSE-2.0.
 *
 * SPDX-License-Identifier: EPL-2.0 OR Apache-2.0
 */
package org.weasis.base.ui.gui;

import org.weasis.base.ui.Messages;
import org.weasis.core.api.util.Bundles;

/** The label of a snapshot built for testing, set by the launcher options of the portable ZIP. */
final class TestBuildLabel {
  private static final String NUMBER_PROPERTY = "weasis.build.number"; // NON-NLS
  private static final String DATE_PROPERTY = "weasis.build.date"; // NON-NLS

  private TestBuildLabel() {}

  /** The " — Test build 12, 26/12" suffix of the window title, or an empty text. */
  static String suffix() {
    return suffix(System.getProperty(NUMBER_PROPERTY), System.getProperty(DATE_PROPERTY));
  }

  static String suffix(String number, String date) {
    if (number == null || number.isBlank()) {
      return "";
    }
    return " — "
        + Bundles.format(
            Messages.getString("WeasisWin.test.build"), number, date == null ? "" : date);
  }
}
