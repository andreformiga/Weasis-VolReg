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

import org.weasis.core.api.util.Bundles;
import bibliothek.gui.dock.common.CLocation;
import bibliothek.gui.dock.common.mode.ExtendedMode;
import java.awt.Component;
import java.awt.event.HierarchyEvent;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.swing.DefaultComboBoxModel;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JProgressBar;
import javax.swing.JSpinner;
import javax.swing.JToggleButton;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.Timer;
import net.miginfocom.swing.MigLayout;
import org.dcm4che3.data.Tag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.weasis.core.api.gui.Insertable;
import org.weasis.core.ui.docking.PluginTool;
import org.weasis.dicom.codec.DicomSeries;
import org.weasis.dicom.codec.TagD;
import org.weasis.dicom.registration.Messages;
import org.weasis.dicom.registration.api.RegistrationParameters;
import org.weasis.dicom.registration.api.RegistrationRejectedException;
import org.weasis.dicom.registration.api.RegistrationResult;
import org.weasis.dicom.registration.api.VolumeRegistrationService;
import org.weasis.dicom.registration.core.SimpleItkRigidRegistrationService;
import org.weasis.dicom.viewer2d.EventManager;
import org.weasis.dicom.viewer2d.fusion.FusionCompatibility;
import org.weasis.dicom.viewer2d.fusion.FusionController;
import org.weasis.dicom.viewer2d.fusion.RegisteredOverlayColor;

/**
 * Dockable side panel of the 2D and MPR viewers. Runs the 3D rigid registration in the background,
 * off the event dispatch thread.
 */
public class RegistrationTool extends PluginTool {

  private static final Logger LOGGER = LoggerFactory.getLogger(RegistrationTool.class);
  public static final String BUTTON_NAME = Messages.getString("tool.title");

  /** Disagreement between the two starts above which the result is considered unreliable. */
  private static final double UNRELIABLE_MM = 3.0;

  /** Two starts this far apart mean that the registration failed, not only that it is shaky. */
  private static final double FAILED_MM = 20;

  private static final int CHECKERBOARD_TILES = 8;

