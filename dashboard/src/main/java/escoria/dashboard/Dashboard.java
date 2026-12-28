package escoria.dashboard;

import escoria.protocol.ApplicationPaths;
import java.util.LinkedHashMap;
import java.util.Map;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.geometry.Rectangle2D;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.stage.Screen;
import javafx.stage.Stage;

/**
 * Main JavaFX control panel for escorIA: Home, Playground, Activity, Configuration, and Routines.
 */
public class Dashboard extends Application {

    enum Destination {
        HOME("Home"),
        PLAYGROUND("Playground"),
        ACTIVITY("Activity"),
        CONFIGURATION("Configuration"),
        ROUTINES("Routine Editor");

        final String label;
        Destination(String label) { this.label = label; }
    }

    private final Map<Destination, Node> views = new LinkedHashMap<>();
    private final Map<Destination, Button> navButtons = new LinkedHashMap<>();
    private final BorderPane contentHost = new BorderPane();
    private Destination activeDestination;

    private HomeView home;
    private PlaygroundView playground;
    private ActivityView activity;
    private ConfigurationView configuration;
    private RoutineEditor routineEditor;
    private KeyBindings keyBindings;
    private DashboardOrganization organization;
    private boolean visible;

    public static void main(String[] args) {
        Main.main(args);
    }

