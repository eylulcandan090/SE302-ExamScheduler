package edu.ieu.examscheduler.ui.dialogs;

import edu.ieu.examscheduler.data.DataManager;
import edu.ieu.examscheduler.data.DatabaseManager;
import edu.ieu.examscheduler.io.CSVImporter;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ChoiceDialog;
import javafx.scene.control.Dialog;
import javafx.scene.control.DialogPane;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Window;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;

/**
 * CSV import workflow (Design Document 2.2.5, 2.2.6 and 3.2):
 * choose kind -> choose file -> confirm replacement -> import + validate ->
 * save -> summary dialog.
 */
public final class ImportDialog {

    private static final CSVImporter IMPORTER = new CSVImporter();

    private enum Kind {
        CLASSROOMS("Classrooms"),
        REGISTRATIONS("Course Registrations"),
        COURSES("Courses (Optional)"),
        STUDENTS("Students (Optional)");

        private final String label;

        Kind(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private ImportDialog() {
    }

    /** @return true if the import ran without throwing an exception (caller should refresh screens). */
    public static boolean run(Window owner, DatabaseManager db) {
        DataManager dm = DataManager.getInstance();

        // 1. kind of file
        ChoiceDialog<Kind> choice = new ChoiceDialog<>(Kind.CLASSROOMS, Kind.values());
        choice.initOwner(owner);
        choice.setTitle("Import CSV");
        choice.setHeaderText("Which kind of file do you want to import?");
        choice.setContentText("File type:");
        applyTheme(choice, owner);
        Optional<Kind> picked = choice.showAndWait();
        if (picked.isEmpty()) {
            return false;
        }
        Kind kind = picked.get();

        // 2. file chooser
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Select the " + kind + " file");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("CSV files (*.csv)", "*.csv"));
        File file = chooser.showOpenDialog(owner);
        if (file == null) {
            return false;
        }

        // 3. confirm replacement if data of this kind already exists
        if (existingCount(dm, kind) > 0 && !confirmReplace(owner, dm, kind)) {
            return false;
        }

        // 4. import + validate (CSVImporter updates DataManager and marks schedule outdated when valid)
        List<String> messages = new ArrayList<>();
        try {
            load(IMPORTER, dm, kind, file.getAbsolutePath(), messages);
            messages.addAll(IMPORTER.validateImportData(dm));
        } catch (Exception ex) {
            Alert error = new Alert(Alert.AlertType.ERROR,
                    "The file could not be imported. The existing data was not changed.\n\n" + ex.getMessage());
            error.initOwner(owner);
            error.setResizable(true);
            applyTheme(error, owner);
            error.showAndWait();
            return false;
        }
        messages = new ArrayList<>(new LinkedHashSet<>(messages));
        int currentCount = existingCount(dm, kind);

        // 5. save (CSVImporter already calls dm.markScheduleOutdated() when records change)
        try {
            db.saveAllData(dm);
        } catch (Exception ex) {
            messages.add("The data could not be saved: " + ex.getMessage()
                    + " The changes are kept in the application and will be saved with the next change.");
        }

        // 6. summary
        showSummary(owner, kind, file.getName(), currentCount, messages);
        return true;
    }

    // ----------------------------------------------------------------- helpers

    private static int existingCount(DataManager dm, Kind kind) {
        return switch (kind) {
            case CLASSROOMS -> dm.getClassrooms().size();
            case STUDENTS -> dm.getStudents().size();
            case COURSES, REGISTRATIONS -> dm.getCourses().size();
        };
    }

    private static boolean confirmReplace(Window owner, DataManager dm, Kind kind) {
        String text = "The existing " + existingCount(dm, kind) + " records of type \"" + kind
                + "\" will be replaced.";
        if (dm.getCurrentSchedule() != null) {
            text += " The current exam schedule will be marked as outdated, or deleted if it uses data "
                    + "that is not in the new file.";
        }
        text += " Do you want to continue?";
        Alert a = new Alert(Alert.AlertType.CONFIRMATION, text, ButtonType.YES, ButtonType.NO);
        a.initOwner(owner);
        a.setHeaderText("Replace existing data?");
        applyTheme(a, owner);
        Optional<ButtonType> r = a.showAndWait();
        return r.isPresent() && r.get() == ButtonType.YES;
    }

    private static void load(CSVImporter importer, DataManager dm, Kind kind, String path, List<String> messages) {
        List<String> importMessages = switch (kind) {
            case CLASSROOMS -> importer.importClassrooms(path, dm);
            case COURSES -> importer.importCourses(path, dm);
            case STUDENTS -> importer.importStudents(path, dm);
            case REGISTRATIONS -> importer.importAttendanceLists(path, dm);
        };
        messages.addAll(importMessages);
    }

    private static void showSummary(Window owner, Kind kind, String fileName, int currentCount, List<String> messages) {
        Alert summary = new Alert(Alert.AlertType.INFORMATION);
        summary.initOwner(owner);
        summary.setTitle("Import Summary");
        summary.setHeaderText(kind + " (" + fileName + "): " + currentCount + " record(s) in app, "
                + messages.size() + " message(s)");
        summary.setResizable(true);
        applyTheme(summary, owner);

        TextArea area = new TextArea(messages.isEmpty()
                ? "No problems were found."
                : String.join("\n", messages));
        area.setEditable(false);
        area.setWrapText(true);
        area.setPrefRowCount(12);
        area.setPrefColumnCount(60);
        GridPaneHelper.grow(area);

        Label note = new Label("Rejected records are not used for scheduling until they are corrected. "
                + "To correct them, fix the file and import it again.");
        note.setWrapText(true);

        VBox box = new VBox(8, area, note);
        summary.getDialogPane().setContent(box);
        summary.showAndWait();
    }

    private static void applyTheme(Dialog<?> dialog, Window owner) {
        if (dialog == null || owner == null || owner.getScene() == null) {
            return;
        }
        DialogPane pane = dialog.getDialogPane();
        pane.getStylesheets().setAll(owner.getScene().getStylesheets());
        pane.setMinHeight(Region.USE_PREF_SIZE);
    }

    /** Tiny helper so the text area fills the dialog. */
    private static final class GridPaneHelper {
        static void grow(TextArea a) {
            a.setMaxWidth(Double.MAX_VALUE);
            a.setMaxHeight(Double.MAX_VALUE);
            VBox.setVgrow(a, Priority.ALWAYS);
        }
    }
}