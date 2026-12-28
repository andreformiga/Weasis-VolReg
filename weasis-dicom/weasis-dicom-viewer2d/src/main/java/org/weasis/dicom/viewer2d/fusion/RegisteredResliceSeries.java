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

import java.awt.geom.Point2D;
import java.io.File;
import java.net.URI;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.dcm4che3.data.Attributes;
import org.dcm4che3.data.Tag;
import org.dcm4che3.data.UID;
import org.dcm4che3.data.VR;
import org.dcm4che3.img.DicomMetaData;
import org.dcm4che3.util.UIDUtils;
import org.joml.Vector3d;
import org.weasis.core.api.media.data.MediaElement;
import org.weasis.core.api.media.data.MediaSeries;
import org.weasis.core.api.media.data.TagW;
import org.weasis.core.api.media.data.TagW.TagType;
import org.weasis.dicom.codec.DicomImageElement;
import org.weasis.dicom.codec.DicomSeries;
import org.weasis.dicom.codec.TagD;
import org.weasis.dicom.codec.geometry.GeometryOfSlice;
import org.weasis.dicom.codec.utils.DicomMediaUtils;
import org.weasis.dicom.viewer2d.mpr.DerivedStack;
import org.weasis.dicom.viewer2d.mpr.RawImageIO;
import org.weasis.dicom.viewer2d.mpr.Volume;
import org.weasis.opencv.data.FileRawImage;
import org.weasis.opencv.data.PlanarImage;

/** A session-local series of moving-volume slices sampled on the fixed acquisition grid. */
public final class RegisteredResliceSeries extends DicomSeries {
  private final MediaSeries<DicomImageElement> fixed;
  private final MediaSeries<DicomImageElement> moving;

  private RegisteredResliceSeries(
      MediaSeries<DicomImageElement> fixed, MediaSeries<DicomImageElement> moving, String uid) {
    super(uid);
    this.fixed = fixed;
    this.moving = moving;
  }

  /**
   * Distance between the slices of the reconstruction, the one the MPR measures on the fixed
   * series.
   */
  public static final TagW SLICE_STEP = new TagW("RegisteredSliceStep", TagType.DOUBLE);

  /** Value shown as air where the reconstruction lies outside the moving volume (CT). */
  static final float CT_AIR = -1024f;

  /**
   * @param window width and center to open with, or null to use the window of the moving series
   */
  static RegisteredResliceSeries build(
      MediaSeries<DicomImageElement> fixed,
      MediaSeries<DicomImageElement> moving,
      double[] fixedToMoving,
      double[] window) {
    var volume = FusionVolumeBuilder.build(moving);
    var reference = moving.getMedia(MEDIA_POSITION.MIDDLE, null, null);
    if (volume == null || volume.isBasic() || reference == null) {
      return null;
    }
    String uid = UIDUtils.createUID();
    var result = new RegisteredResliceSeries(fixed, moving, uid);
    var header = new Attributes();
    DerivedStack.copyMandatoryTags(reference, result);
    result.setTag(TagD.get(Tag.SeriesInstanceUID), uid);
    result.setTag(
        TagD.get(Tag.FrameOfReferenceUID), fixed.getTagValue(TagD.get(Tag.FrameOfReferenceUID)));
    result.setTag(TagD.get(Tag.SeriesDescription), "Registered reconstruction");
    result.setTag(TagW.ExplorerModel, moving.getTagValue(TagW.ExplorerModel));
    DicomMediaUtils.fillAttributes(result.getTagEntrySetIterator(), header);
    header.setString(Tag.SeriesInstanceUID, VR.UI, uid);
    copyPatientIdentity(reference, header);
    header.setString(Tag.ImageType, VR.CS, "DERIVED", "SECONDARY");
    header.setInt(Tag.SamplesPerPixel, VR.US, 1);
    header.setInt(Tag.BitsAllocated, VR.US, 32);
    header.setString(Tag.PhotometricInterpretation, VR.CS, "MONOCHROME2");
    header.setFloat(Tag.FloatPixelData, VR.OF, 0.0f);
    setWindow(header, reference, volume, window);
    Attributes movingHeader = reference.getMediaReader().getDicomObject();
    for (int tag : new int[] {Tag.StudyDate, Tag.SeriesDate, Tag.AcquisitionDate}) {
      if (movingHeader != null && movingHeader.containsValue(tag)) {
        header.setString(tag, VR.DA, movingHeader.getString(tag));
      }
    }

    List<DicomImageElement> slices = fixed.copyOfMedias(null, null);
    for (DicomImageElement source : slices) {
      if (source.getRawSliceGeometry() == null) {
        return null;
      }
    }
    float background = backgroundOf(reference, volume);
    List<Vector3d> corners = cornersOf(moving);
    var extent = extentOf(slices, corners, fixedToMoving);
    var padding =
        RegisteredExtent.Padding.of(fixedToMoving, corners, slices.get(0).getRawSliceGeometry());
    double step = stepOf(slices);
    result.setTag(SLICE_STEP, Math.abs(step));
    for (int k = extent.first(); k <= extent.last(); k++) {
      int pos = Math.max(0, Math.min(slices.size() - 1, k));
      DicomImageElement source = slices.get(pos);
      var geometry = new GeometryOfSlice(source.getRawSliceGeometry());
      if (pos != k || !padding.isNone()) {
        // Continues the stack beyond its ends so that the whole moving series stays visible.
        geometry = moved(geometry, step * (k - pos), padding);
      }
      var reader =
          new RegisteredSliceReader(
              source, geometry, volume, fixedToMoving, header, k - extent.first() + 1, background);
      result.addMedia(
          new DicomImageElement(reader, 0) {
            @Override
            public Attributes saveToFile(File output, DicomExportParameters params) {
              return null;
            }
          });
    }
    return result.size(null) == 0 ? null : result;
  }

