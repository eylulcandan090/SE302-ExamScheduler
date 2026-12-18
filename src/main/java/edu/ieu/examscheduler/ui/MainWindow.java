package edu.ieu.examscheduler.ui;

import edu.ieu.examscheduler.data.*;
import edu.ieu.examscheduler.model.*;
import edu.ieu.examscheduler.scheduler.*;
import edu.ieu.examscheduler.ui.dialogs.*;
import edu.ieu.examscheduler.ui.help.*;
import edu.ieu.examscheduler.ui.views.*;
import javafx.concurrent.Task;
import javafx.geometry.HPos;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;

/**
 * Main window (Design Document 3.1): menu bar + toolbar on top, optional outdated
 * banner + four view tabs in the centre, messages & logs + statistics panel on the
 * right, status bar at the bottom. It contains NO scheduling logic; it only calls
 * DataManager, CSVImporter, ScheduleGenerator, ScheduleExporter and DatabaseManager.
 */
public class MainWindow {

    private static final DateTimeFormatter LOG_TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final Stage stage;
    private final DatabaseManager db;
    private final DataManager dm = DataManager.getInstance();

    private final BorderPane root = new BorderPane();
    private final Label statusLabel = new Label();
    private final ListView<String> logList = new ListView<>();
    private HBox outdatedBanner;

    private final Label statClassroomsLabel = new Label();
    private final Label statCoursesLabel = new Label();
    private final Label statStudentsLabel = new Label();
    private final Label statPeriodLabel = new Label();
    private final Label statTotalSlotsLabel = new Label();
    private final Label statStatusBadge = new Label();

    private final MenuItem exportItem = new MenuItem("Export...");
    private final Button exportButton = new Button("Export");
    private final List<ScheduleView> views = List.of(
            new CourseView(), new ClassroomView(), new StudentView(), new DayView());

    public MainWindow(Stage stage, DatabaseManager db) {
        this.stage = stage;
        this.db = db;
        buildLayout();
        refreshAll();
        addLog("Application ready (" + dm.getClassrooms().size() + " classrooms, "
                + dm.getCourses().size() + " courses, " + dm.getStudents().size() + " students).");
    }

    public void show() {
        stage.setTitle("Exam Scheduler");

        Scene scene = new Scene(root, 1280, 740);
        if (MainWindow.class.getResource("/light.css") != null) {
            scene.getStylesheets().add(MainWindow.class.getResource("/light.css").toExternalForm());
        }
        stage.setScene(scene);
        stage.show();
    }

    // ------------------------------------------------------------------ layout

    private void buildLayout() {
        // ---- menu bar
        MenuItem importItem = new MenuItem("Import CSV...");
        importItem.setOnAction(e -> doImport());
        exportItem.setOnAction(e -> doExport());
        MenuItem exitItem = new MenuItem("Exit");
        exitItem.setOnAction(e -> stage.close());
        Menu fileMenu = new Menu("File", null, importItem, exportItem, new SeparatorMenuItem(), exitItem);

        MenuItem periodItem = new MenuItem("Exam Period...");
        periodItem.setOnAction(e -> doExamPeriod());
        MenuItem generateItem = new MenuItem("Generate Schedule");
        generateItem.setOnAction(e -> doGenerate());
        Menu scheduleMenu = new Menu("Schedule", null, periodItem, generateItem);

        CheckMenuItem darkModeItem = new CheckMenuItem("Dark Mode");
        darkModeItem.setOnAction(e -> applyTheme(stage.getScene(), darkModeItem.isSelected()));
        Menu viewMenu = new Menu("View", null, darkModeItem);

        MenuBar menuBar = new MenuBar(fileMenu, scheduleMenu, viewMenu, HelpMenu.create(stage));

        // ---- toolbar
        Button importButton = new Button("Import CSV");
        importButton.setOnAction(e -> doImport());
        Button periodButton = new Button("Exam Period");
        periodButton.setOnAction(e -> doExamPeriod());
        Button generateButton = new Button("Generate Schedule");
        generateButton.setOnAction(e -> doGenerate());
        exportButton.setOnAction(e -> doExport());
        Button helpButton = new Button("Help");
        helpButton.setOnAction(e -> HelpMenu.showManual(stage));
        ToolBar toolBar = new ToolBar(importButton, periodButton, generateButton,
                new Separator(), exportButton, new Separator(), helpButton);

        root.setTop(new VBox(menuBar, toolBar));

        // ---- outdated warning banner + view tabs
        TabPane tabs = new TabPane();
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        String[] titles = {"By Course", "By Classroom", "By Student", "By Day"};
        for (int i = 0; i < views.size(); i++) {
            tabs.getTabs().add(new Tab(titles[i], views.get(i)));
        }
        VBox.setVgrow(tabs, Priority.ALWAYS);
        outdatedBanner = buildOutdatedBanner();
        root.setCenter(new VBox(outdatedBanner, tabs));

        // ---- right messages & logs + statistics panel
        root.setRight(buildRightPanel());

        // ---- status bar
        statusLabel.getStyleClass().add("status-bar");
        statusLabel.setMaxWidth(Double.MAX_VALUE);
        statusLabel.setPadding(new Insets(5, 10, 5, 10));
        root.setBottom(statusLabel);
    }