    @Override
    public void start(Stage stage) {
        keyBindings = new KeyBindings();
        organization = new DashboardOrganization();
        playground = new PlaygroundView(organization);

        activity = new ActivityView(
            runId -> {
                navigate(Destination.PLAYGROUND);
                playground.compareRun(runId);
            },
            run -> {
                navigate(Destination.PLAYGROUND);
                playground.reuseInput(run);
            },
            organization
        );
        activity.setOnReuseValue(value -> {
            navigate(Destination.PLAYGROUND);
            playground.reuseValue(value);
        });

        home = new HomeView(
            organization,
            () -> navigate(Destination.ACTIVITY),
            runId -> {
                navigate(Destination.ACTIVITY);
                activity.selectRun(runId);
            },
            () -> {
                navigate(Destination.CONFIGURATION);
                configuration.selectTriggers();
            },
            () -> navigate(Destination.PLAYGROUND),
            opClass -> {
                navigate(Destination.PLAYGROUND);
                playground.selectOperation(opClass);
            }
        );

        playground.setOnOpenConfigFile(fileName -> {
            navigate(Destination.CONFIGURATION);
            configuration.openConfigFile(fileName);
        });

        views.put(Destination.HOME, home);
        views.put(Destination.PLAYGROUND, playground);
        views.put(Destination.ACTIVITY, activity);

        var topBar = buildTopBar();
        var notifications = new NotificationsBar();

        boolean hideToTray = Main.activationAvailable()
            && java.awt.SystemTray.isSupported()
            && getParameters().getRaw().contains(ApplicationPaths.TRAY_ARGUMENT);
        if (hideToTray) {
            Platform.setImplicitExit(false);
            stage.iconifiedProperty().addListener((o, previous, iconified) -> {
                if (iconified) stage.hide();
            });
        }
        Main.setActivationHandler(exit -> {
            var decision = new java.util.concurrent.CompletableFuture<Boolean>();
            var reachedApplicationThread = new java.util.concurrent.CompletableFuture<Void>();
            reachedApplicationThread.orTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
                .exceptionally(failure -> { decision.complete(false); return null; });
            Platform.runLater(() -> {
                if (decision.isDone()) return;
                reachedApplicationThread.complete(null);
                stage.show();
                stage.setIconified(false);
                stage.toFront();
                stage.requestFocus();
                if (exit) {
                    if (configuration != null && !configuration.mayExit()) decision.complete(false);
                    else if (routineEditor != null) routineEditor.resolveClose(decision::complete);
                    else decision.complete(true);
                } else decision.complete(true);
            });
            return decision;
        });

        stage.setOnCloseRequest(event -> {
            if (hideToTray) {
                // The Dashboard remains alive, including any unsaved editor state.
                event.consume();
                stage.hide();
                return;
            }
            if (configuration != null && !configuration.mayExit()) {
                event.consume();
                return;
            }
            if (routineEditor != null && !routineEditor.mayClose(stage::hide)) {
                event.consume();
            }
        });

        stage.setOnHidden(event -> {
            visible = false;
            updateObservation();
            notifications.setObserving(false);
        });

        stage.setOnShown(event -> {
            visible = true;
            updateObservation();
            notifications.setObserving(true);
        });

        var root = new BorderPane(contentHost);
        root.setTop(topBar);
        root.setBottom(notifications);
        notifications.setAvailableHeight(root.heightProperty());

        stage.setTitle("escorIA");
        Rectangle2D bounds = Screen.getPrimary().getVisualBounds();
        double initialWidth = Math.max(800, Math.min(1240, bounds.getWidth() * 0.86));
        double initialHeight = Math.max(540, Math.min(800, bounds.getHeight() * 0.86));
        var scene = new Scene(root, initialWidth, initialHeight);
        var dashboardCss = Dashboard.class.getResource("dashboard.css");
        if (dashboardCss != null) {
            scene.getStylesheets().add(dashboardCss.toExternalForm());
        }
        var directUseCss = Dashboard.class.getResource("direct-use.css");
        if (directUseCss != null) {
            scene.getStylesheets().add(directUseCss.toExternalForm());
        }

        scene.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.isControlDown() && !event.isAltDown() && !event.isShiftDown()) {
                Destination target = switch (event.getCode()) {
                    case DIGIT1 -> Destination.HOME;
                    case DIGIT2 -> Destination.PLAYGROUND;
                    case DIGIT3 -> Destination.ACTIVITY;
                    case DIGIT4 -> Destination.CONFIGURATION;
                    case DIGIT5 -> Destination.ROUTINES;
                    default -> null;
                };
                if (target != null) {
                    navigate(target);
                    event.consume();
                }
            }
        });

        stage.setMinWidth(800);
        stage.setMinHeight(540);
        stage.setScene(scene);

        navigate(Destination.HOME);
        stage.show();
    }

    private HBox buildTopBar() {
        var emblem = buildEmblem();
        HBox.setMargin(emblem, new Insets(0, 8, 0, 0));
        var escorLbl = new Label("escor");
        escorLbl.getStyleClass().add("dashboard-brand-escor");
        var iaLbl = new Label("IA");
        iaLbl.getStyleClass().add("dashboard-brand-ia");
        var brand = new HBox(0, emblem, escorLbl, iaLbl);
        brand.setAlignment(Pos.CENTER_LEFT);

        var navRow = new HBox(2);
        navRow.setAlignment(Pos.CENTER_LEFT);
        for (Destination dest : Destination.values()) {
            var btn = new Button(dest.label);
            btn.getStyleClass().add("dashboard-nav-btn");
            btn.setFocusTraversable(false);
            btn.setOnAction(e -> navigate(dest));
            navButtons.put(dest, btn);
            navRow.getChildren().add(btn);
        }

        var bar = new HBox(18, brand, navRow);
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.getStyleClass().add("dashboard-topbar");
        return bar;
    }

    private static Pane buildEmblem() {
        var outer = new Circle(10, 10, 9.5, Color.web("#e6e2d5"));
        var iris = new Circle(8.5, 8.5, 6.2, Color.web("#292e2d"));
        var pupil = new Circle(7.2, 7.2, 2.6, Color.web("#c46547"));
        var pane = new Pane(outer, iris, pupil);
        pane.setMinSize(20, 20);
        pane.setPrefSize(20, 20);
        pane.setMaxSize(20, 20);
        return pane;
    }

    @Override
    public void stop() {
        Main.setActivationHandler(null);
        CoreRequest.close();
    }

    private void updateObservation() {
        home.setObserving(visible && activeDestination == Destination.HOME);
        playground.setObserving(visible && activeDestination == Destination.PLAYGROUND);
        activity.setObserving(visible && activeDestination == Destination.ACTIVITY);
    }

    private Node createDeferredView(Destination destination) {
        return switch (destination) {
            case CONFIGURATION -> {
                configuration = new ConfigurationView(keyBindings, organization);
                yield configuration;
            }
            case ROUTINES -> {
                routineEditor = new RoutineEditor(keyBindings);
                routineEditor.setOnOpenInPlayground(opClass -> {
                    navigate(Destination.PLAYGROUND);
                    playground.selectOperation(opClass);
                });
                routineEditor.setOnRestartCore(() -> {
                    navigate(Destination.HOME);
                    home.requestRestartCore();
                });
                yield routineEditor;
            }
            default -> throw new IllegalStateException("Dashboard view has not been initialized: " + destination);
        };
    }

    void navigate(Destination destination) {
        if (destination == activeDestination) return;
        Node view = views.computeIfAbsent(destination, this::createDeferredView);
        activeDestination = destination;
        contentHost.setCenter(view);

        for (var entry : navButtons.entrySet()) {
            entry.getValue().getStyleClass().remove("nav-active");
            if (entry.getKey() == destination) {
                entry.getValue().getStyleClass().add("nav-active");
            }
        }

        updateObservation();
        if (destination == Destination.CONFIGURATION) {
            configuration.refreshSelected();
        }
        if (destination == Destination.ROUTINES) {
            routineEditor.ensureLoaded();
        }
    }
}