  /** The slice shifted along its normal, with the plane enlarged by the padding. */
  private static GeometryOfSlice moved(
      GeometryOfSlice g, double shift, RegisteredExtent.Padding padding) {
    Vector3d spacing = g.getVoxelSpacing();
    Vector3d tlhc =
        new Vector3d(g.getTLHC())
            .fma(shift, g.getNormal())
            .fma(-padding.left() * spacing.x, g.getRow())
            .fma(-padding.top() * spacing.y, g.getColumn());
    Vector3d dimensions = g.getDimensions();
    return new GeometryOfSlice(
        g.getRow(),
        g.getColumn(),
        tlhc,
        spacing,
        g.getSliceThickness(),
        new Vector3d(
            dimensions.x + padding.top() + padding.bottom(),
            dimensions.y + padding.left() + padding.right(),
            dimensions.z));
  }

  private static RegisteredExtent extentOf(
      List<DicomImageElement> slices, List<Vector3d> corners, double[] matrix) {
    var first = slices.get(0).getRawSliceGeometry();
    int count = slices.size();
    if (count < 2) {
      return new RegisteredExtent(0, count - 1);
    }
    return RegisteredExtent.of(
        matrix, corners, first.getTLHC(), first.getNormal(), stepOf(slices), count);
  }

  /** Corners of every slice of the moving series, in its own space. */
  private static List<Vector3d> cornersOf(MediaSeries<DicomImageElement> moving) {
    List<Vector3d> corners = new ArrayList<>();
    for (DicomImageElement m : moving.copyOfMedias(null, null)) {
      var g = m.getRawSliceGeometry();
      if (g == null) {
        continue;
      }
      Vector3d d = g.getDimensions();
      for (double x : new double[] {0, d.y}) {
        for (double y : new double[] {0, d.x}) {
          corners.add(g.getPosition(new Point2D.Double(x, y)));
        }
      }
    }
    return corners;
  }

  /** Signed distance between two fixed slices: the median of the slice positions, as the MPR. */
  private static double stepOf(List<DicomImageElement> slices) {
    if (slices.size() < 2) {
      return 0;
    }
    double[] steps = new double[slices.size() - 1];
    Double previous = slices.get(0).getTagValue(TagW.SlicePosition) instanceof Double d ? d : null;
    for (int i = 1; i < slices.size(); i++) {
      Double current = slices.get(i).getTagValue(TagW.SlicePosition) instanceof Double d ? d : null;
      if (previous == null || current == null) {
        return 0;
      }
      steps[i - 1] = current - previous;
      previous = current;
    }
    return RegisteredExtent.medianStep(steps);
  }

  /**
   * The window of the fixed series when given, else the one of the moving series. Falling back to
   * the whole range of values would be stretched by the fill and by padding outside the body.
   */
  private static void setWindow(
      Attributes header, DicomImageElement reference, Volume<?, ?> volume, double[] window) {
    Attributes own = reference.getMediaReader().getDicomObject();
    Double width = window == null ? firstValue(own, Tag.WindowWidth) : window[0];
    Double center = window == null ? firstValue(own, Tag.WindowCenter) : window[1];
    if (width != null && center != null && width > 0) {
      header.setDouble(Tag.WindowCenter, VR.DS, center);
      header.setDouble(Tag.WindowWidth, VR.DS, width);
      return;
    }
    double min = volume.getMinimumAsDouble();
    double max = volume.getMaximumAsDouble();
    if (Double.isFinite(min) && Double.isFinite(max) && max > min) {
      header.setDouble(Tag.WindowCenter, VR.DS, (min + max) * 0.5);
      header.setDouble(Tag.WindowWidth, VR.DS, Math.max(1.0, max - min));
    }
  }