    private HBox buildOutdatedBanner() {
        Label badgeLabel = new Label("!");
        badgeLabel.getStyleClass().add("outdated-banner-badge");
        badgeLabel.setAlignment(Pos.CENTER);
        badgeLabel.setMinSize(20, 20);
        badgeLabel.setPrefSize(20, 20);
        badgeLabel.setMaxSize(20, 20);

        Label messageLabel = new Label(
                "Data or the exam period changed after this schedule was generated. Generate the schedule again.");
        messageLabel.getStyleClass().add("outdated-banner-text");
        messageLabel.setWrapText(true);
        HBox.setHgrow(messageLabel, Priority.ALWAYS);
        messageLabel.setMaxWidth(Double.MAX_VALUE);

        Button regenerateButton = new Button("Regenerate");
        regenerateButton.getStyleClass().add("outdated-banner-button");
        regenerateButton.setMinWidth(Region.USE_PREF_SIZE);
        regenerateButton.setOnAction(e -> doGenerate());

        HBox banner = new HBox(10, badgeLabel, messageLabel, regenerateButton);
        banner.getStyleClass().add("outdated-banner");
        banner.setAlignment(Pos.CENTER_LEFT);
        banner.setPadding(new Insets(8, 12, 8, 12));
        banner.setVisible(false);
        banner.setManaged(false);
        return banner;
    }

    private VBox buildRightPanel() {
        Label logTitle = new Label("Messages & Logs");
        logTitle.getStyleClass().add("log-title");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Button clearButton = new Button("Clear");
        clearButton.getStyleClass().add("log-clear-button");
        clearButton.setOnAction(e -> logList.getItems().clear());

        HBox logHeader = new HBox(8, logTitle, spacer, clearButton);
        logHeader.setAlignment(Pos.CENTER_LEFT);

        logList.getStyleClass().add("log-list");
        logList.setPlaceholder(new Label("No messages yet."));
        logList.setFocusTraversable(false);
        logList.setMinHeight(120);
        logList.setCellFactory(lv -> {
            ListCell<String> cell = new ListCell<String>() {
                @Override
                protected void updateItem(String item, boolean empty) {
                    super.updateItem(item, empty);
                    setText((empty || item == null) ? null : item);
                }
            };
            cell.setWrapText(true);
            cell.prefWidthProperty().bind(lv.widthProperty().subtract(24));
            cell.setMaxWidth(Double.MAX_VALUE);
            return cell;
        });
        VBox.setVgrow(logList, Priority.ALWAYS);

        VBox logSection = new VBox(8, logHeader, logList);
        VBox.setVgrow(logSection, Priority.ALWAYS);

        VBox statsCard = buildStatsCard();

        VBox panel = new VBox(12, logSection, statsCard);
        panel.getStyleClass().add("log-panel");
        panel.setPrefWidth(285);
        panel.setMinWidth(250);
        panel.setMaxWidth(340);
        panel.setPadding(new Insets(10));
        return panel;
    }

