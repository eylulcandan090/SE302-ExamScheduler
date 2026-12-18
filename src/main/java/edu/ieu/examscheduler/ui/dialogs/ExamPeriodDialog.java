package edu.ieu.examscheduler.ui.dialogs;

import edu.ieu.examscheduler.data.*;
import edu.ieu.examscheduler.model.*;
import javafx.event.ActionEvent;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.geometry.VPos;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Exam Period Configuration Dialog (Design Document 3.3, FR2).
 * Number of days, slots per day, and one HH:MM start time per slot (strictly increasing).
 */
public final class ExamPeriodDialog {

    private ExamPeriodDialog() {
    }

    /** @return true if a new exam period was saved. */
    public static boolean show(Window owner, DatabaseManager db) {
        DataManager dm = DataManager.getInstance();
        ExamPeriod current = dm.getExamPeriod();
        boolean dark = isDarkTheme(owner);

        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.initOwner(owner);
        dialog.setResizable(true);
        applyTheme(dialog, owner);

        dialog.setTitle("Exam Period");
        dialog.setHeaderText("Define the exam period");
        ButtonType saveType = new ButtonType("Save", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(saveType, ButtonType.CANCEL);

        int startDays = current == null ? 5 : current.getNumberOfDays();
        int startSlots = current == null ? 4 : current.getSlotsPerDay();

        Spinner<Integer> daysSpinner = new Spinner<>(1, 60, startDays);
        Spinner<Integer> slotsSpinner = new Spinner<>(1, 12, startSlots);
        daysSpinner.setEditable(true);
        slotsSpinner.setEditable(true);

        VBox timesBox = new VBox(6);
        timesBox.setPadding(new Insets(6, 10, 6, 6));
        List<TextField> timeFields = new ArrayList<>();
        List<String> previous = new ArrayList<>();
        if (current != null) {
            for (LocalTime t : current.getSlotStartTimes()) {
                previous.add(t.toString());
            }
        }
        rebuildTimeFields(timesBox, timeFields, startSlots, previous);
        slotsSpinner.valueProperty().addListener((obs, old, n) -> {
            if (n == null) {
                return;
            }
            List<String> keep = new ArrayList<>();
            timeFields.forEach(f -> keep.add(f.getText()));
            rebuildTimeFields(timesBox, timeFields, n, keep);
        });

        ScrollPane timesScroll = new ScrollPane(timesBox);
        timesScroll.setFitToWidth(true);
        timesScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        timesScroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        timesScroll.setPrefViewportHeight(210);
        timesScroll.setPrefViewportWidth(210);
        timesScroll.setPrefHeight(215);
        timesScroll.setMinHeight(120);
        timesScroll.setMinWidth(210);
        timesScroll.setMaxWidth(Double.MAX_VALUE);
        timesScroll.setMaxHeight(Double.MAX_VALUE);
        timesScroll.setStyle("-fx-border-color: " + (dark ? "#3f3f46" : "#d6d3d1")
                + "; -fx-border-radius: 6; -fx-background-radius: 6;");

        Label timesLabel = new Label("Slot start times (HH:MM):");
        GridPane.setValignment(timesLabel, VPos.TOP);
        timesLabel.setPadding(new Insets(10, 0, 0, 0));

        Label error = new Label();
        error.setStyle("-fx-text-fill: " + (dark ? "#f87171" : "#b00020") + ";");
        error.setWrapText(true);
        error.setMaxWidth(Double.MAX_VALUE);
        error.setMinHeight(Region.USE_PREF_SIZE);

        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(10);
        grid.setPadding(new Insets(12));
        grid.addRow(0, new Label("Number of days:"), daysSpinner);
        grid.addRow(1, new Label("Slots per day:"), slotsSpinner);
        grid.add(timesLabel, 0, 2);
        grid.add(timesScroll, 1, 2);
        GridPane.setVgrow(timesScroll, Priority.ALWAYS);
        GridPane.setHgrow(timesScroll, Priority.ALWAYS);
        grid.add(error, 0, 3, 2, 1);
        dialog.getDialogPane().setContent(grid);

        // validation: keep the dialog open when something is wrong
        Node saveButton = dialog.getDialogPane().lookupButton(saveType);
        final ExamPeriod[] result = new ExamPeriod[1];
        saveButton.addEventFilter(ActionEvent.ACTION, ev -> {
            daysSpinner.increment(0); // commits typed text
            slotsSpinner.increment(0);
            int days = daysSpinner.getValue();
            int slots = slotsSpinner.getValue();
            List<LocalTime> times = new ArrayList<>();
            try {
                for (int i = 0; i < timeFields.size(); i++) {
                    times.add(LocalTime.parse(normalize(timeFields.get(i).getText())));
                }
            } catch (DateTimeParseException ex) {
                error.setText("All start times must be in HH:MM format, for example 09:00.");
                ev.consume();
                return;
            }
            for (int i = 1; i < times.size(); i++) {
                if (!times.get(i).isAfter(times.get(i - 1))) {
                    error.setText("Start times must be strictly increasing within a day.");
                    ev.consume();
                    return;
                }
            }

            result[0] = new ExamPeriod(days, slots, times);
        });

        Optional<ButtonType> answer = dialog.showAndWait();
        if (answer.isEmpty() || answer.get() != saveType || result[0] == null) {
            return false;
        }

        dm.setExamPeriod(result[0]);
        dm.markScheduleOutdated();
        try {
            db.saveAllData(dm);
        } catch (Exception ex) {
            Alert a = new Alert(Alert.AlertType.ERROR, "The data could not be saved: " + ex.getMessage()
                    + "\nThe changes are kept in the application and will be saved with the next change.");
            a.initOwner(owner);
            a.setResizable(true);
            applyTheme(a, owner);
            a.showAndWait();
        }
        return true;
    }

    private static void rebuildTimeFields(VBox box, List<TextField> fields, int count, List<String> keep) {
        fields.clear();
        box.getChildren().clear();
        for (int i = 0; i < count; i++) {
            String text = i < keep.size() ? keep.get(i) : LocalTime.of(9, 0).plusHours(2L * i).toString();
            TextField f = new TextField(text);
            f.setPrefColumnCount(6);
            Label slotLabel = new Label("Slot " + (i + 1) + ":");
            slotLabel.setMinWidth(52);
            HBox row = new HBox(8, slotLabel, f);
            row.setAlignment(Pos.CENTER_LEFT);
            box.getChildren().add(row);
            fields.add(f);
        }
    }

    /** Accepts "9:00" as well as "09:00". */
    private static String normalize(String s) {
        String t = s == null ? "" : s.trim();
        return t.matches("\\d:\\d\\d") ? "0" + t : t;
    }

    private static void applyTheme(Dialog<?> dialog, Window owner) {
        if (dialog == null || owner == null || owner.getScene() == null) {
            return;
        }
        DialogPane pane = dialog.getDialogPane();
        pane.getStylesheets().setAll(owner.getScene().getStylesheets());
        pane.setMinHeight(Region.USE_PREF_SIZE);
    }

    private static boolean isDarkTheme(Window owner) {
        if (owner == null || owner.getScene() == null) {
            return false;
        }
        for (String sheet : owner.getScene().getStylesheets()) {
            if (sheet != null && sheet.contains("dark.css")) {
                return true;
            }
        }
        return false;
    }
}