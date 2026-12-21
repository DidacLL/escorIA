package escoria.companion;

import javafx.application.Application;
import javafx.scene.Group;
import javafx.scene.Scene;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.MenuItem;
import javafx.scene.control.Tooltip;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Ellipse;
import javafx.scene.shape.QuadCurve;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.stage.StageStyle;

/** Temporary desktop character while the Companion is designed. */
public final class Companion extends Application {
    private double dragX;
    private double dragY;

    public static void main(String[] args) {
        launch(args);
    }

    @Override public void start(Stage stage) {
        stage.initStyle(StageStyle.TRANSPARENT);
        stage.setTitle("escorIA Companion");

        var pet = createPet();
        pet.setOnMousePressed(event -> {
            if (event.getButton() == MouseButton.PRIMARY) {
                dragX = event.getScreenX() - stage.getX();
                dragY = event.getScreenY() - stage.getY();
            }
        });
        pet.setOnMouseDragged(event -> {
            if (event.isPrimaryButtonDown()) {
                stage.setX(event.getScreenX() - dragX);
                stage.setY(event.getScreenY() - dragY);
            }
        });

        var close = new MenuItem("Close Companion");
        close.setOnAction(event -> stage.close());
        var menu = new ContextMenu(close);
        pet.setOnContextMenuRequested(event ->
            menu.show(pet, event.getScreenX(), event.getScreenY()));

        var surface = new Pane(pet);
        surface.setPickOnBounds(false);
        surface.setStyle("-fx-background-color: transparent;");
        stage.setScene(new Scene(surface, 180, 170, Color.TRANSPARENT));
        var screen = Screen.getPrimary().getVisualBounds();
        stage.setX(screen.getMaxX() - 210);
        stage.setY(screen.getMaxY() - 200);
        stage.show();
    }

    private Group createPet() {
        var leftEar = new Ellipse(51, 42, 18, 30);
        var rightEar = new Ellipse(113, 42, 18, 30);
        leftEar.setFill(Color.web("#e8b88a"));
        rightEar.setFill(Color.web("#e8b88a"));
        var body = new Ellipse(82, 91, 61, 64);
        body.setFill(Color.web("#f5d2ab"));
        body.setStroke(Color.web("#805d50"));
        body.setStrokeWidth(2);
        var leftEye = new Circle(62, 84, 5, Color.web("#343046"));
        var rightEye = new Circle(101, 84, 5, Color.web("#343046"));
        var mouth = new QuadCurve(73, 105, 82, 114, 91, 105);
        mouth.setFill(Color.TRANSPARENT);
        mouth.setStroke(Color.web("#805d50"));
        mouth.setStrokeWidth(2.5);
        var pet = new Group(leftEar, rightEar, body, leftEye, rightEye, mouth);
        pet.setCursor(javafx.scene.Cursor.HAND);
        Tooltip.install(pet, new Tooltip("Drag to move; right-click to close"));
        return pet;
    }
}
