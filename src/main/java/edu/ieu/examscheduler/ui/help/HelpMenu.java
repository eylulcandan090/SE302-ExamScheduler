package edu.ieu.examscheduler.ui.help;

import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuItem;
import javafx.scene.web.WebView;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.net.URL;


public final class HelpMenu {

    private static Stage manualStage;

    private HelpMenu() {
    }

    public static Menu create(Window owner) {
        MenuItem manual = new MenuItem("User Manual");
        manual.setOnAction(e -> showManual(owner));
        MenuItem about = new MenuItem("About");
        about.setOnAction(e -> showAbout(owner));
        return new Menu("Help", null, manual, about);
    }


    public static void showManual(Window owner) {
        if (manualStage != null && manualStage.isShowing()) {
            manualStage.toFront();
            return;
        }
        URL url = HelpMenu.class.getResource("/manual/manual.html");
        if (url == null) {
            Alert a = new Alert(Alert.AlertType.ERROR, "The user manual file could not be found.");
            a.initOwner(owner);
            a.showAndWait();
            return;
        }
        WebView web = new WebView();
        web.getEngine().load(url.toExternalForm());

        manualStage = new Stage();
        manualStage.initOwner(owner);
        manualStage.setTitle("Exam Scheduler - User Manual");
        manualStage.setScene(new Scene(web, 800, 650));
        manualStage.show();
    }

    public static void showAbout(Window owner) {
        Alert a = new Alert(Alert.AlertType.INFORMATION);
        a.initOwner(owner);
        a.setTitle("About");
        a.setHeaderText("Exam Scheduler 1.0");
        a.setContentText("SE302 - Section 2, Team 3\n\n"
                + "Ali Veysel Avci\nArda Karakas\nBuse Guvenc\nEren Gundogdu\nEylul Candan\nRamazan Koc");
        a.showAndWait();
    }
}
