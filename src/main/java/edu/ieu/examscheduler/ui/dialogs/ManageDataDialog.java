package edu.ieu.examscheduler.ui.dialogs;

import edu.ieu.examscheduler.data.DataEditor;
import edu.ieu.examscheduler.data.DataManager;
import edu.ieu.examscheduler.data.DatabaseManager;
import edu.ieu.examscheduler.model.Classroom;
import edu.ieu.examscheduler.model.Course;
import edu.ieu.examscheduler.model.Student;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.geometry.Insets;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ChoiceDialog;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputDialog;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Manual data management (FR9): four tabs for classrooms, courses, students and registrations,
 * each with a searchable list and Add, Edit and Delete buttons.
 * Every confirmed change marks the schedule as outdated and is saved to the database.
 */
public final class ManageDataDialog {

    private final Window owner;
    private final DatabaseManager db;
    private final DataManager dm = DataManager.getInstance();
    private final DataEditor editor = new DataEditor();
    private final List<Runnable> refreshers = new ArrayList<>();
    private boolean changed;

    private ManageDataDialog(Window owner, DatabaseManager db) {
        this.owner = owner;
        this.db = db;
    }

    /** @return true if at least one change was made. */
    public static boolean show(Window owner, DatabaseManager db) {
        return new ManageDataDialog(owner, db).open();
    }

    private boolean open() {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.initOwner(owner);
        dialog.setTitle("Manage Data");
        dialog.setHeaderText("Add, edit or delete classrooms, courses, students and registrations");
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
        theme(dialog);

        TabPane tabs = new TabPane(classroomTab(), courseTab(), studentTab(), registrationTab());
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        tabs.setPrefSize(560, 460);
        dialog.getDialogPane().setContent(tabs);

        refreshAll();
        dialog.showAndWait();
        return changed;
    }

    // ------------------------------------------------------------------ tabs

    private Tab classroomTab() {
        Supplier<List<String>> items = () -> dm.getClassrooms().stream()
                .map(r -> r.getName() + " (capacity " + r.getCapacity() + ")").sorted().toList();
        ListPanel panel = new ListPanel("classroom", items);

        panel.add.setOnAction(e -> {
            String[] values = askClassroom("Add Classroom", "", "");
            if (values != null) {
                apply(editor.addClassroom(values[0], parse(values[1])));
            }
        });
        panel.edit.setOnAction(e -> {
            String name = nameOf(panel.selected());
            Classroom room = editor.findClassroom(name);
            if (room == null) {
                return;
            }
            String[] values = askClassroom("Edit Classroom", room.getName(), String.valueOf(room.getCapacity()));
            if (values != null) {
                apply(editor.editClassroomCapacity(room.getName(), parse(values[1])));
            }
        });
        panel.delete.setOnAction(e -> {
            String name = nameOf(panel.selected());
            if (name == null || !confirmDelete("classroom " + name, editor.isClassroomInSchedule(name))) {
                return;
            }
            apply(editor.deleteClassroom(name));
        });
        return new Tab("Classrooms", panel.box);
    }

    private Tab courseTab() {
        Supplier<List<String>> items = () -> dm.getCourses().stream()
                .map(Course::getCourseCode).sorted().toList();
        ListPanel panel = new ListPanel("course", items);

        panel.add.setOnAction(e -> ask("Add Course", "Course code:", "")
                .ifPresent(code -> apply(editor.addCourse(code))));
        panel.edit.setOnAction(e -> {
            String code = panel.selected();
            if (code == null) {
                return;
            }
            ask("Rename Course", "New course code:", code).ifPresent(newCode -> {
                if (!newCode.strip().equals(code) && editor.isCourseInSchedule(code)
                        && !confirmDiscard("Renaming course " + code)) {
                    return;
                }
                apply(editor.renameCourse(code, newCode));
            });
        });
        panel.delete.setOnAction(e -> {
            String code = panel.selected();
            if (code == null || !confirmDelete("course " + code, editor.isCourseInSchedule(code))) {
                return;
            }
            apply(editor.deleteCourse(code));
        });
        return new Tab("Courses", panel.box);
    }

