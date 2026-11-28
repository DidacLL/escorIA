import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;

import javafx.animation.PauseTransition;
import javafx.application.Application;
import javafx.application.ConditionalFeature;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.robot.Robot;
import javafx.scene.shape.Rectangle;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import javafx.util.Duration;

public final class DesktopProof extends Application {
    private final Path savedBody = Path.of("routine.body");
    private CompletableFuture<String> reply;
    private CompletableFuture<Void> allowWorkToFinish;

    private double referenceX;
    private double referenceY;
    private double companionX;
    private double companionY;

    public static void main(String[] args) {
        launch(args);
    }

    @Override
    public void start(Stage stage) {
        var screen = Screen.getPrimary();
        var bounds = screen.getVisualBounds();
        if (bounds.getWidth() < 880 || bounds.getHeight() < 440) {
            throw new IllegalStateException("The proof needs 880 x 440 logical pixels on the primary screen.");
        }
        referenceX = bounds.getMinX() + 460;
        referenceY = bounds.getMinY() + 44;
        companionX = referenceX + 42;
        companionY = referenceY + 76;
        log("ENV Java=%s JavaFX=%s OS=%s %s %s screen=%s scale=%.2fx%.2f".formatted(
                System.getProperty("java.runtime.version"), System.getProperty("javafx.runtime.version"),
                System.getProperty("os.name"), System.getProperty("os.version"), System.getProperty("os.arch"),
                bounds, screen.getOutputScaleX(), screen.getOutputScaleY()));

        switch (getParameters().getRaw().getFirst()) {
            case "dashboard" -> showDashboard(stage, bounds.getMinX() + 24, bounds.getMinY() + 44);
            case "reference" -> showReference(stage);
            default -> throw new IllegalArgumentException("Expected dashboard or reference.");
        }
    }

    private void showDashboard(Stage dashboard, double x, double y) {
        Stage companion = createCompanion();
        dashboard.setOnHidden(event -> companion.close());

        TextArea editor = new TextArea("var input = 1;\nreturn input;\n");
        editor.setPrefRowCount(5);
        Label fileStatus = new Label("Edit the sample Java method body.");
        Button save = new Button("Save");
        save.setOnAction(event -> {
            try {
                Files.writeString(savedBody, editor.getText());
                fileStatus.setText("Saved routine.body (" + Files.size(savedBody) + " bytes)");
                log("SAVED bytes=" + Files.size(savedBody));
            } catch (IOException failure) {
                fileStatus.setText(failure.toString());
                log("ERROR saving " + failure);
            }
        });
        Button reopen = new Button("Reopen");
        reopen.setOnAction(event -> {
            try {
                editor.setText(Files.readString(savedBody));
                fileStatus.setText("Reopened routine.body (" + Files.size(savedBody) + " bytes)");
                log("REOPENED bytes=" + Files.size(savedBody));
            } catch (IOException failure) {
                fileStatus.setText(failure.toString());
                log("ERROR reopening " + failure);
            }
        });

        CheckBox topmost = new CheckBox("Always on top");
        topmost.setOnAction(event -> {
            companion.setAlwaysOnTop(topmost.isSelected());
            log("TOPMOST requested=" + topmost.isSelected() + " JavaFX=" + companion.isAlwaysOnTop());
        });
        Button opaque = new Button("100% opacity");
        opaque.setOnAction(event -> setOpacity(companion, 1.0));
        Button half = new Button("50% opacity");
        half.setOnAction(event -> setOpacity(companion, 0.5));

        VBox content = new VBox(10, new Label("Dashboard editing and interaction"), editor,
                new HBox(8, save, reopen), fileStatus, createInteractionControls(),
                new Label("Companion window settings"), new HBox(8, topmost, opaque, half));
        content.setPadding(new Insets(14));
        dashboard.setTitle("JavaFX Proof - Dashboard");
        dashboard.setScene(new Scene(content, 400, 340));
        dashboard.setX(x);
        dashboard.setY(y);
        dashboard.show();
        companion.show();
        dashboard.toFront();
    }

