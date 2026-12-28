/*
 * Copyright (c) 2024 Weasis Team and other contributors.
 *
 * This program and the accompanying materials are made available under the terms of the Eclipse
 * Public License 2.0 which is available at https://www.eclipse.org/legal/epl-2.0, or the Apache
 * License, Version 2.0 which is available at https://www.apache.org/licenses/LICENSE-2.0.
 *
 * SPDX-License-Identifier: EPL-2.0 OR Apache-2.0
 */
package org.weasis.dicom.viewer2d.mpr;

import static org.weasis.dicom.viewer2d.mpr.MprView.Plane.AXIAL;
import static org.weasis.dicom.viewer2d.mpr.MprView.Plane.CORONAL;
import static org.weasis.dicom.viewer2d.mpr.MprView.Plane.SAGITTAL;

import java.awt.Dimension;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.RecursiveAction;
import javax.swing.JProgressBar;
import org.dcm4che3.data.Attributes;
import org.dcm4che3.data.Tag;
import org.dcm4che3.data.VR;
import org.dcm4che3.util.UIDUtils;
import org.opencv.core.CvType;
import org.weasis.core.api.explorer.model.DataExplorerModel;
import org.weasis.core.api.gui.util.Filter;
import org.weasis.core.api.gui.util.GuiExecutor;
import org.weasis.core.api.gui.util.GuiUtils;
import org.weasis.core.api.media.data.MediaSeries;
import org.weasis.core.api.media.data.TagW;
import org.weasis.core.ui.editor.image.ViewProgress;
import org.weasis.dicom.codec.DicomImageElement;
import org.weasis.dicom.codec.DicomSeries;
import org.weasis.dicom.codec.TagD;
import org.weasis.dicom.codec.utils.DicomMediaUtils;
import org.weasis.dicom.explorer.DicomModel;
import org.weasis.dicom.viewer2d.fusion.RegisteredResliceSeries;
import org.weasis.dicom.viewer2d.mip.SeriesBuilder;
import org.weasis.dicom.viewer2d.mpr.MprView.Plane;

public class ObliqueMpr extends OriginalStack {
  static final String[] imageTypes = {"DERIVED", "SECONDARY", "MPR"};
  private Volume<?, ?> volume;
  private final JProgressBar bar;

  public ObliqueMpr(
      Plane plane,
      MediaSeries<DicomImageElement> series,
      ViewProgress view,
      Filter<DicomImageElement> filter) {
    super(plane, series, filter);
    this.bar = createProgressBar(view, getSourceStack().size());
    GuiExecutor.invokeAndWait(
        () -> {
          bar.setValue(0);
          view.repaint();
        });
    bar.addChangeListener(
        _ -> {
          if (bar.getValue() == bar.getMaximum()) {
            view.setProgressBar(null);
          }
          view.repaint();
        });
  }

  private ObliqueMpr(Plane plane, MediaSeries<DicomImageElement> series, Volume<?, ?> volume) {
    super(plane, series, null);
    this.bar = null;
    this.volume = volume;
  }

  /** Shows a plane of the volume already built by the controller in the given view. */
  static void showPlane(MprController controller, MprView view, Plane plane) {
    Volume<?, ?> built = controller.getVolume();
    OriginalStack stack = built.getStack();
    ObliqueMpr mpr =
        stack instanceof ObliqueMpr same
            ? same
            : new ObliqueMpr(stack.getPlane(), stack.getSeries(), built);
    MprHost host =
        new MprHost() {
          @Override
          public MprController getMprController() {
            return controller;
          }

          @Override
          public MprView getMprView(Plane p) {
            return p == plane ? view : null;
          }
        };
    mpr.createSeries(new BuildContext(host, view), mpr.setUIDsRef()[plane.ordinal()], plane);
  }

  public void createTransformedVolume() {
    this.volume = Volume.createVolume(this, bar, false);
  }

  public void createBasicVolume() {
    this.volume = Volume.createVolume(this, bar, true);
  }

  public static JProgressBar createProgressBar(ViewProgress progress, int maxSize) {
    JProgressBar bar = new JProgressBar(0, maxSize);
    Dimension dim = new Dimension(progress.getWidth() / 2, GuiUtils.getScaleLength(30));
    bar.setSize(dim);
    bar.setPreferredSize(dim);
    bar.setMaximumSize(dim);
    bar.setValue(0);
    bar.setStringPainted(true);
    progress.setProgressBar(bar);
    return bar;
  }

  public Volume<?, ?> getVolume() {
    return volume;
  }

  protected void fillMprView(
      BuildContext context, MprView view, MediaSeries<DicomImageElement> series) {
    GuiExecutor.execute(
        () -> {
          view.setSeries(series);
          // Copy the synch values from the main view
          MprView mainView = context.getMainView();
          if (mainView != view) {
            for (String action : MprContainer.defaultMpr.getSynchData().getActions().keySet()) {
              view.setActionsInView(action, mainView.getActionValue(action));
            }
          }
          view.zoom(mainView.mprController.getBestFitViewScale());
          view.center();
          view.repaint();
        });
  }

