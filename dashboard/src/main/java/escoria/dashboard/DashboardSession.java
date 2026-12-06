package escoria.dashboard;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.beans.property.ReadOnlyLongWrapper;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.util.Duration;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import static com.fasterxml.jackson.databind.node.JsonNodeFactory.instance;

/** Owns one attachment and its JavaFX projections. All state belongs to the FX thread. */
final class DashboardSession implements AutoCloseable {
    private final Path applicationData;
    private final Path launcher;
    private final ReadOnlyBooleanWrapper connected = new ReadOnlyBooleanWrapper();
    private final ReadOnlyBooleanWrapper connecting = new ReadOnlyBooleanWrapper();
    private final ReadOnlyStringWrapper status = new ReadOnlyStringWrapper("Core disconnected");
    final ReadOnlyStringWrapper problem = new ReadOnlyStringWrapper("");
    final ReadOnlyObjectWrapper<JsonNode> catalog = new ReadOnlyObjectWrapper<>(instance.objectNode());
    final ReadOnlyObjectWrapper<JsonNode> executions = new ReadOnlyObjectWrapper<>(instance.arrayNode());
    final ReadOnlyObjectWrapper<JsonNode> questions = new ReadOnlyObjectWrapper<>(instance.arrayNode());
    final ReadOnlyLongWrapper observationsRevision = new ReadOnlyLongWrapper();
    private final PauseTransition refreshDelay = new PauseTransition(Duration.millis(75));
    private final Map<String, List<PendingOutcome>> pendingOutcomes = new HashMap<>();
    private CoreClient client;
    private Thread connector;
    private Instant lastObserved;
    private boolean closed;
    private boolean stopping;
    private boolean restart;
    private boolean stopAcknowledged;
    private boolean refreshing;
    private boolean refreshRequested;
    private long catalogRequest;

    private record PendingOutcome(Consumer<JsonNode> inspect, Consumer<String> error) {}

    DashboardSession(Path applicationData, Path launcher) {
        this.applicationData = applicationData;
        this.launcher = launcher;
        refreshDelay.setOnFinished(event -> refreshWork());
    }

    JsonNode catalog() { return catalog.get(); }
    Instant lastObserved() { return lastObserved; }
    ReadOnlyBooleanProperty connectedProperty() { return connected.getReadOnlyProperty(); }
    ReadOnlyBooleanProperty connectingProperty() { return connecting.getReadOnlyProperty(); }
    String status() { return status.get(); }
    javafx.beans.property.ReadOnlyStringProperty statusProperty() { return status.getReadOnlyProperty(); }

    void connect(boolean mayLaunch) {
        if (closed || connecting.get() || client != null) return;
        connecting.set(true);
        status.set("Connecting to core…");
        problem.set("");
        var eventsQueued = new AtomicBoolean();
        connector = Thread.ofVirtual().name("dashboard-core-attachment").start(() -> {
            try {
                Consumer<ObjectNode> listener = event -> {
                    String name = event.path("name").asText();
                    if ((name.equals("execution.changed") || name.equals("interaction.requested"))
                            && eventsQueued.compareAndSet(false, true)) {
                        Platform.runLater(() -> {
                            eventsQueued.set(false);
                            if (client != null) refreshDelay.play();
                        });
                    }
                };
                CoreClient attachment = mayLaunch && launcher != null
                        ? CoreClient.attachOrLaunch(applicationData, launcher, listener)
                        : CoreClient.attach(applicationData, listener);
                Platform.runLater(() -> attach(attachment));
            } catch (IOException | InterruptedException | RuntimeException failure) {
                Platform.runLater(() -> {
                    if (closed) return;
                    connecting.set(false);
                    status.set("Core disconnected");
                    String guidance = mayLaunch && launcher == null
                            ? " Start the core separately or provide --core-launcher=<path>." : "";
                    problem.set(message(failure) + guidance);
                });
            }
        });
    }

    private void attach(CoreClient attachment) {
        if (closed) {
            attachment.close();
            return;
        }
        client = attachment;
        attachment.disconnected().thenAccept(failure -> Platform.runLater(() -> disconnected(attachment, failure)));
        status.set("Core connected");
        connecting.set(false);
        connected.set(true);
        refreshCatalog();
        refreshWork();
    }