    private Tab studentTab() {
        Supplier<List<String>> items = () -> dm.getStudents().stream()
                .map(Student::getStudentId).sorted().toList();
        ListPanel panel = new ListPanel("student", items);

        panel.add.setOnAction(e -> ask("Add Student", "Student ID:", "")
                .ifPresent(id -> apply(editor.addStudent(id))));
        panel.edit.setOnAction(e -> {
            String id = panel.selected();
            if (id == null) {
                return;
            }
            ask("Rename Student", "New student ID:", id).ifPresent(newId -> {
                if (!newId.strip().equals(id) && editor.isStudentInSchedule(id)
                        && !confirmDiscard("Renaming student " + id)) {
                    return;
                }
                apply(editor.renameStudent(id, newId));
            });
        });
        panel.delete.setOnAction(e -> {
            String id = panel.selected();
            if (id == null || !confirmDelete("student " + id, editor.isStudentInSchedule(id))) {
                return;
            }
            apply(editor.deleteStudent(id));
        });
        return new Tab("Students", panel.box);
    }

    private Tab registrationTab() {
        ComboBox<String> courseBox = new ComboBox<>();
        courseBox.setPromptText("Select a course");
        courseBox.setMaxWidth(Double.MAX_VALUE);

        Supplier<List<String>> items = () -> {
            Course c = editor.findCourse(courseBox.getValue());
            return c == null ? List.of()
                    : c.getRegisteredStudents().stream().map(Student::getStudentId).sorted().toList();
        };
        ListPanel panel = new ListPanel("student", items);
        panel.add.setText("Add Student");
        panel.edit.setVisible(false);
        panel.edit.setManaged(false);
        panel.delete.setText("Remove");
        panel.box.getChildren().add(0, courseBox);

        courseBox.valueProperty().addListener((obs, old, v) -> panel.reload());
        refreshers.add(() -> {
            String selected = courseBox.getValue();
            courseBox.getItems().setAll(dm.getCourses().stream().map(Course::getCourseCode).sorted().toList());
            if (selected != null && courseBox.getItems().contains(selected)) {
                courseBox.setValue(selected);
            } else {
                courseBox.setValue(null);
            }
        });

        panel.add.setOnAction(e -> {
            Course course = editor.findCourse(courseBox.getValue());
            if (course == null) {
                error("Please select a course first.");
                return;
            }
            List<String> free = dm.getStudents().stream()
                    .filter(s -> !course.getRegisteredStudents().contains(s))
                    .map(Student::getStudentId).sorted().toList();
            if (free.isEmpty()) {
                error("All students are already registered to " + course.getCourseCode() + ".");
                return;
            }
            ChoiceDialog<String> choice = new ChoiceDialog<>(free.get(0), free);
            choice.initOwner(owner);
            choice.setTitle("Add Registration");
            choice.setHeaderText("Register a student to " + course.getCourseCode());
            choice.setContentText("Student:");
            theme(choice);
            choice.showAndWait().ifPresent(id -> apply(editor.addRegistration(course.getCourseCode(), id)));
        });
        panel.delete.setOnAction(e -> {
            String id = panel.selected();
            String code = courseBox.getValue();
            if (id == null || code == null) {
                return;
            }
            apply(editor.removeRegistration(code, id));
        });
        return new Tab("Registrations", panel.box);
    }

    // --------------------------------------------------------------- actions

    /** Shows the error, or saves the change and refreshes all tabs. */
    private void apply(String error) {
        if (error != null) {
            error(error);
            return;
        }
        changed = true;
        try {
            db.saveAllData(dm);
        } catch (RuntimeException ex) {
            error("The change was made, but it could not be saved: " + ex.getMessage());
        }
        refreshAll();
    }

    private void refreshAll() {
        for (Runnable r : refreshers) {
            r.run();
        }
    }

    private boolean confirmDelete(String what, boolean usedBySchedule) {
        String text = "Do you want to delete " + what + "?";
        if (usedBySchedule) {
            text += "\n\nIt is used by the current schedule, so the schedule will be discarded "
                    + "and you will have to generate a new one.";
        } else if (dm.getCurrentSchedule() != null) {
            text += "\n\nThe current schedule will be marked as outdated.";
        }
        return confirm(text);
    }

