/*
 * Copyright (c) 2025 Weasis Team and other contributors.
 *
 * This program and the accompanying materials are made available under the terms of the Eclipse
 * Public License 2.0 which is available at https://www.eclipse.org/legal/epl-2.0, or the Apache
 * License, Version 2.0 which is available at https://www.apache.org/licenses/LICENSE-2.0.
 *
 * SPDX-License-Identifier: EPL-2.0 OR Apache-2.0
 */
package org.weasis.dicom.viewer2d.fusion;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.OptionalLong;
import org.dcm4che3.data.Tag;
import org.weasis.core.api.media.data.MediaSeries;
import org.weasis.core.api.media.data.MediaSeriesGroup;
import org.weasis.core.api.media.data.TagReadable;
import org.weasis.dicom.codec.DicomImageElement;
import org.weasis.dicom.codec.TagD;
import org.weasis.dicom.explorer.DicomModel;
import org.weasis.dicom.viewer2d.InfoLayer;
import org.weasis.dicom.viewer2d.Messages;

/** Exam dates of a registered pair, to show how far apart the two exams are. */
public final class RegisteredDates {
  private static final int[] DATE_TAGS = {
    Tag.AcquisitionDate, Tag.ContentDate, Tag.SeriesDate, Tag.StudyDate
  };

  private RegisteredDates() {}

  /** Annotation text for the registered series: its offset in days from the fixed series. */
  public static Optional<String> offsetText(FusionController.SeriesPair pair) {
    return daysBetween(dateOf(pair.fixed()), dateOf(pair.moving())).stream()
        .mapToObj(RegisteredDates::format)
        .findFirst();
  }

  /** Days from the fixed date to the moving date, empty when one of them is unknown. */
  public static OptionalLong daysBetween(LocalDate fixed, LocalDate moving) {
    return fixed == null || moving == null
        ? OptionalLong.empty()
        : OptionalLong.of(ChronoUnit.DAYS.between(fixed, moving));
  }

  public static String format(long days) {
    String key = Math.abs(days) == 1 ? "RegisteredDates.day" : "RegisteredDates.days";
    return Messages.getString(key).formatted(days);
  }

  private static LocalDate dateOf(MediaSeries<DicomImageElement> series) {
    if (series == null) {
      return null;
    }
    MediaSeriesGroup study = InfoLayer.getParent(series, DicomModel.study);
    TagReadable[] sources = {
      series.getMedia(MediaSeries.MEDIA_POSITION.FIRST, null, null), series, study
    };
    for (int tag : DATE_TAGS) {
      for (TagReadable source : sources) {
        if (source != null
            && TagD.getTagValue(source, tag, LocalDate.class) instanceof LocalDate date) {
          return date;
        }
      }
    }
    return null;
  }
}