    private void disconnected(CoreClient source, Exception failure) {
        if (client != source) return;
        client = null;
        refreshDelay.stop();
        refreshing = false;
        refreshRequested = false;
        boolean stopped = stopping && stopAcknowledged;
        boolean shouldRestart = stopped && restart;
        stopping = false;
        restart = false;
        stopAcknowledged = false;
        connected.set(false);
        status.set(stopped ? "Core stopped" : "Core disconnected");
        if (!stopped) problem.set(message(failure));
        if (shouldRestart) connect(true);
    }

    void stop(boolean restartAfterStop) {
        if (client == null || stopping) return;
        CoreClient source = client;
        stopping = true;
        restart = restartAfterStop;
        status.set("Stopping core…");
        request("core.stop", instance.objectNode(), response -> {
            stopAcknowledged = true;
        }, error -> {
            if (source != client) return;
            stopping = false;
            restart = false;
            status.set("Core connected");
            problem.set(error);
        });
    }

    void request(String method, ObjectNode params, Consumer<JsonNode> success, Consumer<String> error) {
        CoreClient source = client;
        if (source == null) {
            error.accept("The core is disconnected.");
            return;
        }
        source.request(method, params).whenComplete((result, failure) -> Platform.runLater(() -> {
            if (closed) return;
            if (failure != null) error.accept(message(failure));
            else if (source == client) success.accept(result);
            else error.accept("The core connection changed before the response could be used.");
        }));
    }

    void refreshCatalog() {
        if (client == null) return;
        long expected = ++catalogRequest;
        request("operation.list", instance.objectNode(), response -> {
            if (expected == catalogRequest && !response.equals(catalog.get())) catalog.set(response);
        }, problem::set);
    }

    void refreshWork() {
        if (client == null || stopping) return;
        if (refreshing) {
            refreshRequested = true;
            return;
        }
        refreshing = true;
        CoreClient source = client;
        var requests = new int[] {2};
        Runnable finished = () -> {
            if (source != client || --requests[0] != 0) return;
            refreshing = false;
            observationsRevision.set(observationsRevision.get() + 1);
            if (refreshRequested) {
                refreshRequested = false;
                refreshDelay.play();
            }
        };
        Consumer<String> failed = error -> {
            if (source == client && !stopping) problem.set(error);
            finished.run();
        };
        request("execution.list", instance.objectNode(), response -> {
            lastObserved = Instant.now();
            var latest = response.path("executions");
            if (!latest.equals(executions.get())) executions.set(latest);
            completeOutcomes(latest);
            finished.run();
        }, failed);
        request("interaction.pending", instance.objectNode(), response -> {
            var latest = response.path("interactions");
            if (!latest.equals(questions.get())) questions.set(latest);
            finished.run();
        }, failed);
    }

    void invoke(String operationId, JsonNode input, Consumer<JsonNode> onInspection, Consumer<String> error) {
        var params = instance.objectNode().put("operationId", operationId);
        params.putObject("arguments").set("input", input);
        invoke(params, id -> watch(id, onInspection, error), error);
    }

    void invoke(ObjectNode params, Consumer<String> onAccepted, Consumer<String> error) {
        request("operation.invoke", params, response -> {
            onAccepted.accept(response.path("executionId").asText());
            refreshWork();
        }, error);
    }

    void watch(String id, Consumer<JsonNode> onInspection, Consumer<String> error) {
        pendingOutcomes.computeIfAbsent(id, key -> new ArrayList<>()).add(new PendingOutcome(onInspection, error));
        completeOutcomes(executions.get());
    }

    private void completeOutcomes(JsonNode latest) {
        for (var execution : latest) {
            if (isActive(execution)) continue;
            String id = execution.path("executionId").asText();
            var waiting = pendingOutcomes.remove(id);
            if (waiting == null) continue;
            inspect(id, result -> waiting.forEach(outcome -> outcome.inspect().accept(result)),
                    error -> waiting.forEach(outcome -> outcome.error().accept(error)));
        }
    }

    void inspect(String id, Consumer<JsonNode> success, Consumer<String> error) {
        request("execution.inspect", instance.objectNode().put("executionId", id), success, error);
    }

    static boolean isActive(JsonNode execution) {
        String state = execution.path("state").asText();
        return state.equals("running") || state.equals("waitingForAnswer");
    }

    static String message(Throwable failure) {
        while (failure instanceof CompletionException && failure.getCause() != null) failure = failure.getCause();
        if (failure.getMessage() != null && !failure.getMessage().isBlank()) return failure.getMessage();
        return failure.toString();
    }

    @Override
    public void close() {
        closed = true;
        refreshDelay.stop();
        if (connector != null) connector.interrupt();
        if (client != null) client.close();
        client = null;
        pendingOutcomes.clear();
    }
}