    private VBox createInteractionControls() {
        Label workStatus = new Label("Background work idle");
        Label promptStatus = new Label("No pending interaction");
        Button start = new Button("Start mock work");
        Button finish = new Button("Release other work");
        Button answer = new Button("Reply yes");
        finish.setDisable(true);
        answer.setDisable(true);

        start.setOnAction(event -> {
            start.setDisable(true);
            reply = new CompletableFuture<>();
            allowWorkToFinish = new CompletableFuture<>();
            workStatus.setText("Other work waiting for release");
            finish.setDisable(false);

            var workers = Executors.newVirtualThreadPerTaskExecutor();
            workers.submit(() -> {
                log("QUESTION from " + Thread.currentThread());
                Platform.runLater(() -> {
                    promptStatus.setText("Pending: continue?");
                    answer.setDisable(false);
                    log("QUESTION_SHOWN fxThread=" + Platform.isFxApplicationThread());
                });
                String result = reply.join();
                log("REPLY_RECEIVED answer=" + result + " on " + Thread.currentThread());
                Platform.runLater(() -> promptStatus.setText("Worker received answer: " + result));
            });
            workers.submit(() -> {
                allowWorkToFinish.join();
                log("OTHER_WORK_FINISHED replyStillPending=" + !reply.isDone() + " on " + Thread.currentThread());
                Platform.runLater(() -> workStatus.setText("Other work complete"));
            });
            workers.shutdown();
        });
        finish.setOnAction(event -> {
            finish.setDisable(true);
            allowWorkToFinish.complete(null);
        });
        answer.setOnAction(event -> {
            answer.setDisable(true);
            reply.complete("yes");
        });
        return new VBox(6, new HBox(8, start, finish, answer), workStatus, promptStatus);
    }

    private Stage createCompanion() {
        if (!Platform.isSupported(ConditionalFeature.TRANSPARENT_WINDOW)) {
            throw new IllegalStateException("JavaFX reports no transparent-window support.");
        }

        Stage companion = new Stage(StageStyle.TRANSPARENT);
        companion.setTitle("JavaFX Proof - Companion");
        Rectangle swatch = new Rectangle(115, 32, 144, 102);
        swatch.setFill(Color.web("#e04020"));
        swatch.setOnMouseClicked(event -> log("COMPANION_SWATCH_CLICK"));
        Pane content = new Pane(swatch);
        content.setStyle("-fx-background-color: transparent;");
        companion.setScene(new Scene(content, 285, 164, Color.TRANSPARENT));
        companion.setX(companionX);
        companion.setY(companionY);
        return companion;
    }

    private static void setOpacity(Stage companion, double opacity) {
        companion.setOpacity(opacity);
        log("OPACITY requested=" + opacity + " JavaFX=" + companion.getOpacity());
    }

    private void showReference(Stage reference) {
        Pane content = new Pane();
        content.setStyle("-fx-background-color: #204080;");
        Button sample = new Button("Sample overlap");
        sample.relocate(22, 246);
        Label label = new Label("Reference window in a separate JVM");
        label.setStyle("-fx-text-fill: white;");
        label.relocate(22, 217);
        Label result = new Label("Sample while this window has focus.");
        result.setStyle("-fx-text-fill: white;");
        result.relocate(22, 284);
        content.getChildren().addAll(label, sample, result);
        Scene scene = new Scene(content, 380, 318);
        scene.setOnMouseClicked(event -> {
            double x = event.getScreenX() - companionX;
            double y = event.getScreenY() - companionY;
            if (x >= 0 && x < 100 && y >= 0 && y < 150) {
                log("REFERENCE_GAP_CLICK companionLocal=(%.0f, %.0f)".formatted(x, y));
            }
        });

        sample.setOnAction(event -> {
            PauseTransition settle = new PauseTransition(Duration.millis(350));
            settle.setOnFinished(done -> {
                // Sample desktop pixels within the two test patches, including layered windows.
                Robot robot = new Robot();
                String gap = pixel(robot, companionX + 42, companionY + 75);
                String swatch = pixel(robot, companionX + 176, companionY + 75);
                String observation = "foreground=%s gap=%s swatch=%s".formatted(
                        reference.isFocused(), gap, swatch);
                result.setText(observation);
                log("SCREEN " + observation);
            });
            settle.play();
        });

        reference.setTitle("JavaFX Proof - Reference");
        reference.setScene(scene);
        reference.setX(referenceX);
        reference.setY(referenceY);
        reference.show();
        log("REFERENCE pid=" + ProcessHandle.current().pid());
    }

    private static String pixel(Robot robot, double x, double y) {
        WritableImage capture = robot.getScreenCapture(null, x, y, 2, 2, true);
        int rgb = capture.getPixelReader().getArgb(0, 0) & 0xffffff;
        return String.format("#%06x", rgb);
    }

    private static void log(String event) {
        System.out.println(Instant.now() + " " + event);
    }
}