    private VBox buildStatsCard() {
        Label statsTitle = new Label("Statistics");
        statsTitle.getStyleClass().add("stats-title");

        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(7);

        ColumnConstraints labelCol = new ColumnConstraints();
        labelCol.setHgrow(Priority.ALWAYS);
        ColumnConstraints valueCol = new ColumnConstraints();
        valueCol.setHalignment(HPos.RIGHT);
        grid.getColumnConstraints().addAll(labelCol, valueCol);

        statClassroomsLabel.getStyleClass().add("stat-value");
        statCoursesLabel.getStyleClass().add("stat-value");
        statStudentsLabel.getStyleClass().add("stat-value");
        statPeriodLabel.getStyleClass().add("stat-value");
        statTotalSlotsLabel.getStyleClass().add("stat-value");
        statStatusBadge.getStyleClass().add("status-badge");

        addStatRow(grid, 0, "Classrooms", statClassroomsLabel);
        addStatRow(grid, 1, "Courses", statCoursesLabel);
        addStatRow(grid, 2, "Students", statStudentsLabel);
        addStatRow(grid, 3, "Exam Period", statPeriodLabel);
        addStatRow(grid, 4, "Total Slots", statTotalSlotsLabel);
        addStatRow(grid, 5, "Schedule", statStatusBadge);

        Button editPeriodButton = new Button("Edit Period");
        editPeriodButton.getStyleClass().add("stats-action-button");
        editPeriodButton.setMaxWidth(Double.MAX_VALUE);
        editPeriodButton.setOnAction(e -> doExamPeriod());

        VBox card = new VBox(10, statsTitle, createDivider(), grid, editPeriodButton);
        card.getStyleClass().add("stats-card");
        card.setMinHeight(Region.USE_PREF_SIZE);
        return card;
    }

    private void addStatRow(GridPane grid, int row, String labelText, Node valueNode) {
        Label keyLabel = new Label(labelText);
        keyLabel.getStyleClass().add("stat-label");
        grid.add(keyLabel, 0, row);
        grid.add(valueNode, 1, row);
    }

    private Region createDivider() {
        Region divider = new Region();
        divider.getStyleClass().add("stats-divider");
        divider.setPrefHeight(1);
        divider.setMinHeight(1);
        divider.setMaxHeight(1);
        return divider;
    }

    /**
     * Refreshes the four views, outdated banner, statistics card, status bar and Export state.
     */
    public void refreshAll() {
        for (ScheduleView v : views) {
            v.refresh();
        }
        Schedule s = dm.getCurrentSchedule();
        exportItem.setDisable(s == null);
        exportButton.setDisable(s == null);

        boolean isOutdated = (s != null && s.isOutdated());
        outdatedBanner.setVisible(isOutdated);
        outdatedBanner.setManaged(isOutdated);

        int classroomsCount = dm.getClassrooms().size();
        int coursesCount = dm.getCourses().size();
        int studentsCount = dm.getStudents().size();

        ExamPeriod p = dm.getExamPeriod();
        String period = (p == null) ? "not defined"
                : p.getNumberOfDays() + " days x " + p.getSlotsPerDay() + " slots";
        String state = (s == null) ? "Not generated" : (s.isOutdated() ? "Outdated" : "Up to date");

        statClassroomsLabel.setText(String.valueOf(classroomsCount));
        statCoursesLabel.setText(String.valueOf(coursesCount));
        statStudentsLabel.setText(String.valueOf(studentsCount));
        statPeriodLabel.setText(p == null ? "Not defined" : period);
        statTotalSlotsLabel.setText(p == null ? "-" : String.valueOf(p.getNumberOfDays() * p.getSlotsPerDay()));

        statStatusBadge.getStyleClass().removeAll("badge-ok", "badge-outdated", "badge-none");
        statStatusBadge.setText(state);
        if (s == null) {
            statStatusBadge.getStyleClass().add("badge-none");
        } else if (s.isOutdated()) {
            statStatusBadge.getStyleClass().add("badge-outdated");
        } else {
            statStatusBadge.getStyleClass().add("badge-ok");
        }

        statusLabel.setText("Classrooms: " + classroomsCount
                + "   |   Courses: " + coursesCount
                + "   |   Students: " + studentsCount
                + "   |   Exam period: " + period
                + "   |   Schedule: " + state);
    }

    // ----------------------------------------------------------------- actions

    private void doImport() {
        ImportDialog.run(stage, db);
        refreshAll();
        addLog("CSV import closed. Current data: " + dm.getClassrooms().size() + " classrooms, "
                + dm.getCourses().size() + " courses, " + dm.getStudents().size() + " students.");
    }