  private static final double[] IDENTITY_LPS = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};

  private static volatile RegistrationTool instance;

  private final VolumeRegistrationService registrationService;

  private final JComboBox<DicomSeries> fixedCombo = new JComboBox<>();
  private final JComboBox<DicomSeries> movingCombo = new JComboBox<>();
  private final JSpinner binsSpinner = new JSpinner(new SpinnerNumberModel(50, 16, 256, 10));
  private final JSpinner samplingSpinner = new JSpinner(new SpinnerNumberModel(15, 1, 100, 5));
  private final JSpinner maxIterSpinner = new JSpinner(new SpinnerNumberModel(1000, 20, 3000, 100));
  private final JCheckBox geometryInitCheck =
      new JCheckBox(Messages.getString("init.center"), true);
  private final JCheckBox verifyCheck = new JCheckBox(Messages.getString("verify"), true);

  private final JProgressBar progressBar = new JProgressBar(0, 100);
  private final JLabel statusLabel = new JLabel(Messages.getString("status.select"));
  private final JButton refreshSeriesBtn = new JButton(Messages.getString("refresh.series"));
  private final JButton runBtn = new JButton(Messages.getString("run"));
  private final JButton cancelBtn = new JButton(Messages.getString("cancel"));
  private final JButton resetBtn = new JButton(Messages.getString("reset"));
  private final JToggleButton overlayBtn = new JToggleButton(Messages.getString("overlay"));
  private final JToggleButton checkerboardBtn =
      new JToggleButton(Messages.getString("checkerboard"));
  private final JComboBox<RegisteredOverlayColor> overlayColorCombo =
      new JComboBox<>(RegisteredOverlayColor.values());

  /** Keeps the pair chosen on the toolbar when the panel is shown, until Refresh series. */
  private boolean pairFromToolbar;

  private final AtomicBoolean cancelFlag = new AtomicBoolean(false);

  /** Moving series still waiting to be registered to {@link #queuedFixed}. */
  private final Deque<DicomSeries> queue = new ArrayDeque<>();

  private DicomSeries queuedFixed;
  private int queueTotal;

  public RegistrationTool(VolumeRegistrationService registrationService) {
    super(BUTTON_NAME, Insertable.Type.TOOL, 120);
    this.registrationService = registrationService;
    setDockableWidth(350);
    initGui();
    instance = this;
  }

  /** The panel of the running viewer, or null when none was created yet. */
  static RegistrationTool getInstance() {
    return instance;
  }

  /** Accepted results of this run of the program, by original fixed and moving series. */
  private static final Map<String, double[]> accepted = new ConcurrentHashMap<>();

  private static String pairKey(DicomSeries fixed, DicomSeries moving) {
    return TagD.getTagValue(fixed, Tag.SeriesInstanceUID, String.class)
        + "|"
        + TagD.getTagValue(moving, Tag.SeriesInstanceUID, String.class);
  }

  static void remember(DicomSeries fixed, DicomSeries moving, double[] matrix) {
    accepted.put(pairKey(fixed, moving), matrix.clone());
  }

  /** The accepted matrix of the pair, or its inverse when the pair was registered the other way. */
  static double[] acceptedMatrix(DicomSeries fixed, DicomSeries moving) {
    double[] direct = accepted.get(pairKey(fixed, moving));
    if (direct != null) {
      return direct.clone();
    }
    double[] reverse = accepted.get(pairKey(moving, fixed));
    return reverse == null ? null : SimpleItkRigidRegistrationService.invertRigidMatrix4x4(reverse);
  }

  private static DicomSeries originalOf(DicomSeries series) {
    return FusionController.originalSeries(series) instanceof DicomSeries original
        ? original
        : series;
  }

  void showStatus(String text) {
    statusLabel.setToolTipText(null);
    statusLabel.setText(text);
  }

  /** Shows a long message wrapped in the panel, with the whole text in the tooltip. */
  private void showWrapped(String text) {
    String html = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    statusLabel.setText("<html>" + html + "</html>");
    statusLabel.setToolTipText(text);
  }

  private String failureText(Throwable error) {
    Throwable cause =
        error instanceof ExecutionException && error.getCause() != null ? error.getCause() : error;
    if (cause instanceof RegistrationRejectedException rejected) {
      return switch (rejected.getReason()) {
        case LOW_OVERLAP ->
            Bundles.format(
                Messages.getString("rejected.overlap"), Math.round(100 * rejected.getValue()));
        case POOR_MATCH -> Messages.getString("rejected.mismatch");
      };
    }
    String detail =
        cause.getMessage() != null ? cause.getMessage() : cause.getClass().getSimpleName();
    return Bundles.format(Messages.getString("status.failed"), detail);
  }

  /** Registers each moving series, one after the other, onto the fixed one. */
  void registerPairs(DicomSeries pickedFixed, List<DicomSeries> pickedMovings) {
    // A registration always starts from the original series, also when a reconstruction is picked
    DicomSeries fixed = originalOf(pickedFixed);
    List<DicomSeries> movings = pickedMovings.stream().map(RegistrationTool::originalOf).toList();
    if (movings.isEmpty()) {
      return;
    }
    showDockable();
    SwingUtilities.invokeLater(
        () -> {
          getDockable().setExtendedMode(ExtendedMode.NORMALIZED);
          pairFromToolbar = true;
          queue.clear();
          queue.addAll(movings);
          queuedFixed = fixed;
          queueTotal = movings.size();
          registerNext();
        });
  }

  private void registerNext() {
    DicomSeries moving = queue.poll();
    if (moving == null) {
      return;
    }
    DicomSeries fixed = queuedFixed;
    fixedCombo.setModel(new DefaultComboBoxModel<>(new DicomSeries[] {fixed}));
    movingCombo.setModel(new DefaultComboBoxModel<>(new DicomSeries[] {moving}));
    updateMetricControls();
    double[] known =
        FusionCompatibility.isRegistrationCandidate(fixed, moving)
            ? acceptedMatrix(fixed, moving)
            : null;
    if (known != null) {
      // Already registered in this session: only align the planes again
      FusionController.applyRegisteredFusion(fixed, moving, known);
      refreshOverlayButtonsLater();
      progressBar.setValue(100);
      showStatus(Messages.getString("status.reused"));
      continueBatch(true);
      return;
    }
    startRegistration(fixed, moving);
    if (queueTotal > 1 && !runBtn.isEnabled()) {
      statusLabel.setText(
          Bundles.format(Messages.getString("status.batch"), queueTotal - queue.size(), queueTotal));
    }
  }

  /** Goes on with the next series of the batch, or drops the rest after a cancellation. */
  private void continueBatch(boolean proceed) {
    if (!proceed) {
      queue.clear();
    }
    registerNext();
  }

  private void initGui() {
    setLayout(new MigLayout("fillx, ins 8, wrap 2", "[right][grow,fill,60:150:]", "[]6[]"));

    DefaultListCellRenderer seriesRenderer =
        new DefaultListCellRenderer() {
          @Override
          public Component getListCellRendererComponent(
              JList<?> list, Object value, int index, boolean isSelected, boolean cellHasFocus) {
            super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
            if (value instanceof DicomSeries series) {
              String modality = TagD.getTagValue(series, Tag.Modality, String.class);
              String desc = TagD.getTagValue(series, Tag.SeriesDescription, String.class);
              Integer num = TagD.getTagValue(series, Tag.SeriesNumber, Integer.class);
              setText(
                  Bundles.format(
                      Messages.getString("series.item"),
                      modality != null ? modality : Messages.getString("series.unknown.modality"),
                      num != null ? num : Messages.getString("series.unknown.number"),
                      desc != null ? desc : Messages.getString("series.no.description"),
                      series.size(null)));
            }
            return this;
          }
        };
    fixedCombo.setRenderer(seriesRenderer);
    movingCombo.setRenderer(seriesRenderer);

    add(new JLabel(Messages.getString("fixed.volume")));
    add(fixedCombo, "wmin 0");

    add(new JLabel(Messages.getString("moving.volume")));
    add(movingCombo, "wmin 0");

    add(refreshSeriesBtn, "span 2, growx, wmin 0");

    add(new JLabel(Messages.getString("bins")));
    add(binsSpinner);

    add(new JLabel(Messages.getString("sampling")));
    add(samplingSpinner);

    add(new JLabel(Messages.getString("max.iterations")));
    add(maxIterSpinner);

    add(geometryInitCheck, "span 2, left");
    add(verifyCheck, "span 2, left");

    progressBar.setStringPainted(true);
    add(progressBar, "span 2, growx, gaptop 6, wmin 0");
    add(statusLabel, "span 2, growx, wmin 0");

    cancelBtn.setEnabled(false);
    add(runBtn, "span 2, growx, wmin 0");
    add(cancelBtn, "split 2, span 2, growx, wmin 0, sg b");
    add(resetBtn, "growx, wmin 0, sg b");
    add(overlayBtn, "split 2, span 2, growx, wmin 0, sg c");
    add(checkerboardBtn, "growx, wmin 0, sg c");
    add(new JLabel(Messages.getString("overlay.color")));
    add(overlayColorCombo, "wmin 0");
    overlayColorCombo.setToolTipText(Messages.getString("overlay.color.tip"));
    overlayColorCombo.setSelectedItem(FusionController.registeredOverlayColor());
    overlayColorCombo.setRenderer(
        new DefaultListCellRenderer() {
          @Override
          public Component getListCellRendererComponent(
              JList<?> list, Object value, int index, boolean isSelected, boolean cellHasFocus) {
            super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
            if (value instanceof RegisteredOverlayColor color) {
              setText(Messages.getString("overlay.color." + color.name().toLowerCase(Locale.ROOT)));
            }
            return this;
          }
        });
    overlayColorCombo.addActionListener(
        e -> {
          if (overlayColorCombo.getSelectedItem() instanceof RegisteredOverlayColor color) {
            FusionController.setRegisteredOverlayColor(color);
          }
        });

    refreshSeriesBtn.addActionListener(
        e -> {
          pairFromToolbar = false;
          reloadAvailableSeries();
        });
    runBtn.addActionListener(e -> startRegistrationWorker());
    cancelBtn.addActionListener(e -> cancelFlag.set(true));
    resetBtn.addActionListener(e -> resetRegistration());
    fixedCombo.addActionListener(e -> updateMetricControls());
    movingCombo.addActionListener(e -> updateMetricControls());
    resetBtn.setToolTipText(Messages.getString("reset.tip"));
    addHierarchyListener(
        e -> {
          if ((e.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0
              && isShowing()
              && !pairFromToolbar) {
            reloadAvailableSeries();
          }
          if ((e.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0 && isShowing()) {
            refreshOverlayButtons();
          }
        });
    overlayBtn.addActionListener(e -> showOverlay(0));
    checkerboardBtn.addActionListener(e -> showOverlay(CHECKERBOARD_TILES));
  }

  /** Mean squares for CT with CT use neither the histogram bins nor the second start. */
  private void updateMetricControls() {
    boolean meanSquares =
        fixedCombo.getSelectedItem() instanceof DicomSeries fixed
            && movingCombo.getSelectedItem() instanceof DicomSeries moving
            && usesMeanSquares(modalityOf(fixed), modalityOf(moving));
    String tip = meanSquares ? Messages.getString("not.used.ct") : null;
    for (var control : new JComponent[] {binsSpinner, geometryInitCheck, verifyCheck}) {
      control.setEnabled(!meanSquares);
      control.setToolTipText(tip);
    }
  }

  /** Chooses the comparison: the button of the mode already shown switches it off. */
  private void showOverlay(int checkerboardTilesAcross) {
    DicomSeries fixed = (DicomSeries) fixedCombo.getSelectedItem();
    DicomSeries moving = (DicomSeries) movingCombo.getSelectedItem();
    if (!FusionCompatibility.isRegistrationCandidate(fixed, moving)
        || !FusionController.hasRegisteredTransform(fixed, moving)) {
      statusLabel.setText(Messages.getString("status.register.first"));
      refreshOverlayButtons();
      return;
    }
    if (FusionController.registeredOverlayMode(fixed, moving) == checkerboardTilesAcross) {
      FusionController.hideRegisteredOverlay(fixed);
    } else {
      FusionController.showRegisteredOverlay(fixed, moving, checkerboardTilesAcross);
    }
    refreshOverlayButtons();
  }

  /** The reconstruction replaces the comparison asynchronously, so the buttons catch up later. */
  private void refreshOverlayButtonsLater() {
    var timer = new Timer(1000, _ -> refreshOverlayButtons());
    timer.setRepeats(false);
    timer.start();
  }

  /** Shows which comparison, if any, is active for the selected pair. */
  private void refreshOverlayButtons() {
    DicomSeries fixed = (DicomSeries) fixedCombo.getSelectedItem();
    DicomSeries moving = (DicomSeries) movingCombo.getSelectedItem();
    int mode =
        fixed == null || moving == null
            ? -1
            : FusionController.registeredOverlayMode(fixed, moving);
    overlayBtn.setSelected(mode == 0);
    checkerboardBtn.setSelected(mode == CHECKERBOARD_TILES);
  }

  private static String modalityOf(DicomSeries series) {
    return TagD.getTagValue(series, Tag.Modality, String.class);
  }

  /** Intensities are comparable only between two CT series, other pairs use mutual information. */
  static boolean usesMeanSquares(String fixedModality, String movingModality) {
    return "CT".equals(fixedModality) && "CT".equals(movingModality);
  }

  /** A CT fixed volume may include a table or head holder, which the mask leaves out. */
  static boolean usesHeadMask(String fixedModality) {
    return "CT".equals(fixedModality);
  }

  /** Aligns the pair on the shared patient coordinates, undoing any computed registration. */
  private void resetRegistration() {
    DicomSeries fixed = (DicomSeries) fixedCombo.getSelectedItem();
    DicomSeries moving = (DicomSeries) movingCombo.getSelectedItem();
    if (!FusionCompatibility.isRegistrationCandidate(fixed, moving)) {
      return;
    }
    accepted.remove(pairKey(fixed, moving));
    accepted.remove(pairKey(moving, fixed));
    FusionController.applyRegisteredFusion(fixed, moving, IDENTITY_LPS);
    progressBar.setValue(0);
    statusLabel.setText(Messages.getString("status.reset"));
    refreshOverlayButtonsLater();
  }

  public void reloadAvailableSeries() {
    var view = EventManager.getInstance().getSelectedViewPane();
    var pair = FusionController.registeredPairOf(view);
    if (pair.isPresent()
        && pair.get().fixed() instanceof DicomSeries fixed
        && pair.get().moving() instanceof DicomSeries moving) {
      // The reconstruction pane stands for the pair it was built from.
      fixedCombo.setModel(new DefaultComboBoxModel<>(new DicomSeries[] {fixed}));
      movingCombo.setModel(new DefaultComboBoxModel<>(new DicomSeries[] {moving}));
      refreshOverlayButtons();
      return;
    }
    var base = view == null ? null : FusionController.resolveSourceSeries(view);
    var overlays = new DefaultComboBoxModel<DicomSeries>();
    var bases = new DefaultComboBoxModel<DicomSeries>();
    if (base instanceof DicomSeries selected) {
      bases.addElement(selected);
      for (var candidate : FusionController.registrationCandidates(view)) {
        if (candidate instanceof DicomSeries dicomSeries) {
          overlays.addElement(dicomSeries);
        }
      }
    }
    fixedCombo.setModel(bases);
    movingCombo.setModel(overlays);
    statusLabel.setText(Bundles.format(Messages.getString("status.candidates"), overlays.getSize()));
  }

  private void startRegistrationWorker() {
    startRegistration(
        (DicomSeries) fixedCombo.getSelectedItem(), (DicomSeries) movingCombo.getSelectedItem());
  }

  private void startRegistration(DicomSeries fixed, DicomSeries moving) {
    if (!FusionCompatibility.isRegistrationCandidate(fixed, moving)) {
      queue.clear();
      JOptionPane.showMessageDialog(
          this,
          Messages.getString("invalid.pair"),
          Messages.getString("tool.title"),
          JOptionPane.WARNING_MESSAGE);
      return;
    }
    if (!FusionCompatibility.isSamePatient(fixed, moving) && !confirmOtherPatient()) {
      continueBatch(false);
      return;
    }

    RegistrationParameters params =
        new RegistrationParameters(
            (Integer) binsSpinner.getValue(),
            ((Integer) samplingSpinner.getValue()) / 100.0,
            2.0,
            1.0e-4,
            (Integer) maxIterSpinner.getValue(),
            0.5,
            new long[] {4L, 2L, 1L},
            new double[] {2.0, 1.0, 0.0},
            geometryInitCheck.isSelected(),
            verifyCheck.isSelected(),
            usesMeanSquares(modalityOf(fixed), modalityOf(moving)),
            usesHeadMask(modalityOf(fixed)),
            !usesMeanSquares(modalityOf(fixed), modalityOf(moving)));

    cancelFlag.set(false);
    runBtn.setEnabled(false);
    cancelBtn.setEnabled(true);
    progressBar.setValue(0);
    showStatus(Messages.getString("status.running"));

    SwingWorker<RegistrationResult, Integer> worker =
        new SwingWorker<>() {
          @Override
          protected RegistrationResult doInBackground() {
            return registrationService.registerRigid3D(
                fixed,
                moving,
                params,
                pct -> publish((int) Math.round(pct * 100.0)),
                cancelFlag::get);
          }

          @Override
          protected void process(List<Integer> chunks) {
            int latest = chunks.get(chunks.size() - 1);
            progressBar.setValue(latest);
          }

          @Override
          protected void done() {
            runBtn.setEnabled(true);
            cancelBtn.setEnabled(false);
            try {
              RegistrationResult result = get();
              if (cancelFlag.get()) {
                statusLabel.setText(Messages.getString("status.canceled"));
                continueBatch(false);
                return;
              }
              if (result.startDisagreementMm() > UNRELIABLE_MM && !confirmUnreliable(result)) {
                statusLabel.setText(Messages.getString("status.discarded"));
                continueBatch(true);
                return;
              }
              if (hitIterationLimit(result) && !confirmNotConverged()) {
                statusLabel.setText(Messages.getString("status.discarded"));
                return;
              }
              FusionController.applyRegisteredFusion(fixed, moving, result.fixedToMovingLps4x4());
              refreshOverlayButtonsLater();
              progressBar.setValue(100);
              remember(fixed, moving, result.fixedToMovingLps4x4());
              statusLabel.setText(doneText(params, result));
              continueBatch(true);
            } catch (Exception ex) {
              LOGGER.error("3D registration failed", ex);
              showWrapped(failureText(ex));
              continueBatch(true);
            }
          }
        };
    worker.execute();
  }

  /** Mean squares are in HU squared: their root is the typical difference in HU. */
  static String doneText(RegistrationParameters params, RegistrationResult result) {
    if (params.meanSquares()) {
      return Bundles.format(
          Messages.getString("status.done.hu"),
          Math.sqrt(Math.max(0.0, result.finalMetricValue())),
          result.iterations());
    }
    return Bundles.format(
        Messages.getString("status.done"), result.finalMetricValue(), result.iterations());
  }

  private static boolean hitIterationLimit(RegistrationResult result) {
    String stop = result.stopConditionDescription();
    return stop != null && stop.contains("Maximum number of iterations");
  }

  private boolean confirmNotConverged() {
    return JOptionPane.showConfirmDialog(
            this,
            Messages.getString("not.converged"),
            Messages.getString("tool.title"),
            JOptionPane.OK_CANCEL_OPTION,
            JOptionPane.WARNING_MESSAGE)
        == JOptionPane.OK_OPTION;
  }

  private boolean confirmUnreliable(RegistrationResult result) {
    double mm = result.startDisagreementMm();
    String key = mm > FAILED_MM ? "unreliable.failed" : "unreliable";
    String[] options = {Messages.getString("apply.anyway"), Messages.getString("cancel")};
    // Cancel is the default answer: a wrong registration is worse than none
    return JOptionPane.showOptionDialog(
            this,
            Bundles.format(Messages.getString(key), mm),
            Messages.getString("tool.title"),
            JOptionPane.DEFAULT_OPTION,
            JOptionPane.WARNING_MESSAGE,
            null,
            options,
            options[1])
        == 0;
  }

  private boolean confirmOtherPatient() {
    return JOptionPane.showConfirmDialog(
            this,
            Messages.getString("other.patient"),
            Messages.getString("tool.title"),
            JOptionPane.OK_CANCEL_OPTION,
            JOptionPane.WARNING_MESSAGE)
        == JOptionPane.OK_OPTION;
  }

  @Override
  public Component getToolComponent() {
    return this;
  }

  @Override
  protected void changeToolWindowAnchor(CLocation clocation) {
    // Keep the default Docking Frames anchor on the right panel
  }
}
