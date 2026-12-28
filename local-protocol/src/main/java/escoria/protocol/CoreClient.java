package escoria.protocol;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.StandardProtocolFamily;
import java.net.StandardSocketOptions;
import java.net.UnixDomainSocketAddress;
import java.nio.channels.SocketChannel;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * Local IPC client used by frontends (Dashboard, Companion, tools) to talk to the resident Core.
 *
 * <p>Connects by default over the OS-native {@code AF_UNIX} socket resolved by
 * {@link LocalProtocol#defaultSocketPath()} (no hardcoded TCP port). Requests are sequential over
 * a single channel ({@link #request(Request)} is synchronized). Disconnecting a client never
 * interrupts ongoing Runs in the Core.
 */
public class CoreClient {

    private static final int CONNECT_TIMEOUT_MS = 1000;

    private final ObjectMapper mapper =
        JsonMapper.builder().build();

    private volatile SocketChannel channel;

    /** Opens an {@code AF_UNIX} connection to the resident Core for {@link ApplicationPaths#ROOT}. */
    public void connect() throws IOException {
        connect(LocalProtocol.defaultSocketPath());
    }

    /** Opens an {@code AF_UNIX} connection to the resident Core at {@code socketPath}. */
    public void connect(Path socketPath) throws IOException {
        Objects.requireNonNull(socketPath, "socketPath");
        var next = SocketChannel.open(UnixDomainSocketAddress.of(socketPath));
        channel = next;
    }

    /** Opens a loopback TCP connection to a Core explicitly bound to {@code port} (e.g. test fixtures). */
    public void connect(int port) throws IOException {
        var next = SocketChannel.open(StandardProtocolFamily.INET);
        try {
            next.setOption(StandardSocketOptions.TCP_NODELAY, true);
            next.socket().connect(
                new InetSocketAddress(InetAddress.getLoopbackAddress(), port),
                CONNECT_TIMEOUT_MS
            );
            channel = next;
        } catch (IOException failure) {
            try {
                next.close();
            } catch (IOException ignored) {
                // Best-effort cleanup.
            }
            throw failure;
        }
    }

    /** Closes the connection to the Core without waiting on in-flight requests or interrupting Runs. */
    public void disconnect() throws IOException {
        SocketChannel current = channel;
        channel = null;
        if (current != null) {
            current.close();
        }
    }

    /**
     * Sends one framed JSON request and blocks for its matching response.
     * Throws {@link IllegalStateException} if the Core returned an error message.
     */
    private synchronized Response request(
        Request request
    ) throws IOException {

        SocketChannel current = channel;
        if (current == null || !current.isOpen()) {
            throw new IOException("Not connected to Core");
        }

        LocalProtocol.write(current, request);
        Response response = LocalProtocol.read(current, Response.class);

        if (response.error() != null) {
            throw new IllegalStateException(response.error());
        }

        return response;
    }

    /** Returns all Operations discovered by the Core at startup. */
    public List<OperationDTO> getOperations() throws IOException {
        var response = request(new Request("getOperations", null));

        return List.of(
            mapper.treeToValue(
                response.result(), OperationDTO[].class
            )
        );
    }

    /** Returns all Family interfaces discovered by the Core at startup. */
    public List<FamilyDTO> getFamilies() throws IOException {
        var response = request(new Request("getFamilies", null));

        return List.of(
            mapper.treeToValue(
                response.result(), FamilyDTO[].class
            )
        );
    }

    /** Reads Core's installed and currently available system resources on demand. */
    public SystemResources getSystemResources() throws IOException {
        var response = request(new Request("getSystemResources", null));
        return mapper.treeToValue(response.result(), SystemResources.class);
    }

    /** Returns lightweight summaries for all Runs retained in memory for the current session. */
    public List<RunSummary> getSessionRunSummaries() throws IOException {
        var response = request(new Request("getSessionRunSummaries", null));

        return List.of(
            mapper.treeToValue(response.result(), RunSummary[].class)
        );
    }

    /** Returns lightweight summaries for all Runs (SQLite history overlaid with current session Runs). */
    public List<RunSummary> getRunSummaries() throws IOException {
        var response = request(new Request("getRunSummaries", null));

        return List.of(
            mapper.treeToValue(response.result(), RunSummary[].class)
        );
    }

    /** Returns the recorded Run for the given UUID, or {@code null} if not found. */
    public RunDTO getRun(UUID id) throws IOException {
        var response = request(new Request("getRun", mapper.valueToTree(id)));
        return mapper.treeToValue(response.result(), RunDTO.class);
    }

    /**
     * Requests interruption of a single active Run without affecting unrelated Runs.
     *
     * @return {@code true} if the Run was active and interruption was signaled, {@code false} otherwise
     */
    public boolean stopRun(UUID id) throws IOException {
        var response = request(new Request("stopRun", mapper.valueToTree(id)));
        return response.result().asBoolean();
    }

    /** Returns all saved editable Routine sources stored in SQLite. */
    public List<RoutineSource> getRoutines() throws IOException {
        var response = request(new Request("getRoutines", null));
        return List.of(mapper.treeToValue(response.result(), RoutineSource[].class));
    }

    /** Saves an editable Routine source without compiling it. */
    public void saveRoutine(RoutineSource source) throws IOException {
        request(new Request("saveRoutine", mapper.valueToTree(source)));
    }

    /** Deletes a saved Routine. A compiled copy already loaded by Core stays available until restart. */
    public void deleteRoutine(String className) throws IOException {
        request(new Request("deleteRoutine", mapper.valueToTree(className)));
    }

    /** Saves the Routine source and compiles it in the Core, returning compiler diagnostics. */
    public CompilationResult compileRoutine(RoutineSource source) throws IOException {
        var response = request(
            new Request("compileRoutine", mapper.valueToTree(source))
        );
        return mapper.treeToValue(response.result(), CompilationResult.class);
    }

    /** Returns all pending notifications and unanswered questions currently queued in the Core. */
    public List<Notification> getNotifications() throws IOException {
        var response = request(new Request("getNotifications", null));
        return List.of(mapper.treeToValue(response.result(), Notification[].class));
    }

    /** Sends an owner reply (or dismissal with {@code null} answer) for a pending notification. */
    public void respondNotification(UUID id, String answer) throws IOException {
        request(new Request(
            "respondNotification",
            mapper.valueToTree(new NotificationResponse(id, answer))
        ));
    }

    /** Returns all Trigger types discovered by the Core at startup. */
    public List<TriggerTypeDTO> getTriggerTypes() throws IOException {
        var response = request(new Request("getTriggerTypes", null));
        return List.of(mapper.treeToValue(response.result(), TriggerTypeDTO[].class));
    }

    /** Returns all configured Triggers persisted in the Core. */
    public List<TriggerDTO> getTriggers() throws IOException {
        var response = request(new Request("getTriggers", null));
        return List.of(mapper.treeToValue(response.result(), TriggerDTO[].class));
    }

    /** Creates and persists a new Trigger bound to an Operation, optionally enabling it immediately. */
    public TriggerDTO createTrigger(
        String triggerClass,
        String name,
        String operationClass,
        Object input,
        Object config,
        boolean enabled
    ) throws IOException {
        var arguments = new CreateTriggerRequest(
            triggerClass,
            name,
            operationClass,
            input == null ? null : mapper.valueToTree(input),
            config == null ? null : mapper.valueToTree(config),
            enabled
        );
        var response = request(new Request("createTrigger", mapper.valueToTree(arguments)));
        return mapper.treeToValue(response.result(), TriggerDTO.class);
    }

    /** Updates an existing Trigger's name, bound Operation, input, configuration and enabled state. */
    public TriggerDTO updateTrigger(
        UUID id,
        String name,
        String operationClass,
        Object input,
        Object config,
        boolean enabled
    ) throws IOException {
        var arguments = new UpdateTriggerRequest(
            id,
            name,
            operationClass,
            input == null ? null : mapper.valueToTree(input),
            config == null ? null : mapper.valueToTree(config),
            enabled
        );
        var response = request(new Request("updateTrigger", mapper.valueToTree(arguments)));
        return mapper.treeToValue(response.result(), TriggerDTO.class);
    }

    /** Enables or disables a persisted Trigger live without restarting Core. */
    public TriggerDTO setTriggerEnabled(UUID id, boolean enabled) throws IOException {
        var arguments = new TriggerEnableRequest(id, enabled);
        var response = request(new Request("setTriggerEnabled", mapper.valueToTree(arguments)));
        return mapper.treeToValue(response.result(), TriggerDTO.class);
    }

    /** Deletes a Trigger from Core and SQLite, stopping any active listener for it. */
    public void deleteTrigger(UUID id) throws IOException {
        request(new Request("deleteTrigger", mapper.valueToTree(id)));
    }

    /** Declares or updates a named event for discovery and {@code EventTrigger} binding. */
    public void declareEvent(String name, String description) throws IOException {
        var arguments = new DeclaredEventDTO(name, description);
        request(new Request("declareEvent", mapper.valueToTree(arguments)));
    }

    /** Returns all declared named events ordered by name. */
    public List<DeclaredEventDTO> getDeclaredEvents() throws IOException {
        var response = request(new Request("getDeclaredEvents", null));
        return List.of(mapper.treeToValue(response.result(), DeclaredEventDTO[].class));
    }

    /** Emits a named event with an optional payload, returning the UUIDs of any started Runs. */
    public List<UUID> emitEvent(String eventName, Object payload) throws IOException {
        var arguments = new EventEmissionDTO(
            eventName,
            payload == null ? null : mapper.valueToTree(payload)
        );
        var response = request(new Request("emitEvent", mapper.valueToTree(arguments)));
        return List.of(mapper.treeToValue(response.result(), UUID[].class));
    }

    /** Requests orderly shutdown and returns the identity of the stopping process. */
    public long stopCore() throws IOException {
        return request(new Request("stop", null)).result().asLong();
    }

    /**
     * Starts an Operation by fully qualified class name with the given input value and caller
     * identifier (e.g. {@code "dashboard"}, {@code "companion"}), returning the new Run's UUID
     * immediately.
     */
    public UUID run(
        String operationClass,
        Object input,
        String callerId
    ) throws IOException {

        var arguments = new RunRequest(
            operationClass,
            mapper.valueToTree(input),
            callerId
        );

        var request = new Request(
            "run",
            mapper.valueToTree(arguments)
        );

        Response response = request(request);

        return mapper.treeToValue(
            response.result(),
            UUID.class
        );
    }
}