    private void doExamPeriod() {
        ExamPeriodDialog.show(stage, db);
        refreshAll();
        ExamPeriod p = dm.getExamPeriod();
        if (p != null) {
            addLog("Exam period: " + p.getNumberOfDays() + " days x " + p.getSlotsPerDay() + " slots.");
        } else {
            addLog("Exam period dialog closed (not defined yet).");
        }
    }

    private void doExport() {
        addLog("Export clicked (not available yet).");
        Alert info = new Alert(Alert.AlertType.INFORMATION, "Export is not available yet.");
        info.initOwner(stage);
        info.setTitle("Export");
        info.setHeaderText(null);
        info.showAndWait();
    }

    /**
     * Design Document 2.2.1 and 3.7: runs ScheduleGenerator in a background thread.
     */
    private void doGenerate() {
        ExamPeriod period = dm.getExamPeriod();
        if (period == null || dm.getCourses().isEmpty() || dm.getClassrooms().isEmpty()) {
            addLog("Cannot generate: import data and define the exam period first.");
            alert(Alert.AlertType.INFORMATION,
                    "Please import the data and define the exam period before generating a schedule.");
            return;
        }
        if (dm.getCurrentSchedule() != null) {
            Alert confirm = new Alert(Alert.AlertType.CONFIRMATION,
                    "A schedule already exists. Generating a new one replaces it and all manual changes "
                            + "are lost. Do you want to continue?", ButtonType.YES, ButtonType.NO);
            confirm.initOwner(stage);
            Optional<ButtonType> answer = confirm.showAndWait();
            if (answer.isEmpty() || answer.get() != ButtonType.YES) {
                addLog("Schedule generation canceled.");
                return;
            }
        }
        ScheduleGenerator generator = new ScheduleGenerator();
        Task<Schedule> task = new Task<Schedule>() {
            @Override
            protected Schedule call() throws Exception {
                return generator.generateSchedule(period);
            }
        };

        root.setDisable(true);
        statusLabel.setText("Generating schedule, please wait...");
        addLog("Generating schedule...");

        task.setOnSucceeded(e -> {
            root.setDisable(false);
            Schedule result = task.getValue();
            if (result == null) {
                refreshAll();

                List<String> report = generator.getReport();
                String message = "No valid schedule could be found with the current exam period.\n"
                        + (report != null && !report.isEmpty()
                        ? "\n" + String.join("\n", report) + "\n"
                        : "")
                        + "\nThe previous schedule was not changed.";

                addLog("No valid schedule found."
                        + (report != null && !report.isEmpty()
                        ? "\n" + String.join("\n", report)
                        : ""));
                alert(Alert.AlertType.ERROR, message);
                return;
            }
            result.setOutdated(false);
            dm.setCurrentSchedule(result);
            try {
                db.saveSchedule(result);
                addLog("Schedule generated and saved.");
            } catch (Exception ex) {
                addLog("Schedule generated, save failed: " + ex.getMessage());
                alert(Alert.AlertType.ERROR, "The schedule could not be saved: " + ex.getMessage());
            }
            refreshAll();
        });
        task.setOnFailed(e -> {
            root.setDisable(false);
            refreshAll();
            Throwable t = task.getException();
            String err = (t == null ? "unknown error" : t.getMessage());
            addLog("Schedule generation failed: " + err);
            alert(Alert.AlertType.ERROR, "The schedule could not be generated:\n" + err);
        });

        Thread thread = new Thread(task, "schedule-generator");
        thread.setDaemon(true);
        thread.start();
    }

    private void alert(Alert.AlertType type, String text) {
        Alert a = new Alert(type, text);
        a.initOwner(stage);
        a.showAndWait();
    }

    private void addLog(String message) {
        String time = LocalTime.now().format(LOG_TIME_FORMAT);
        logList.getItems().add(0, "[" + time + "] " + message);
        if (logList.getItems().size() > 100) {
            logList.getItems().remove(logList.getItems().size() - 1);
        }
    }

    private void applyTheme(Scene targetScene, boolean dark) {
        if (targetScene == null) {
            return;
        }
        String css = dark ? "/dark.css" : "/light.css";
        if (MainWindow.class.getResource(css) != null) {
            targetScene.getStylesheets().clear();
            targetScene.getStylesheets().add(MainWindow.class.getResource(css).toExternalForm());
            addLog("Theme switched to " + (dark ? "Dark Mode." : "Light Mode."));
        }
    }
}