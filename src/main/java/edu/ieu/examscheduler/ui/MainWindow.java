package edu.ieu.examscheduler.ui;

import edu.ieu.examscheduler.data.*;
import edu.ieu.examscheduler.model.*;
import edu.ieu.examscheduler.scheduler.*;
import edu.ieu.examscheduler.ui.dialogs.*;
import edu.ieu.examscheduler.ui.help.*;
import edu.ieu.examscheduler.ui.views.*;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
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
 * Main window: menu bar + toolbar on top, card-based dashboard body in the centre
 * (KPI summary cards, full-width schedule tabs card with optional outdated banner,
 * and collapsible Messages & Logs console card). It contains NO scheduling logic;
 * it only calls DataManager, CSVImporter, ScheduleGenerator, ScheduleExporter and
 * DatabaseManager.
 */
public class MainWindow {

    private static final DateTimeFormatter LOG_TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final Stage stage;
    private final DatabaseManager db;
    private final DataManager dm = DataManager.getInstance();

    private final BorderPane root = new BorderPane();
    private final ListView<String> logList = new ListView<>();
    private final Label consoleLatestLabel = new Label("No messages yet.");
    private final Button clearLogsButton = new Button("Clear");
    private final Button consoleToggleButton = new Button();
    private boolean consoleExpanded = false;

    private HBox outdatedBanner;

    private final Label kpiClassroomsValue = new Label("0");
    private final Label kpiCoursesValue = new Label("0");
    private final Label kpiStudentsValue = new Label("0");
    private final Label kpiPeriodValue = new Label("Not defined");
    private final Label kpiPeriodSubLabel = new Label("Set days and slots");
    private final Label kpiStatusBadge = new Label("Not generated");
    private final Label kpiStatusSubLabel = new Label("Run Generate Schedule");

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
        stage.setMinWidth(980);
        stage.setMinHeight(640);

        Scene scene = new Scene(root, 1280, 760);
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
        MenuItem manageItem = new MenuItem("Manage Data...");
        manageItem.setOnAction(e -> doManageData());
        MenuItem exitItem = new MenuItem("Exit");
        exitItem.setOnAction(e -> stage.close());
        Menu fileMenu = new Menu("File", null, importItem, manageItem, exportItem, new SeparatorMenuItem(), exitItem);

        MenuItem periodItem = new MenuItem("Exam Period...");
        periodItem.setOnAction(e -> doExamPeriod());
        MenuItem generateItem = new MenuItem("Generate Schedule");
        generateItem.setOnAction(e -> doGenerate());
        MenuItem moveItem = new MenuItem("Move Exam...");
        moveItem.setOnAction(e -> doMoveExam());
        Menu scheduleMenu = new Menu("Schedule", null, periodItem, generateItem, moveItem);

        CheckMenuItem darkModeItem = new CheckMenuItem("Dark Mode");
        darkModeItem.setOnAction(e -> applyTheme(stage.getScene(), darkModeItem.isSelected()));
        Menu viewMenu = new Menu("View", null, darkModeItem);

        MenuBar menuBar = new MenuBar(fileMenu, scheduleMenu, viewMenu, HelpMenu.create(stage));

        // ---- toolbar (all burnt orange buttons preserved)
        Button importButton = new Button("Import CSV");
        importButton.setOnAction(e -> doImport());
        Button manageButton = new Button("Manage Data");
        manageButton.setOnAction(e -> doManageData());
        Button periodButton = new Button("Exam Period");
        periodButton.setOnAction(e -> doExamPeriod());
        Button generateButton = new Button("Generate Schedule");
        generateButton.setOnAction(e -> doGenerate());
        exportButton.setOnAction(e -> doExport());
        Button helpButton = new Button("Help");
        helpButton.setOnAction(e -> HelpMenu.showManual(stage));
        ToolBar toolBar = new ToolBar(importButton, manageButton, periodButton, generateButton,
                new Separator(), exportButton, new Separator(), helpButton);

        root.setTop(new VBox(menuBar, toolBar));

        // ---- card-based dashboard body
        GridPane kpiRow = buildKpiRow();
        VBox workspaceCard = buildWorkspaceCard();
        VBox consoleCard = buildConsoleCard();
        VBox.setVgrow(workspaceCard, Priority.ALWAYS);

