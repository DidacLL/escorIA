package escoria.dashboard;

import escoria.protocol.ApplicationPaths;
import escoria.protocol.CoreClient;
import escoria.protocol.FrontendActivation.Command;
import escoria.protocol.SystemResources;
import java.util.function.Consumer;
import javafx.animation.PauseTransition;
import javafx.util.Duration;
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
    private NotificationsBar notifications;
    private ConfigurationView configuration;
    private RoutineEditor routineEditor;
    private KeyBindings keyBindings;
    private DashboardOrganization organization;
    private boolean visible;
    private Stage stage;
    private ResourceSetupWindow resourceSetup;
    private boolean setupOfferPending;
    private boolean setupSnapshotLoading;
    private final PauseTransition setupRetry = new PauseTransition(Duration.seconds(2));

    public static void main(String[] args) {
        Main.main(args);
    }

    @Override
    public void start(Stage stage) {
        this.stage = stage;
        var initial = Main.activationRequest(getParameters().getRaw());
        boolean forceSetup = initial.command() == Command.SETUP;
        boolean packaged = getParameters().getRaw().contains(ApplicationPaths.TRAY_ARGUMENT)
            || System.getProperty("jpackage.app-path") != null;
        setupOfferPending = !forceSetup && packaged && !ResourceSetupWindow.completed(ApplicationPaths.ROOT);
        setupRetry.setOnFinished(event -> requestInitialSetupIfNeeded());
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
            this::openOperation
        );

        home.setOnResourcesAvailable(this::offerSetup);

        playground.setOnOpenConfigFile(fileName -> {
            navigate(Destination.CONFIGURATION);
            configuration.openConfigFile(fileName);
        });

        views.put(Destination.HOME, home);
        views.put(Destination.PLAYGROUND, playground);
        views.put(Destination.ACTIVITY, activity);

        var topBar = buildTopBar();
        notifications = new NotificationsBar();

        boolean hideToTray = Main.activationAvailable()
            && java.awt.SystemTray.isSupported()
            && getParameters().getRaw().contains(ApplicationPaths.TRAY_ARGUMENT);
        if (hideToTray) {
            Platform.setImplicitExit(false);
            stage.iconifiedProperty().addListener((o, previous, iconified) -> {
                if (iconified) stage.hide();
            });
        }
        Main.setActivationHandler(request -> {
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
                if (request.command() == Command.EXIT) {
                    resolveExit(decision::complete);
                } else {
                    if (request.command() == Command.SETUP) openSetup(null);
                    if (request.command() == Command.SHOW_OPERATION) openOperation(request.operationClass());
                    decision.complete(true);
                }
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
            event.consume();
            resolveExit(accepted -> {
                if (accepted) Platform.exit();
            });
        });

        stage.setOnHidden(event -> {
            visible = false;
            setupRetry.stop();
            updateObservation();
            notifications.setObserving(false);
        });

        stage.setOnShown(event -> {
            visible = true;
            updateObservation();
            notifications.setObserving(true);
            requestInitialSetupIfNeeded();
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

        if (initial.command() == Command.SHOW_OPERATION) openOperation(initial.operationClass());
        else navigate(Destination.HOME);
        stage.show();
        if (forceSetup) openSetup(null);
    }

    private void openOperation(String operationClass) {
        navigate(Destination.PLAYGROUND);
        playground.selectOperation(operationClass);
    }

    private void resolveExit(Consumer<Boolean> decision) {
        if (configuration != null && !configuration.mayExit()) {
            decision.accept(false);
            return;
        }
        Consumer<Boolean> resolved = accepted -> {
            if (!accepted) {
                decision.accept(false);
                return;
            }
            if (resourceSetup == null) decision.accept(true);
            else resourceSetup.closeWhenIdle(() -> decision.accept(true));
        };
        if (routineEditor != null) routineEditor.resolveClose(resolved);
        else resolved.accept(true);
    }

    private void offerSetup(SystemResources snapshot) {
        if (setupOfferPending && visible && snapshot != null) openSetup(snapshot);
    }

    /** Home supplies its existing snapshot; only if the owner leaves Home before startup do we query once. */
    private void requestInitialSetupIfNeeded() {
        if (!setupOfferPending || !visible || setupSnapshotLoading || activeDestination == Destination.HOME) return;
        setupSnapshotLoading = true;
        var task = CoreRequest.createInspection(CoreClient::getSystemResources);
        task.setOnSucceeded(event -> {
            setupSnapshotLoading = false;
            var snapshot = task.getValue();
            if (snapshot != null) offerSetup(snapshot);
            else if (setupOfferPending && visible) setupRetry.playFromStart();
        });
        task.setOnFailed(event -> {
            setupSnapshotLoading = false;
            if (setupOfferPending && visible) setupRetry.playFromStart();
        });
        CoreRequest.execute(task);
    }

    private void openSetup(SystemResources snapshot) {
        setupOfferPending = false;
        setupRetry.stop();
        if (resourceSetup == null) {
            resourceSetup = new ResourceSetupWindow(stage, ApplicationPaths.ROOT, () -> {
                if (configuration != null) configuration.resourcesChanged();
            }, () -> {
                navigate(Destination.HOME);
                home.requestRestartCore();
            });
        }
        resourceSetup.show(snapshot);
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
        setupRetry.stop();
        if (home != null) home.setObserving(false);
        if (playground != null) playground.setObserving(false);
        if (activity != null) activity.dispose();
        if (notifications != null) notifications.setObserving(false);
        if (resourceSetup != null) resourceSetup.dispose();
        if (configuration != null) configuration.dispose();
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
                configuration = new ConfigurationView(keyBindings, organization, () -> openSetup(null));
                yield configuration;
            }
            case ROUTINES -> {
                routineEditor = new RoutineEditor(keyBindings);
                routineEditor.setOnOpenInPlayground(this::openOperation);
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
        requestInitialSetupIfNeeded();
        if (destination == Destination.CONFIGURATION) {
            configuration.refreshSelected();
        }
        if (destination == Destination.ROUTINES) {
            routineEditor.ensureLoaded();
        }
    }
}