  public void generate(BuildContext context) {
    MprController controller = context.getHost().getMprController();
    volume.setSkipRectification(context.isSkipRectification());
    controller.setVolume(volume);

    String[] uidsRef = setUIDsRef();
    context.getMainView().zoom(0.0);

    try (ForkJoinPool pool = new ForkJoinPool()) {
      pool.invoke(new CreateSeriesTask(context, uidsRef, AXIAL, SAGITTAL, CORONAL));
    }

    // Build SEG overlays asynchronously AFTER the three MPR views have been populated, so the
    // user sees the MPR images immediately. Segmentation overlays will appear as soon as the
    // resampled SegmentationVolumes are ready.
    // SEG overlays are only built where a container shows them
    controller.buildSegElementsAsync(
        context.getHost() instanceof MprContainer container ? container : null);
  }

  private class CreateSeriesTask extends RecursiveAction {
    private final BuildContext context;
    private final String[] uidsRef;
    private final Plane[] planes;

    CreateSeriesTask(BuildContext context, String[] uidsRef, Plane... planes) {
      this.context = context;
      this.uidsRef = uidsRef;
      this.planes = planes;
    }

    @Override
    protected void compute() {
      for (Plane orientation : planes) {
        createSeries(context, uidsRef[orientation.ordinal()], orientation);
      }
    }
  }

  private void createSeries(BuildContext context, String uid, Plane orientation) {
    DicomSeries series = new DicomSeries(uid, null, DicomModel.series.tagView());
    series.setTag(TagD.get(Tag.SeriesInstanceUID), uid);
    // Build a header that carries the new MPR identity so that writeMetaData does not (a) emit
    // a spurious "Inconsistent Series Instance UID" warning and (b) silently overwrite the
    // freshly generated MPR SeriesInstanceUID with the source series UID.
    Attributes srcHeader = getMiddleImage().getMediaReader().getDicomObject();
    if (srcHeader != null) {
      Attributes mprHeader = new Attributes(srcHeader);
      mprHeader.setString(Tag.SeriesInstanceUID, VR.UI, uid);
      String mprDesc = "MPR " + orientation; // NON-NLS
      String desc = srcHeader.getString(Tag.SeriesDescription);
      mprHeader.setString(
          Tag.SeriesDescription, VR.LO, desc == null ? mprDesc : desc + " [%s]".formatted(mprDesc));
      DicomMediaUtils.writeMetaData(series, mprHeader);
    }
    DataExplorerModel model = (DataExplorerModel) this.series.getTagValue(TagW.ExplorerModel);
    series.setTag(TagW.ExplorerModel, model);

    MprHost host = context.getHost();
    MprView mprView = host.getMprView(orientation);
    if (mprView == null) {
      return;
    }
    MprController controller = host.getMprController();
    MprAxis axis = controller.getMprAxis(orientation);
    axis.setMprView(mprView);
    axis.setRawIO(buildRawIO(series, axis));
    DicomImageElement dcm = axis.getImageElement();
    if (dcm != null) {
      series.addMedia(dcm);
    }
    fillMprView(context, mprView, series);
  }

  private String[] setUIDsRef() {
    String[] uidsRef = TagW.getTagValue(series, OriginalStack.seriesReferences, String[].class);
    if (uidsRef == null || uidsRef.length != 3) {
      uidsRef = new String[] {UIDUtils.createUID(), UIDUtils.createUID(), UIDUtils.createUID()};
      series.setTag(OriginalStack.seriesReferences, uidsRef);
    }
    return uidsRef;
  }

  public VolImageIO buildRawIO(MediaSeries<DicomImageElement> series, MprAxis axis) {
    DicomImageElement img = volume.stack.getMiddleImage();
    VolImageIO rawIO = new VolImageIO(axis, volume);

    final Attributes cpTags = getCommonTags(this, axis.getPlane());
    rawIO.setBaseAttributes(cpTags);

    rawIO.setTag(
        TagD.get(Tag.SeriesInstanceUID), series.getTagValue(TagD.get(Tag.SeriesInstanceUID)));

    int channels = CvType.channels(volume.cvType);
    SeriesBuilder.writePixelDataAttributes(channels, volume.cvType, rawIO);

    // Mandatory tags
    DerivedStack.copyMandatoryTags(img, rawIO);
    TagW[] tagList2;

    tagList2 =
        TagD.getTagFromIDs(
            Tag.PixelPaddingValue,
            Tag.PixelPaddingRangeLimit,
            Tag.PixelSpacingCalibrationDescription);
    rawIO.copyTags(tagList2, img, false);
    if (volume.stack.getSeries() instanceof RegisteredResliceSeries) {
      // The reconstruction of a registered pair opens with the window chosen for it
      rawIO.copyTags(TagD.getTagFromIDs(Tag.WindowCenter, Tag.WindowWidth), img, false);
    }
    return rawIO;
  }

  private String setFrameOfReferenceUID(OriginalStack stack) {
    String frUID = TagD.getTagValue(stack.series, Tag.FrameOfReferenceUID, String.class);
    if (frUID == null) {
      frUID = UIDUtils.createUID();
      // The series is required by the AbstractStack constructor
      stack.series.setTag(TagD.get(Tag.FrameOfReferenceUID), frUID); // NOSONAR
    }
    return frUID;
  }

  private Attributes getCommonTags(OriginalStack stack, Plane plane) {
    String frUID = setFrameOfReferenceUID(stack);
    String desc = TagD.getTagValue(stack.series, Tag.SeriesDescription, String.class);
    String mprDesc = "MPR " + plane; // NON-NLS
    desc = desc == null ? mprDesc : desc + " [%s]".formatted(mprDesc); // NON-NLS
    return stack.getCommonAttributes(frUID, desc);
  }
}