  /**
   * The patient of the derived series is the one of the moving series. The identifier and its
   * issuer must be on every slice, else the series would be taken for another patient's.
   */
  private static void copyPatientIdentity(DicomImageElement reference, Attributes header) {
    String id = TagD.getTagValue(reference, Tag.PatientID, String.class);
    if (id != null) {
      header.setString(Tag.PatientID, VR.LO, id);
    }
    String issuer = TagD.getTagValue(reference, Tag.IssuerOfPatientID, String.class);
    if (issuer != null) {
      header.setString(Tag.IssuerOfPatientID, VR.LO, issuer);
    }
  }

  private static Double firstValue(Attributes dicom, int tag) {
    double[] values = dicom == null ? null : dicom.getDoubles(tag);
    return values == null || values.length == 0 ? null : values[0];
  }

  /** Air for a CT, else the lowest value up to zero, so that the fill is dark. */
  static float backgroundOf(DicomImageElement reference, Volume<?, ?> volume) {
    if ("CT".equals(TagD.getTagValue(reference, Tag.Modality, String.class))) { // NON-NLS
      return CT_AIR;
    }
    return (float) Math.min(0.0, volume.getMinimumAsDouble());
  }

  MediaSeries<DicomImageElement> fixed() {
    return fixed;
  }

  MediaSeries<DicomImageElement> moving() {
    return moving;
  }

  private static final class RegisteredSliceReader extends RawImageIO {
    private final DicomImageElement fixedImage;
    private final Volume<?, ?> volume;
    private final double[] matrix;
    private final float background;
    private final GeometryOfSlice geometry;
    private final DicomMetaData metadata;
    private final int width;
    private final int height;

    private RegisteredSliceReader(
        DicomImageElement fixedImage,
        GeometryOfSlice sliceGeometry,
        Volume<?, ?> volume,
        double[] matrix,
        Attributes header,
        int index,
        float background) {
      super(
          new FileRawImage(Path.of("registered-reslice")), fixedImage.getMediaReader().getCodec());
      this.fixedImage = fixedImage;
      this.volume = volume;
      this.matrix = matrix;
      this.background = background;
      this.geometry = sliceGeometry;
      width = (int) sliceGeometry.getDimensions().y;
      height = (int) sliceGeometry.getDimensions().x;
      var attributes = new Attributes(header);
      attributes.setString(Tag.SOPInstanceUID, VR.UI, UIDUtils.createUID());
      attributes.setInt(Tag.InstanceNumber, VR.IS, index);
      attributes.setInt(Tag.Columns, VR.US, width);
      attributes.setInt(Tag.Rows, VR.US, height);
      for (int tag : new int[] {Tag.ImageOrientationPatient, Tag.PixelSpacing}) {
        attributes.setDouble(tag, VR.DS, TagD.getTagValue(fixedImage, tag, double[].class));
      }
      Vector3d tlhc = sliceGeometry.getTLHC();
      attributes.setDouble(Tag.ImagePositionPatient, VR.DS, tlhc.x, tlhc.y, tlhc.z);
      for (int tag :
          new int[] {
            Tag.SOPInstanceUID,
            Tag.StudyInstanceUID,
            Tag.SeriesInstanceUID,
            Tag.FrameOfReferenceUID,
            Tag.Modality,
            Tag.InstanceNumber,
            Tag.Columns,
            Tag.Rows,
            Tag.ImagePositionPatient,
            Tag.ImageOrientationPatient,
            Tag.PixelSpacing,
            Tag.PhotometricInterpretation,
            Tag.WindowCenter,
            Tag.WindowWidth,
            Tag.StudyDate,
            Tag.SeriesDate,
            Tag.AcquisitionDate,
            Tag.BitsAllocated,
            Tag.PatientID,
            Tag.IssuerOfPatientID,
            Tag.PatientName,
            Tag.PatientBirthDate
          }) {
        TagD.get(tag).readValue(attributes, this);
      }
      setTag(TagW.PatientPseudoUID, fixedImage.getTagValue(TagW.PatientPseudoUID));
      setTag(TagW.MonoChrome, Boolean.TRUE);
      DicomMediaUtils.computeSlicePosition(this);
      metadata = new DicomMetaData(attributes, UID.ExplicitVRLittleEndian);
    }

    @Override
    public URI getUri() {
      return URI.create("data:" + getTagValue(TagD.get(Tag.SOPInstanceUID)));
    }

    @Override
    public DicomMetaData getDicomMetaData() {
      return metadata;
    }

    @Override
    public Attributes getDicomObject() {
      return metadata.getDicomObject();
    }

    @Override
    public File getDicomFile() {
      return null;
    }

    @Override
    public PlanarImage getImageFragment(MediaElement media) {
      return FusionVolumeResampler.resampleRegisteredValues(
          volume, geometry, width, height, matrix, background);
    }
  }
}
