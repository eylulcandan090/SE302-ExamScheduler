package edu.ieu.examscheduler.ui;

import edu.ieu.examscheduler.data.*;
import edu.ieu.examscheduler.model.*;
import edu.ieu.examscheduler.scheduler.*;
import edu.ieu.examscheduler.ui.dialogs.*;
import edu.ieu.examscheduler.ui.help.*;
import edu.ieu.examscheduler.ui.views.*;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import java.util.List;
import java.util.Optional;

/**
 * Main window (Design Document 3.1): menu bar + toolbar on top, four view tabs in the
 * centre, status bar at the bottom. It contains NO scheduling logic; it only calls
 * DataManager, CSVImporter, ScheduleGenerator, ScheduleExporter and DatabaseManager.
 */
public class MainWindow {

    private final Stage stage;
    private final DatabaseManager db;
    private final DataManager dm = DataManager.getInstance();

    private final BorderPane root = new BorderPane();
    private final Label statusLabel = new Label();
    private final MenuItem exportItem = new MenuItem("Export...");
    private final Button exportButton = new Button("Export");
    private final List<ScheduleView> views = List.of(
            new CourseView(), new ClassroomView(), new StudentView(), new DayView());

    public MainWindow(Stage stage, DatabaseManager db) {
        this.stage = stage;
        this.db = db;
        buildLayout();
        refreshAll();
    }

    public void show() {
        stage.setTitle("Exam Scheduler");

        Scene scene = new Scene(root, 1100, 700);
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

        // ---- view tabs
        TabPane tabs = new TabPane();
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        String[] titles = {"By Course", "By Classroom", "By Student", "By Day"};
        for (int i = 0; i < views.size(); i++) {
            tabs.getTabs().add(new Tab(titles[i], views.get(i)));
        }
        root.setCenter(tabs);

        // ---- status bar
        statusLabel.setPadding(new Insets(4, 8, 4, 8));
        root.setBottom(statusLabel);
    }

    /** Refreshes the four views, the status bar and the enabled state of Export. */
    public void refreshAll() {
        for (ScheduleView v : views) {
            v.refresh();
        }
        Schedule s = dm.getCurrentSchedule();
        exportItem.setDisable(s == null);
        exportButton.setDisable(s == null);

        ExamPeriod p = dm.getExamPeriod();
        String period = (p == null) ? "not defined"
                : p.getNumberOfDays() + " days x " + p.getSlotsPerDay() + " slots";
        String state = (s == null) ? "Not generated" : (s.isOutdated() ? "Outdated" : "Up to date");
        statusLabel.setText("Classrooms: " + dm.getClassrooms().size()
                + "   |   Courses: " + dm.getCourses().size()
                + "   |   Students: " + dm.getStudents().size()
                + "   |   Exam period: " + period
                + "   |   Schedule: " + state);
    }

    // ----------------------------------------------------------------- actions

    private void doImport() {
        ImportDialog.run(stage, db);
        refreshAll();
    }

    private void doExamPeriod() {
        ExamPeriodDialog.show(stage, db);
        refreshAll();
    }

    private void doExport() {
        Alert info = new Alert(Alert.AlertType.INFORMATION, "Export is not available yet.");
        info.initOwner(stage);
        info.setTitle("Export");
        info.setHeaderText(null);
        info.showAndWait();
    }

    /** Design Document 2.2.1 and 3.7: runs ScheduleGenerator in a background thread. */
    private void doGenerate() {
        ExamPeriod period = dm.getExamPeriod();
        if (period == null || dm.getCourses().isEmpty() || dm.getClassrooms().isEmpty()) {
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

            alert(Alert.AlertType.ERROR, message);
                  return;
            }
            result.setOutdated(false);
            dm.setCurrentSchedule(result);
            try {
                db.saveSchedule(result);
            } catch (Exception ex) {
                alert(Alert.AlertType.ERROR, "The schedule could not be saved: " + ex.getMessage());
            }
            refreshAll();
        });
        task.setOnFailed(e -> {
            root.setDisable(false);
            refreshAll();
            Throwable t = task.getException();
            alert(Alert.AlertType.ERROR, "The schedule could not be generated:\n"
                    + (t == null ? "unknown error" : t.getMessage()));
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
        private void applyTheme(Scene targetScene, boolean dark) {
                if (targetScene == null) {
                    return;
                }
                String css = dark ? "/dark.css" : "/light.css";
                if (MainWindow.class.getResource(css) != null) {
                    targetScene.getStylesheets().clear();
                    targetScene.getStylesheets().add(MainWindow.class.getResource(css).toExternalForm());
                }
            }
   }
