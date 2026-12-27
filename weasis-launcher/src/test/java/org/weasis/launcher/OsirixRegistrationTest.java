/*
 * Copyright (c) 2009-2026 Weasis Team and other contributors.
 *
 * This program and the accompanying materials are made available under the terms of the Eclipse
 * Public License 2.0 which is available at https://www.eclipse.org/legal/epl-2.0, or the Apache
 * License, Version 2.0 which is available at https://www.apache.org/licenses/LICENSE-2.0.
 *
 * SPDX-License-Identifier: EPL-2.0 OR Apache-2.0
 */
package org.weasis.launcher;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class OsirixRegistrationTest {

  @Test
  void other_arguments_are_not_a_registration_request() {
    assertTrue(OsirixRegistration.run(null).isEmpty());
    assertTrue(OsirixRegistration.run(new String[0]).isEmpty());
    assertTrue(OsirixRegistration.run(new String[] {"osirix://?methodName=downloadURL"}).isEmpty());
    assertTrue(
        OsirixRegistration.run(new String[] {OsirixRegistration.REGISTER_ARG, "x"}).isEmpty());
  }

  @Test
  void registry_file_points_the_protocol_to_the_executable() {
    String text = OsirixRegistration.registryFile(Path.of("C:\\Apps\\Weasis.exe"));

    assertTrue(text.startsWith("\uFEFFWindows Registry Editor Version 5.00\r\n"));
    assertTrue(text.contains("[HKEY_CURRENT_USER\\Software\\Classes\\osirix]"));
    assertTrue(text.contains("\"URL Protocol\"=\"\""));
    assertTrue(text.contains("@=\"\\\"C:\\\\Apps\\\\Weasis.exe\\\" \\\"%1\\\"\""), text);
    assertTrue(text.contains("@=\"\\\"C:\\\\Apps\\\\Weasis.exe\\\",0\""), text);
  }

  @Test
  void unregister_command_deletes_only_the_osirix_key() {
    assertEquals(
        List.of("reg", "delete", "HKCU\\Software\\Classes\\osirix", "/f"),
        OsirixRegistration.unregisterCommand());
  }
}