        VBox dashboardBody = new VBox(12, kpiRow, workspaceCard, consoleCard);
        dashboardBody.getStyleClass().add("dashboard-body");
        dashboardBody.setPadding(new Insets(12));
        root.setCenter(dashboardBody);
    }

    private GridPane buildKpiRow() {
        GridPane grid = new GridPane();
        grid.setHgap(12);

        double[] widths = {18, 18, 18, 26, 20};
        for (double w : widths) {
            ColumnConstraints col = new ColumnConstraints();
            col.setPercentWidth(w);
            col.setHgrow(Priority.ALWAYS);
            grid.getColumnConstraints().add(col);
        }

        VBox classroomsCard = buildMetricCard("CLASSROOMS", kpiClassroomsValue, "Loaded rooms");
        VBox coursesCard = buildMetricCard("COURSES", kpiCoursesValue, "Loaded courses");
        VBox studentsCard = buildMetricCard("STUDENTS", kpiStudentsValue, "Enrolled students");
        VBox periodCard = buildPeriodCard();
        VBox statusCard = buildStatusCard();

        VBox[] cards = {classroomsCard, coursesCard, studentsCard, periodCard, statusCard};
        for (int i = 0; i < cards.length; i++) {
            cards[i].setMinWidth(0);
            cards[i].setMaxWidth(Double.MAX_VALUE);
            GridPane.setHgrow(cards[i], Priority.ALWAYS);
            grid.add(cards[i], i, 0);
        }
        return grid;
    }

    private VBox buildMetricCard(String titleText, Label valueLabel, String captionText) {
        Label title = new Label(titleText);
        title.getStyleClass().add("kpi-title");

        valueLabel.getStyleClass().add("kpi-value");

        Label caption = new Label(captionText);
        caption.getStyleClass().add("kpi-caption");

        VBox card = new VBox(4, title, valueLabel, caption);
        card.getStyleClass().add("kpi-card");
        card.setAlignment(Pos.CENTER_LEFT);
        return card;
    }

    private VBox buildPeriodCard() {
        Label title = new Label("EXAM PERIOD");
        title.getStyleClass().add("kpi-title");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Button editButton = new Button("Edit");
        editButton.getStyleClass().add("kpi-edit-button");
        editButton.setMinWidth(Region.USE_PREF_SIZE);
        editButton.setOnAction(e -> doExamPeriod());

        HBox header = new HBox(8, title, spacer, editButton);
        header.setAlignment(Pos.CENTER_LEFT);

        kpiPeriodValue.getStyleClass().add("kpi-value-compact");
        kpiPeriodValue.setTextOverrun(OverrunStyle.ELLIPSIS);
        kpiPeriodSubLabel.getStyleClass().add("kpi-caption");

        VBox card = new VBox(4, header, kpiPeriodValue, kpiPeriodSubLabel);
        card.getStyleClass().add("kpi-card");
        card.setAlignment(Pos.CENTER_LEFT);
        return card;
    }

    private VBox buildStatusCard() {
        Label title = new Label("SCHEDULE");
        title.getStyleClass().add("kpi-title");

        kpiStatusBadge.getStyleClass().add("status-badge");
        kpiStatusSubLabel.getStyleClass().add("kpi-caption");

        HBox badgeRow = new HBox(kpiStatusBadge);
        badgeRow.setAlignment(Pos.CENTER_LEFT);
        badgeRow.setPadding(new Insets(3, 0, 2, 0));

        VBox card = new VBox(4, title, badgeRow, kpiStatusSubLabel);
        card.getStyleClass().add("kpi-card");
        card.setAlignment(Pos.CENTER_LEFT);
        return card;
    }

    private VBox buildWorkspaceCard() {
        outdatedBanner = buildOutdatedBanner();

        TabPane tabs = new TabPane();
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        String[] titles = {"By Course", "By Classroom", "By Student", "By Day"};
        for (int i = 0; i < views.size(); i++) {
            tabs.getTabs().add(new Tab(titles[i], views.get(i)));
        }
        VBox.setVgrow(tabs, Priority.ALWAYS);

        VBox card = new VBox(8, outdatedBanner, tabs);
        card.getStyleClass().add("workspace-card");
        card.setPadding(new Insets(10));
        return card;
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

    private VBox buildConsoleCard() {
        Label logsBadge = new Label("LOGS");
        logsBadge.getStyleClass().add("console-badge");
        logsBadge.setMinWidth(Region.USE_PREF_SIZE);

        consoleLatestLabel.getStyleClass().add("console-latest");
        consoleLatestLabel.setTextOverrun(OverrunStyle.ELLIPSIS);
        consoleLatestLabel.setMinWidth(0);
        consoleLatestLabel.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(consoleLatestLabel, Priority.ALWAYS);

        clearLogsButton.getStyleClass().add("log-clear-button");
        clearLogsButton.setMinWidth(Region.USE_PREF_SIZE);
        clearLogsButton.setOnAction(e -> {
            logList.getItems().clear();
            consoleLatestLabel.setText("No messages yet.");
            updateConsoleControls();
        });

        consoleToggleButton.getStyleClass().add("console-toggle-button");
        consoleToggleButton.setMinWidth(Region.USE_PREF_SIZE);
        consoleToggleButton.setOnAction(e -> setConsoleExpanded(!consoleExpanded));

        HBox header = new HBox(10, logsBadge, consoleLatestLabel, clearLogsButton, consoleToggleButton);
        header.setAlignment(Pos.CENTER_LEFT);

        logList.getStyleClass().add("log-list");
        logList.setPlaceholder(new Label("No messages yet."));
        logList.setFocusTraversable(false);
        logList.setPrefHeight(135);
        logList.setMinHeight(110);
        logList.setMaxHeight(180);
        logList.setCellFactory(lv -> {
            ListCell<String> cell = new ListCell<String>() {
                @Override
                protected void updateItem(String item, boolean empty) {
                    super.updateItem(item, empty);
                    setText((empty || item == null) ? null : item);
                }
            };
            cell.setWrapText(true);
            cell.prefWidthProperty().bind(lv.widthProperty().subtract(28));
            cell.setMaxWidth(Double.MAX_VALUE);
            return cell;
        });

        setConsoleExpanded(false);

        VBox card = new VBox(8, header, logList);
        card.getStyleClass().add("console-card");
        card.setPadding(new Insets(8, 12, 8, 12));
        return card;
    }

    private void setConsoleExpanded(boolean expanded) {
        consoleExpanded = expanded;
        logList.setVisible(expanded);
        logList.setManaged(expanded);
        clearLogsButton.setVisible(expanded);
        clearLogsButton.setManaged(expanded);
        updateConsoleControls();
    }

    private void updateConsoleControls() {
        int count = logList.getItems().size();
        String arrow = consoleExpanded ? " \u25BC" : " \u25B2";
        String prefix = consoleExpanded ? "Hide Logs" : "Show Logs";
        consoleToggleButton.setText(prefix + " (" + count + ")" + arrow);
    }

    /**
     * Refreshes the four views, KPI cards, outdated banner and Export state.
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

        kpiClassroomsValue.setText(String.valueOf(dm.getClassrooms().size()));
        kpiCoursesValue.setText(String.valueOf(dm.getCourses().size()));
        kpiStudentsValue.setText(String.valueOf(dm.getStudents().size()));

        ExamPeriod p = dm.getExamPeriod();
        if (p == null) {
            kpiPeriodValue.setText("Not defined");
            kpiPeriodSubLabel.setText("Set days and slots");
        } else {
            int totalSlots = p.getNumberOfDays() * p.getSlotsPerDay();
            kpiPeriodValue.setText(p.getNumberOfDays() + " days x " + p.getSlotsPerDay() + " slots");
            kpiPeriodSubLabel.setText(totalSlots + " total slots");
        }

        kpiStatusBadge.getStyleClass().removeAll("badge-ok", "badge-outdated", "badge-none");
        if (s == null) {
            kpiStatusBadge.setText("Not generated");
            kpiStatusBadge.getStyleClass().add("badge-none");
            kpiStatusSubLabel.setText("Run Generate Schedule");
        } else if (s.isOutdated()) {
            kpiStatusBadge.setText("Outdated");
            kpiStatusBadge.getStyleClass().add("badge-outdated");
            kpiStatusSubLabel.setText("Regenerate needed");
        } else {
            kpiStatusBadge.setText("Up to date");
            kpiStatusBadge.getStyleClass().add("badge-ok");
            kpiStatusSubLabel.setText("Schedule ready");
        }
    }

    // ----------------------------------------------------------------- actions

    private void doManageData() {
        if (ManageDataDialog.show(stage, db)) {
            addLog("Data changed manually. Current data: " + dm.getClassrooms().size() + " classrooms, "
                    + dm.getCourses().size() + " courses, " + dm.getStudents().size() + " students.");
        }
        refreshAll();
    }

    private void doImport() {
        ImportDialog.run(stage, db);
        refreshAll();
        addLog("CSV import closed. Current data: " + dm.getClassrooms().size() + " classrooms, "
                + dm.getCourses().size() + " courses, " + dm.getStudents().size() + " students.");
    }

    private void doMoveExam() {
        if (MoveExamDialog.show(stage, db)) {
            addLog("Exam moved manually.");
        }
        refreshAll();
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
        applyActiveTheme(info);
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
            applyActiveTheme(confirm);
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
        addLog("Generating schedule, please wait...");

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
                setConsoleExpanded(true);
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
                setConsoleExpanded(true);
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
            setConsoleExpanded(true);
            alert(Alert.AlertType.ERROR, "The schedule could not be generated:\n" + err);
        });

        Thread thread = new Thread(task, "schedule-generator");
        thread.setDaemon(true);
        thread.start();
    }

    private void alert(Alert.AlertType type, String text) {
        Alert a = new Alert(type, text);
        a.initOwner(stage);
        a.setResizable(true);
        applyActiveTheme(a);
        a.showAndWait();
    }

    private void applyActiveTheme(Dialog<?> dialog) {
        if (dialog == null || stage.getScene() == null) {
            return;
        }
        DialogPane pane = dialog.getDialogPane();
        pane.getStylesheets().setAll(stage.getScene().getStylesheets());
        pane.setMinHeight(Region.USE_PREF_SIZE);
    }

    private void addLog(String message) {
        String time = LocalTime.now().format(LOG_TIME_FORMAT);
        String safe = (message == null) ? "" : message;
        String entry = "[" + time + "] " + safe;
        logList.getItems().add(0, entry);
        if (logList.getItems().size() > 100) {
            logList.getItems().remove(logList.getItems().size() - 1);
        }
        consoleLatestLabel.setText(entry.replace('\n', ' ').replaceAll("\\s+", " ").trim());
        updateConsoleControls();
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