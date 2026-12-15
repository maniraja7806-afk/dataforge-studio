package com.dataforge.studio.app;

import com.dataforge.studio.controller.MainWindowController;
import com.dataforge.studio.service.DataForgeContext;
import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;

import java.util.Objects;

/**
 * Primary JavaFX Application entry point for DataForge Studio.
 */
public class DataForgeApp extends Application {

    private DataForgeContext context;
    private MainWindowController controller;

    @Override
    public void start(Stage primaryStage) throws Exception {
        this.context = new DataForgeContext();

        FXMLLoader loader = new FXMLLoader(Objects.requireNonNull(
                getClass().getResource("/fxml/main-window.fxml"),
                "Missing /fxml/main-window.fxml"));
        Parent root = loader.load();

        this.controller = loader.getController();
        this.controller.init(context);

        Scene scene = new Scene(root, 1440, 880);
        scene.getStylesheets().add(Objects.requireNonNull(
                getClass().getResource("/css/dataforge-dark.css"),
                "Missing /css/dataforge-dark.css").toExternalForm());

        scene.addEventFilter(javafx.scene.input.KeyEvent.KEY_PRESSED, event -> {
            if (event.isControlDown() && event.getCode() == javafx.scene.input.KeyCode.TAB) {
                event.consume();
                controller.onNextTab();
            }
        });

        primaryStage.setTitle("DataForge Studio");
        var iconUrl = getClass().getResource("/icons/dataforge.png");
        if (iconUrl != null) {
            primaryStage.getIcons().add(new javafx.scene.image.Image(iconUrl.toExternalForm()));
        }
        primaryStage.setMinWidth(1080);
        primaryStage.setMinHeight(700);
        primaryStage.setScene(scene);

        primaryStage.setOnCloseRequest(event -> {
            if (controller != null && !controller.confirmCloseWithPendingTransactions()) {
                event.consume();
            } else if (context != null) {
                context.close();
            }
        });

        primaryStage.show();
    }

    @Override
    public void stop() {
        if (context != null) {
            context.close();
        }
    }

    public static void main(String[] args) {
        launch(args);
    }
}
