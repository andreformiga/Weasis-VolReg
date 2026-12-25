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
  void register_commands_point_the_protocol_to_the_executable() {
    List<List<String>> commands = OsirixRegistration.registerCommands(Path.of("Weasis.exe"));

    assertEquals(4, commands.size());
    assertEquals(
        List.of(
            "reg", "add", "HKCU\\Software\\Classes\\osirix", "/v", "URL Protocol", "/d", "", "/f"),
        commands.get(1));
    assertEquals(
        List.of(
            "reg",
            "add",
            "HKCU\\Software\\Classes\\osirix\\shell\\open\\command",
            "/ve",
            "/d",
            "\"Weasis.exe\" \"%1\"",
            "/f"),
        commands.get(3));
  }

  @Test
  void unregister_command_deletes_only_the_osirix_key() {
    assertEquals(
        List.of("reg", "delete", "HKCU\\Software\\Classes\\osirix", "/f"),
        OsirixRegistration.unregisterCommand());
  }
}
