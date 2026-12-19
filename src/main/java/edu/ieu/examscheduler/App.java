package edu.ieu.examscheduler;

import edu.ieu.examscheduler.ui.MainWindow;
import edu.ieu.examscheduler.data.*;
import edu.ieu.examscheduler.model.*;
import edu.ieu.examscheduler.scheduler.*;
import javafx.application.Application;
import javafx.scene.control.Alert;
import javafx.stage.Stage;
import javafx.scene.image.Image;

import java.util.List;


public class App extends Application {

    @Override
    public void start(Stage stage) {
        DatabaseManager db = new DatabaseManager();
        DataManager dm = DataManager.getInstance();
        String startupMessage = null;

        try {
            db.initializeDatabase();
            db.loadAllData(dm);
            Schedule stored = db.loadSchedule();
            if (stored != null) {
                List<String> problems = new ConstraintValidator().validateSchedule(stored);
                if (problems.isEmpty()) {
                    dm.setCurrentSchedule(stored);
                } else {
                    startupMessage = "The stored schedule is not valid and was not used:\n"
                            + String.join("\n", problems);
                }
            }
        } catch (Exception ex) {
            startupMessage = "The database could not be opened. The application starts with empty data.\n"
                    + ex.getMessage();
        }

        for (int size : new int[]{16, 32, 48, 64, 128, 256}) {
            var in = App.class.getResourceAsStream("/icons/app_" + size + ".png");
            if (in != null) {
                stage.getIcons().add(new Image(in));
            }
        }

        new MainWindow(stage, db).show();

        if (startupMessage != null) {
            Alert a = new Alert(Alert.AlertType.WARNING, startupMessage);
            a.initOwner(stage);
            a.showAndWait();
        }
    }

    public static void main(String[] args) {
        launch(args);
    }
}
