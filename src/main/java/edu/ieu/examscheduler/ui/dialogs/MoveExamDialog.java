package edu.ieu.examscheduler.ui.dialogs;

import edu.ieu.examscheduler.data.DataManager;
import edu.ieu.examscheduler.data.DatabaseManager;
import edu.ieu.examscheduler.model.Classroom;
import edu.ieu.examscheduler.model.Exam;
import edu.ieu.examscheduler.model.Schedule;
import edu.ieu.examscheduler.model.TimeSlot;
import edu.ieu.examscheduler.scheduler.ExamMover;
import javafx.event.ActionEvent;
import javafx.geometry.Insets;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.SelectionMode;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Region;
import javafx.stage.Window;
import javafx.util.StringConverter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Dialog for moving one exam to another time slot and/or classrooms by hand (FR8).
 * The move is checked by {@link ExamMover}; a move that breaks a mandatory constraint is rejected
 * and the reasons are shown, so the dialog stays open and the schedule is not changed.
 */
public final class MoveExamDialog {

    private MoveExamDialog() {
    }

    /** @return true if an exam was moved and saved. */
    public static boolean show(Window owner, DatabaseManager db) {
        DataManager dm = DataManager.getInstance();
        Schedule schedule = dm.getCurrentSchedule();
        if (schedule == null || schedule.getExams().isEmpty()) {
            info(owner, "There is no schedule yet. Generate a schedule first.");
            return false;
        }

        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.initOwner(owner);
        dialog.setTitle("Move Exam");
        dialog.setHeaderText("Move an exam to another time slot or classroom");
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
        theme(dialog, owner);

        // exam selection
        List<Exam> exams = new ArrayList<>(schedule.getExams());
        exams.sort(Comparator.comparing(e -> e.getCourse().getCourseCode()));
        ComboBox<Exam> examBox = new ComboBox<>();
        examBox.getItems().setAll(exams);
        examBox.setConverter(new StringConverter<>() {
            @Override
            public String toString(Exam e) {
                return e == null ? "" : e.getCourse().getCourseCode()
                        + " (" + e.getCourse().getStudentCount() + " students)";
            }

            @Override
            public Exam fromString(String s) {
                return null;
            }
        });

        // time slot selection
        ComboBox<TimeSlot> slotBox = new ComboBox<>();
        slotBox.getItems().setAll(schedule.getExamPeriod().generateTimeSlots());
        slotBox.setConverter(new StringConverter<>() {
            @Override
            public String toString(TimeSlot t) {
                return slotText(t);
            }

            @Override
            public TimeSlot fromString(String s) {
                return null;
            }
        });

        // classroom selection (several rooms can be chosen with Ctrl)
        ListView<Classroom> roomList = new ListView<>();
        List<Classroom> rooms = new ArrayList<>(dm.getClassrooms());
        rooms.sort(Comparator.comparing(Classroom::getName));
        roomList.getItems().setAll(rooms);
        roomList.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
        roomList.setPrefHeight(180);
        roomList.setCellFactory(lv -> new ListCell<>() {
            @Override
            protected void updateItem(Classroom r, boolean empty) {
                super.updateItem(r, empty);
                setText(empty || r == null ? null : r.getName() + " (capacity " + r.getCapacity() + ")");
            }
        });

        Label current = new Label();
        examBox.valueProperty().addListener((obs, old, e) -> {
            if (e == null) {
                current.setText("");
                return;
            }
            current.setText("Currently: " + slotText(e.getTimeSlot()) + ", "
                    + roomNames(e.getClassrooms()));
            slotBox.setValue(e.getTimeSlot());
            roomList.getSelectionModel().clearSelection();
            for (Classroom r : e.getClassrooms()) {
                roomList.getSelectionModel().select(r);
            }
        });

        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(10);
        grid.setPadding(new Insets(10));
        grid.addRow(0, new Label("Exam:"), examBox);
        grid.add(current, 1, 1);
        grid.addRow(2, new Label("New time slot:"), slotBox);
        grid.addRow(3, new Label("New classroom(s):"), roomList);
        grid.add(new Label("Hold Ctrl to select more than one classroom."), 1, 4);
        dialog.getDialogPane().setContent(grid);

        ExamMover mover = new ExamMover();
        Button ok = (Button) dialog.getDialogPane().lookupButton(ButtonType.OK);
        ok.setText("Move");
        ok.addEventFilter(ActionEvent.ACTION, event -> {
            Exam exam = examBox.getValue();
            if (exam == null) {
                error(owner, "Please select an exam.");
                event.consume();
                return;
            }
            List<Classroom> chosen = new ArrayList<>(roomList.getSelectionModel().getSelectedItems());
            ExamMover.MoveResult result = mover.move(schedule, exam, slotBox.getValue(), chosen);
            if (!result.isMoved()) {
                error(owner, "The exam cannot be moved:\n\n" + result.getMessage());
                event.consume();   // keep the dialog open, the schedule is unchanged
                return;
            }
            try {
                db.saveSchedule(schedule);
            } catch (RuntimeException ex) {
                error(owner, "The exam was moved, but the schedule could not be saved: " + ex.getMessage());
            }
        });

        return dialog.showAndWait().filter(b -> b == ButtonType.OK).isPresent();
    }

    private static String slotText(TimeSlot t) {
        if (t == null) {
            return "-";
        }
        return "Day " + t.getDay() + ", Slot " + t.getSlotNumber() + " (" + t.getStartTime() + ")";
    }

    private static String roomNames(List<Classroom> rooms) {
        List<String> names = new ArrayList<>();
        for (Classroom r : rooms) {
            names.add(r.getName());
        }
        return names.isEmpty() ? "no classroom" : String.join(", ", names);
    }

    private static void info(Window owner, String text) {
        show(owner, Alert.AlertType.INFORMATION, text);
    }

    private static void error(Window owner, String text) {
        show(owner, Alert.AlertType.ERROR, text);
    }

    private static void show(Window owner, Alert.AlertType type, String text) {
        Alert a = new Alert(type, text);
        a.initOwner(owner);
        a.setTitle("Move Exam");
        a.setHeaderText(null);
        theme(a, owner);
        a.showAndWait();
    }

    private static void theme(Dialog<?> d, Window owner) {
        if (owner != null && owner.getScene() != null) {
            d.getDialogPane().getStylesheets().setAll(owner.getScene().getStylesheets());
        }
        d.getDialogPane().setMinHeight(Region.USE_PREF_SIZE);
    }
}
