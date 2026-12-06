package escoria.dashboard;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import escoria.protocol.CoreEndpoint;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.stage.Stage;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static com.fasterxml.jackson.databind.node.JsonNodeFactory.instance;

/** Exercises dashboard controls over the production IPC path with the base resident repertoire. */
public final class DashboardCheck {
    private static final int TIMEOUT = 40;

    private record Dashboard(Stage stage, DashboardSession session, DashboardView view) {}

    private DashboardCheck() {}

    public static void main(String[] args) throws Exception {
        Path launcher = Path.of(args[0]).toAbsolutePath();
        Path data = Files.createTempDirectory("escoria-dashboard-check-");
        Dashboard dashboard = null;
        var failure = new AtomicReference<Throwable>();
        var asynchronous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> failure.compareAndSet(null, error));
        Platform.startup(() -> Platform.setImplicitExit(false));
        try {
            Path file = Files.writeString(data.resolve("notes café.txt"), "File properties fixture");
            dashboard = open(data, launcher);
            final Dashboard initial = dashboard;
            waitFor(() -> !fx(() -> initial.session().catalog().path("operations").isEmpty()),
                    "Dashboard did not discover resident Operations");
            int originalPort = CoreEndpoint.readPort(data);
            String fileExecution;
            try (var peer = CoreClient.attach(data, ignored -> {})) {
                fx(() -> {
                    node(initial, "#home-search", TextField.class).setText(file.toString());
                    button(initial, "Use as input").fire();
                    var rows = node(initial, "#home-callables", ListView.class);
                    select(rows, CallableTarget.operation("files.properties"));
                    node(initial, "#home-run", Button.class).fire();
                    return null;
                });
                var fileRow = waitForExecution(peer, "files.properties", "returned");
                fileExecution = fileRow.path("executionId").asText();
                var call = request(peer, "execution.inspect", object().put("executionId", fileExecution)).path("calls").path(0);
                assertThat(call.path("input").asText().equals(file.toString()), "Context changed the actual Path input");
                assertThat(call.path("result").path("path").asText().equals(file.toString()), "Displayed path came from different file");
                waitFor(() -> fx(() -> hasText(initial, "REGULAR_FILE · " + file)), "Home never showed the actual path");
                fx(() -> {
                    button(initial, "Add preferred").fire();
                    node(initial, "#show-configuration", javafx.scene.control.ToggleButton.class).fire();
                    node(initial, "#show-home", javafx.scene.control.ToggleButton.class).fire();
                    return null;
                });
            }

            try (var first = CoreClient.attach(data, ignored -> {})) {
                var choose = object().put("operationId", "owner.choose");
                var choice = choose.putObject("arguments").putObject("input").put("prompt", "Choose an editor");
                choice.putArray("alternatives").add("Editor").add("Editor");
                String choiceExecution = request(first, "operation.invoke", choose).path("executionId").asText();
                waitForExecution(first, "owner.choose", "waitingForAnswer");
                fx(() -> { initial.session().close(); initial.stage().close(); return null; });
                var independent = object().put("operationId", "files.properties");
                independent.putObject("arguments").put("input", file.toString());
                String independentId = request(first, "operation.invoke", independent).path("executionId").asText();
                waitFor(() -> request(first, "execution.inspect", object().put("executionId", independentId))
                                .path("execution").path("state").asText().equals("returned"),
                        "Independent file call stalled while waiting for an answer");

                final Dashboard reattached = open(data, launcher);
                dashboard = reattached;
                waitFor(() -> fx(() -> reattached.session().questions.get().size() == 1
                                && hasText(reattached, "2. Editor")),
                        "Reattached Home did not show the actual pending question");
                assertThat(CoreEndpoint.readPort(data) == originalPort, "Opening a second dashboard replaced the core");
                fx(() -> {
                    node(reattached, "#owner-answer", TextArea.class).setText("2");
                    node(reattached, "#send-owner-answer", Button.class).fire();
                    return null;
                });
                waitForExecution(first, "owner.choose", "returned");
                var result = request(first, "execution.inspect", object().put("executionId", choiceExecution));
                assertThat(result.path("calls").path(0).path("result").path("selectedIndex").asInt(-1) == 1,
                        "Reply changed the selected occurrence");
                assertThat(result.path("calls").size() == 2, "The real nested owner.ask call is missing");
                waitFor(() -> fx(() -> reattached.session().questions.get().isEmpty()), "Answered question remained pending");

                fx(() -> {
                    ((javafx.scene.control.ToggleButton) reattached.view().lookup("#show-activity")).fire();
                    reattached.view().applyCss();
                    reattached.view().layout();
                    var history = node(reattached, "#recorded-executions", ListView.class);
                    assertThat(history.getItems().size() >= 3, "Activity omitted recorded executions");
                    button(reattached, "Inspect").fire();
                    return null;
                });
                waitFor(() -> fx(() -> reattached.view().lookupAll(".tree-table-view").stream()
                        .map(javafx.scene.control.TreeTableView.class::cast)
                        .anyMatch(tree -> tree.getExpandedItemCount() > 0)), "Activity inspector never loaded real calls");

                var pref = object().put("group", "familyPreferences");
                assertThat(request(first, "settings.get", pref).path("effective").isObject(),
                        "The production preference group could not be read");
                var reconnected = new java.util.concurrent.CountDownLatch(1);
                fx(() -> {
                    reattached.session().connectedProperty().addListener((property, previous, current) -> {
                        if (current) reconnected.countDown();
                    });
                    reattached.session().stop(true);
                    return null;
                });
                first.disconnected().toCompletableFuture().get(TIMEOUT, TimeUnit.SECONDS);
                assertThat(reconnected.await(TIMEOUT, TimeUnit.SECONDS),
                        "Dashboard restart did not reconnect to a new resident core");
                waitFor(() -> fx(() -> reattached.session().executions.get().size() >= 3),
                        "Restart lost recorded activity");
                assertThat(Files.readString(data.resolve("dashboard.json")).contains("files.properties"),
                        "Preferred action was not saved");
                assertThat(failure.get() == null, "JavaFX raised an asynchronous error: " + failure.get());
            }
            System.out.println("Verified dashboard Home, pin persistence, real Activity inspection, detach, reply and restart.");
        } finally {
            if (dashboard != null) {
                final Dashboard closing = dashboard;
                fx(() -> { closing.session().close(); closing.stage().close(); return null; });
            }
            if (corePort(data) != -1) {
                try (var peer = CoreClient.attach(data, ignored -> {})) {
                    request(peer, "core.stop", object());
                }
                waitFor(() -> !Files.exists(CoreEndpoint.descriptor(data)), "Could not stop the fixture core");
            }
            Platform.exit();
            Thread.setDefaultUncaughtExceptionHandler(asynchronous);
            try (var paths = Files.walk(data)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
            }
        }
    }

    private static Dashboard open(Path data, Path launcher) throws Exception {
        return fx(() -> {
            var stage = new Stage();
            var session = new DashboardSession(data, launcher);
            var view = new DashboardView(session, new DashboardPreferences(data));
            stage.setScene(new Scene(view, 1240, 850));
            stage.setOpacity(0);
            stage.show();
            session.connect(true);
            return new Dashboard(stage, session, view);
        });
    }

    private static int corePort(Path data) {
        try {
            return CoreEndpoint.readPort(data);
        } catch (java.io.IOException detached) {
            return -1;
        }
    }

    private static ObjectNode object() { return instance.objectNode(); }

    private static JsonNode request(CoreClient client, String method, ObjectNode params) throws Exception {
        return client.request(method, params).get(TIMEOUT, TimeUnit.SECONDS);
    }

    private static JsonNode waitForExecution(CoreClient peer, String operation, String state) throws Exception {
        long deadline = deadline();
        do {
            for (var row : request(peer, "execution.list", object()).path("executions")) {
                if (row.path("operationId").asText().equals(operation) && row.path("state").asText().equals(state)) return row;
            }
            Thread.sleep(60);
        } while (System.nanoTime() < deadline);
        throw new AssertionError("Could not observe " + operation + " " + state);
    }

    private static <T> T fx(Callable<T> action) throws Exception {
        var task = new FutureTask<>(action);
        Platform.runLater(task);
        return task.get(TIMEOUT, TimeUnit.SECONDS);
    }

    private static void waitFor(Callable<Boolean> predicate, String message) throws Exception {
        long deadline = deadline();
        while (!predicate.call()) {
            if (System.nanoTime() >= deadline) throw new AssertionError(message);
            Thread.sleep(60);
        }
    }

    private static long deadline() { return System.nanoTime() + TimeUnit.SECONDS.toNanos(TIMEOUT); }

    private static void assertThat(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static <T extends Node> T node(Dashboard dashboard, String selector, Class<T> type) {
        Node node = dashboard.view().lookup(selector);
        if (!type.isInstance(node)) throw new AssertionError("Missing dashboard control " + selector);
        return type.cast(node);
    }

    private static Button button(Dashboard dashboard, String title) {
        return dashboard.view().lookupAll(".button").stream().filter(Button.class::isInstance)
                .map(Button.class::cast).filter(button -> button.isVisible() && button.getText().equals(title))
                .findFirst().orElseThrow(() -> new AssertionError("Missing dashboard button " + title));
    }

    private static boolean hasText(Dashboard dashboard, String text) {
        return dashboard.view().lookupAll(".label").stream().filter(Label.class::isInstance)
                .map(Label.class::cast).anyMatch(label -> label.getText() != null && label.getText().contains(text));
    }

    @SuppressWarnings("unchecked")
    private static <T> void select(ListView<?> rows, T entry) {
        assertThat(rows.getItems().contains(entry), "Expected dashboard row: " + entry);
        ((ListView<T>) rows).getSelectionModel().select(entry);
    }
}
