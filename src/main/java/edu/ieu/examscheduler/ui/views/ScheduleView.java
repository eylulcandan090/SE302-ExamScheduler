package edu.ieu.examscheduler.ui.views;

import java.util.Locale;
import edu.ieu.examscheduler.model.*;
import edu.ieu.examscheduler.data.*;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.geometry.Insets;
import javafx.scene.control.*;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * Common layout of the four schedule views (Design Document 2.2.9 and 3.4):
 * left panel = searchable item list, centre = outdated warning bar + table.
 * Subclasses only decide WHICH items are listed and WHICH rows a selected item produces.
 * All views are read-only.
 */
public abstract class ScheduleView extends BorderPane {

    public static final String NO_SCHEDULE = "No schedule has been generated yet. Please generate a schedule first.";

    protected final DataManager dm = DataManager.getInstance();

    private final ListView<String> itemList = new ListView<>();
    private final TextField search = new TextField();
    private final TableView<List<String>> table = new TableView<>();
    private final Label warningBar = new Label(
            "The data or the exam period has changed since this schedule was generated. "
                    + "Please generate the schedule again.");
    private final Label placeholder = new Label();
    private final ObservableList<String> allItems = FXCollections.observableArrayList();
    private final FilteredList<String> filtered = new FilteredList<>(allItems, s -> true);

    protected ScheduleView(String itemLabel, String... columns) {
        // left panel
        search.setPromptText("Search " + itemLabel + "...");
        itemList.setItems(filtered);
        VBox left = new VBox(6, search, itemList);
        left.setPadding(new Insets(8));
        left.setPrefWidth(230);
        VBox.setVgrow(itemList, Priority.ALWAYS);
        setLeft(left);

        // table
        for (int i = 0; i < columns.length; i++) {
            final int index = i;
            TableColumn<List<String>, String> col = new TableColumn<>(columns[i]);
            col.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().get(index)));
            col.setSortable(false);
            table.getColumns().add(col);
        }
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setPlaceholder(placeholder);

        warningBar.setWrapText(true);
        warningBar.setMaxWidth(Double.MAX_VALUE);
        warningBar.setPadding(new Insets(8));
        warningBar.setStyle("-fx-background-color: #ffe08a; -fx-text-fill: #5c4300; -fx-font-weight: bold;");
        warningBar.setVisible(false);
        warningBar.setManaged(false);

        VBox center = new VBox(warningBar, table);
        VBox.setVgrow(table, Priority.ALWAYS);
        setCenter(center);

        // behaviour
        search.textProperty().addListener((obs, old, text) -> {
            String q = text == null ? "" : text.trim().toLowerCase(Locale.ROOT);
            filtered.setPredicate(s -> q.isEmpty() || s.toLowerCase(Locale.ROOT).contains(q));
        });
        itemList.getSelectionModel().selectedItemProperty().addListener((obs, old, item) -> showRows());
    }

    // ---------------------------------------------------------- to be provided

    /** The (sorted) items shown in the left panel. */
    protected abstract List<String> loadItems();

    /** The table rows for the selected item; every row has one String per column. */
    protected abstract List<List<String>> rowsFor(String item, Schedule schedule);

    /** Text shown when the selected item has no rows. */
    protected String emptyMessage() {
        return "No rows to show.";
    }

    // ------------------------------------------------------------------ public

    /** Reloads the list and the table from the DataManager. Called after every change. */
    public void refresh() {
        String selected = itemList.getSelectionModel().getSelectedItem();
        allItems.setAll(loadItems());
        if (selected != null && allItems.contains(selected)) {
            itemList.getSelectionModel().select(selected);
        } else if (!allItems.isEmpty()) {
            itemList.getSelectionModel().selectFirst();
        }
        showRows();
    }

    // ----------------------------------------------------------------- private

    private void showRows() {
        Schedule schedule = dm.getCurrentSchedule();
        String item = itemList.getSelectionModel().getSelectedItem();

        boolean outdated = schedule != null && schedule.isOutdated();
        warningBar.setVisible(outdated);
        warningBar.setManaged(outdated);

        table.getItems().clear();
        if (schedule == null) {
            placeholder.setText(NO_SCHEDULE);
            return;
        }
        if (item == null) {
            placeholder.setText("Select an item from the list.");
            return;
        }
        placeholder.setText(emptyMessage());
        table.getItems().setAll(rowsFor(item, schedule));
    }

    // ----------------------------------------------------------------- helpers

    protected static List<String> row(Object... cells) {
        List<String> r = new ArrayList<>();
        Arrays.stream(cells).forEach(c -> r.add(String.valueOf(c)));
        return r;
    }

    /** Orders exams chronologically (day, then slot). */
    protected static final Comparator<Exam> BY_TIME = Comparator
            .comparingInt((Exam e) -> e.getTimeSlot().getDay())
            .thenComparingInt(e -> e.getTimeSlot().getSlotNumber());

    /** Number of students of the exam that are seated in the given classroom (seating map). */
    protected static int studentsIn(Exam exam, Classroom room) {
        int n = 0;
        for (Student s : exam.getCourse().getRegisteredStudents()) {
            if (room.equals(exam.getClassroomOf(s))) {
                n++;
            }
        }
        return n;
    }

    protected static boolean sameSlot(TimeSlot a, TimeSlot b) {
        return a.getDay() == b.getDay() && a.getSlotNumber() == b.getSlotNumber();
    }
}
