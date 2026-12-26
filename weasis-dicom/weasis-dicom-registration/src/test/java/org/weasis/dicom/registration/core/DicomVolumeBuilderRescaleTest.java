/*
 * Copyright (c) 2026 Weasis Team and other contributors.
 *
 * This program and the accompanying materials are made available under the terms of the Eclipse
 * Public License 2.0 which is available at https://www.eclipse.org/legal/epl-2.0, or the Apache
 * License, Version 2.0 which is available at https://www.apache.org/licenses/LICENSE-2.0.
 *
 * SPDX-License-Identifier: EPL-2.0 OR Apache-2.0
 */
package org.weasis.dicom.registration.core;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.dcm4che3.img.lut.ModalityLutModule;
import org.dcm4che3.img.stream.ImageDescriptor;
import org.junit.jupiter.api.Test;

class DicomVolumeBuilderRescaleTest {

  @Test
  void rescale_comes_from_the_modality_lut_of_the_image_descriptor() {
    ImageDescriptor descriptor = mock(ImageDescriptor.class);
    when(descriptor.getModalityLutForFrame(0))
        .thenReturn(ModalityLutModule.getResetInstance(1.0, -1024.0, "HU"));

    assertArrayEquals(
        new double[] {1.0, -1024.0}, DicomVolumeBuilder.rescaleOf(descriptor, 1.0, 0.0), 1e-9);
  }

  @Test
  void the_tags_are_the_fallback_without_a_descriptor() {
    assertArrayEquals(new double[] {2.0, 5.0}, DicomVolumeBuilder.rescaleOf(null, 2.0, 5.0), 1e-9);
  }
}
