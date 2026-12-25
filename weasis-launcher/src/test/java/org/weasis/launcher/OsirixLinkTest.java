/*
 * Copyright (c) 2026 Weasis Team and other contributors.
 *
 * This program and the accompanying materials are made available under the terms of the Eclipse
 * Public License 2.0 which is available at https://www.eclipse.org/legal/epl-2.0, or the Apache
 * License, Version 2.0 which is available at https://www.apache.org/licenses/LICENSE-2.0.
 *
 * SPDX-License-Identifier: EPL-2.0 OR Apache-2.0
 */
package org.weasis.launcher;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class OsirixLinkTest {

  private static String link(String url) {
    return "osirix://?methodName=downloadURL&URL='"
        + URLEncoder.encode(url, StandardCharsets.UTF_8)
        + "'";
  }

  @Test
  void convertsDownloadLinkToZipCommand() {
    String url = "https://pacs.example.org/export/abc?token=XXX&format=zip";
    assertEquals(
        Optional.of("dicom:get -z \"" + url + "\""), OsirixLink.toCommand(link(url))); // NON-NLS
  }

  @Test
  void acceptsPercentEncodedQuotes() {
    String url = "http://host.example/file.zip";
    String l =
        "osirix://?methodName=downloadURL&URL=%27"
            + URLEncoder.encode(url, StandardCharsets.UTF_8)
            + "%27";
    assertEquals(Optional.of(url), OsirixLink.extractDownloadUrl(l));
  }

  @Test
  void rejectsOtherSchemesAndInjection() {
    assertTrue(OsirixLink.toCommand(link("file:///etc/passwd")).isEmpty());
    assertTrue(OsirixLink.toCommand(link("ftp://host.example/a.zip")).isEmpty());
    assertTrue(OsirixLink.toCommand(link("https://host.example/a\" -l \"/tmp")).isEmpty());
    assertTrue(OsirixLink.toCommand(link("https://host.example/a b")).isEmpty());
    assertTrue(OsirixLink.toCommand(link("https:///nohost")).isEmpty());
  }

  @Test
  void rejectsOtherMethodsAndMalformedLinks() {
    assertTrue(OsirixLink.toCommand("osirix://?methodName=displayStudy&URL='x'").isEmpty());
    assertTrue(OsirixLink.toCommand("osirix://").isEmpty());
    assertTrue(OsirixLink.toCommand("osirix://?methodName=downloadURL").isEmpty());
    assertFalse(OsirixLink.isOsirixLink("weasis://x"));
  }

  @Test
  void redactedFormKeepsOnlyTheHost() {
    String redacted = OsirixLink.redact(link("https://pacs.example.org/export/abc?token=SECRET"));
    assertTrue(redacted.contains("pacs.example.org"));
    assertFalse(redacted.contains("SECRET"));
    assertFalse(redacted.contains("export"));
  }
}
