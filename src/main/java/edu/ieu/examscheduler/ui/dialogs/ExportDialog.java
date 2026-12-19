package edu.ieu.examscheduler.ui.dialogs;

import edu.ieu.examscheduler.data.DataManager;
import edu.ieu.examscheduler.io.ScheduleExporter;
import edu.ieu.examscheduler.model.Schedule;
import javafx.geometry.Insets;
import javafx.scene.control.*;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.stage.FileChooser;
import javafx.stage.Window;

import java.io.File;
import java.util.Optional;

/** Export Schedule Dialog (Design Document 3.6, FR10). Only collects choices; ScheduleExporter does the work. */
public final class ExportDialog {

    private ExportDialog() {
    }

    public static void show(Window owner) {
        DataManager dm = DataManager.getInstance();
        Schedule schedule = dm.getCurrentSchedule();
        if (schedule == null) {
            info(owner, Alert.AlertType.INFORMATION, "No schedule has been generated yet. Please generate a schedule first.");
            return;
        }

        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.initOwner(owner);
        dialog.setResizable(true);
        applyTheme(dialog, owner);
        dialog.setTitle("Export Schedule");
        dialog.setHeaderText("Export the schedule");
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);

        ToggleGroup viewGroup = new ToggleGroup();
        RadioButton byCourse = radio("By Course", "course", viewGroup);
        RadioButton byClassroom = radio("By Classroom", "classroom", viewGroup);
        RadioButton byStudent = radio("By Student", "student", viewGroup);
        RadioButton byDay = radio("By Day", "day", viewGroup);
        byCourse.setSelected(true);

        ToggleGroup formatGroup = new ToggleGroup();
        RadioButton csv = radio("CSV (.csv)", "csv", formatGroup);
        RadioButton pdf = radio("PDF (.pdf)", "pdf", formatGroup);
        csv.setSelected(true);

        TextField path = new TextField();
        path.setPrefColumnCount(28);
        Button browse = new Button("Browse...");
        browse.setOnAction(e -> {
            FileChooser fc = new FileChooser();
            fc.setInitialFileName(defaultName(viewGroup, formatGroup));
            String ext = (String) formatGroup.getSelectedToggle().getUserData();
            fc.getExtensionFilters().add(new FileChooser.ExtensionFilter(ext.toUpperCase() + " files", "*." + ext));
            File f = fc.showSaveDialog(owner);
            if (f != null) {
                path.setText(f.getAbsolutePath());
            }
        });

        GridPane grid = new GridPane();
        grid.setHgap(12);
        grid.setVgap(10);
        grid.setPadding(new Insets(12));
        grid.add(new Label("Schedule view:"), 0, 0);
        grid.add(new HBox(10, byCourse, byClassroom, byStudent, byDay), 1, 0);
        grid.add(new Label("File format:"), 0, 1);
        grid.add(new HBox(10, csv, pdf), 1, 1);
        grid.add(new Label("Destination file:"), 0, 2);
        grid.add(new HBox(8, path, browse), 1, 2);
        dialog.getDialogPane().setContent(grid);

        Optional<ButtonType> answer = dialog.showAndWait();
        if (answer.isEmpty() || answer.get() != ButtonType.OK) {
            return;
        }
        if (path.getText().isBlank()) {
            info(owner, Alert.AlertType.WARNING, "Please choose a destination file.");
            return;
        }
        if (schedule.isOutdated()) {
            Alert c = new Alert(Alert.AlertType.CONFIRMATION,
                    "The data has changed since this schedule was generated. Do you want to export it anyway?",
                    ButtonType.YES, ButtonType.NO);
            c.initOwner(owner);
            c.setResizable(true);
            applyTheme(c, owner);
            Optional<ButtonType> r = c.showAndWait();
            if (r.isEmpty() || r.get() != ButtonType.YES) {
                return;
            }
        }

        String view = (String) viewGroup.getSelectedToggle().getUserData();
        String format = (String) formatGroup.getSelectedToggle().getUserData();
        try {
            // ASSUMPTION: view strings are "course", "classroom", "student", "day" (check with Ali Veysel)
            ScheduleExporter exporter = new ScheduleExporter();
            if (format.equals("csv")) {
                exporter.exportToCSV(schedule, view, path.getText());
            } else {
                exporter.exportToPDF(schedule, view, path.getText());
            }
            info(owner, Alert.AlertType.INFORMATION, "The schedule was exported to " + path.getText() + ".");
        } catch (Exception ex) {
            info(owner, Alert.AlertType.ERROR, "The schedule could not be exported: " + ex.getMessage());
        }
    }

    private static RadioButton radio(String text, String value, ToggleGroup group) {
        RadioButton r = new RadioButton(text);
        r.setUserData(value);
        r.setToggleGroup(group);
        return r;
    }

    private static String defaultName(ToggleGroup view, ToggleGroup format) {
        String v = (String) view.getSelectedToggle().getUserData();
        String f = (String) format.getSelectedToggle().getUserData();
        return "ExamSchedule_By" + Character.toUpperCase(v.charAt(0)) + v.substring(1) + "." + f;
    }

    private static void info(Window owner, Alert.AlertType type, String text) {
        Alert a = new Alert(type, text);
        a.initOwner(owner);
        a.setResizable(true);
        applyTheme(a, owner);
        a.showAndWait();
    }

    private static void applyTheme(Dialog<?> dialog, Window owner) {
        if (dialog == null || owner == null || owner.getScene() == null) {
            return;
        }
        DialogPane pane = dialog.getDialogPane();
        pane.getStylesheets().setAll(owner.getScene().getStylesheets());
        pane.setMinHeight(Region.USE_PREF_SIZE);
    }
}