    private boolean confirmDiscard(String what) {
        return confirm(what + " changes the current schedule, so the schedule will be discarded "
                + "and you will have to generate a new one. Do you want to continue?");
    }

    // --------------------------------------------------------------- inputs

    private Optional<String> ask(String title, String label, String value) {
        TextInputDialog d = new TextInputDialog(value);
        d.initOwner(owner);
        d.setTitle(title);
        d.setHeaderText(null);
        d.setContentText(label);
        theme(d);
        return d.showAndWait();
    }

    /** @return {name, capacity} or null if cancelled. */
    private String[] askClassroom(String title, String name, String capacity) {
        Dialog<ButtonType> d = new Dialog<>();
        d.initOwner(owner);
        d.setTitle(title);
        d.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
        theme(d);

        TextField nameField = new TextField(name);
        nameField.setDisable(!name.isEmpty());   // the name of an existing room is its key
        TextField capField = new TextField(capacity);
        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(10);
        grid.setPadding(new Insets(10));
        grid.addRow(0, new Label("Name:"), nameField);
        grid.addRow(1, new Label("Capacity:"), capField);
        d.getDialogPane().setContent(grid);

        Optional<ButtonType> answer = d.showAndWait();
        if (answer.isEmpty() || answer.get() != ButtonType.OK) {
            return null;
        }
        return new String[] {nameField.getText(), capField.getText()};
    }

    private static int parse(String text) {
        try {
            return Integer.parseInt(text.strip());
        } catch (NumberFormatException | NullPointerException ex) {
            return -1;   // rejected by DataEditor as "must be a positive number"
        }
    }

    private static String nameOf(String listText) {
        if (listText == null) {
            return null;
        }
        int i = listText.indexOf(" (capacity");
        return i < 0 ? listText : listText.substring(0, i);
    }

    // --------------------------------------------------------------- alerts

    private boolean confirm(String text) {
        Alert a = new Alert(Alert.AlertType.CONFIRMATION, text, ButtonType.YES, ButtonType.NO);
        a.initOwner(owner);
        a.setTitle("Manage Data");
        a.setHeaderText(null);
        theme(a);
        return a.showAndWait().filter(b -> b == ButtonType.YES).isPresent();
    }

    private void error(String text) {
        Alert a = new Alert(Alert.AlertType.ERROR, text);
        a.initOwner(owner);
        a.setTitle("Manage Data");
        a.setHeaderText(null);
        theme(a);
        a.showAndWait();
    }

    private void theme(Dialog<?> d) {
        if (owner != null && owner.getScene() != null) {
            d.getDialogPane().getStylesheets().setAll(owner.getScene().getStylesheets());
        }
        d.getDialogPane().setMinHeight(Region.USE_PREF_SIZE);
    }

    // ------------------------------------------------------------ list panel

    /** A search field, a list and Add / Edit / Delete buttons. */
    private final class ListPanel {
        final VBox box;
        final Button add = new Button("Add");
        final Button edit = new Button("Edit");
        final Button delete = new Button("Delete");
        private final ObservableList<String> all = FXCollections.observableArrayList();
        private final ListView<String> list = new ListView<>();
        private final Supplier<List<String>> items;

        ListPanel(String itemName, Supplier<List<String>> items) {
            this.items = items;
            TextField search = new TextField();
            search.setPromptText("Search " + itemName + "...");
            FilteredList<String> filtered = new FilteredList<>(all, s -> true);
            list.setItems(filtered);
            search.textProperty().addListener((obs, old, text) -> {
                String q = text == null ? "" : text.strip().toLowerCase(Locale.ROOT);
                filtered.setPredicate(s -> q.isEmpty() || s.toLowerCase(Locale.ROOT).contains(q));
            });
            HBox buttons = new HBox(8, add, edit, delete);
            box = new VBox(8, search, list, buttons);
            box.setPadding(new Insets(10));
            VBox.setVgrow(list, Priority.ALWAYS);
            refreshers.add(this::reload);
        }

        void reload() {
            all.setAll(items.get());
        }

        String selected() {
            return list.getSelectionModel().getSelectedItem();
        }
    }
}