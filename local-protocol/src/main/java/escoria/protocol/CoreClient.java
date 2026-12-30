package escoria.protocol;

import java.io.IOException;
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
 * <p>Connects over the OS-native {@code AF_UNIX} socket resolved by
 * {@link LocalProtocol#defaultSocketPath()}. Requests are sequential over a single channel
 * ({@link #request(Request)} is synchronized). Disconnecting a client never interrupts ongoing
 * Runs in the Core.
 */
public class CoreClient {

    private static final ObjectMapper MAPPER =
        JsonMapper.builder().build();

    private final Object connectionLock = new Object();
    private volatile SocketChannel channel;

    /** Opens an {@code AF_UNIX} connection to the resident Core for {@link ApplicationPaths#ROOT}. */
    public void connect() throws IOException {
        connect(LocalProtocol.defaultSocketPath());
    }

    /** Opens an {@code AF_UNIX} connection to the resident Core at {@code socketPath}. */
    public void connect(Path socketPath) throws IOException {
        Objects.requireNonNull(socketPath, "socketPath");
        var next = SocketChannel.open(UnixDomainSocketAddress.of(socketPath));
        SocketChannel previous;
        synchronized (connectionLock) {
            previous = channel;
            channel = next;
        }
        if (previous != null) {
            previous.close();
        }
    }

    /** Returns whether this client currently holds an open connection to Core. */
    public boolean isConnected() {
        SocketChannel current = channel;
        return current != null && current.isOpen();
    }

    /** Closes the connection to the Core without waiting on in-flight requests or interrupting Runs. */
    public void disconnect() throws IOException {
        SocketChannel current;
        synchronized (connectionLock) {
            current = channel;
            channel = null;
        }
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

        Response response;
        try {
            LocalProtocol.write(current, request);
            response = LocalProtocol.read(current, Response.class);
        } catch (IOException | RuntimeException failure) {
            // Close the channel on any write/read/framing failure rather than reusing a desynchronized socket.
            try {
                disconnectIfCurrent(current);
            } catch (IOException cleanup) {
                failure.addSuppressed(cleanup);
            }
            throw failure;
        }

        if (response.error() != null) {
            throw new IllegalStateException(response.error());
        }

        return response;
    }

    private void disconnectIfCurrent(SocketChannel failed) throws IOException {
        synchronized (connectionLock) {
            if (channel != failed) {
                return;
            }
            channel = null;
        }
        failed.close();
    }

    /** Checks whether the resident Core is responding to requests. */
    public boolean ping() throws IOException {
        return request(new Request(Request.PING, null)).result().asBoolean();
    }

    /** Returns all Operations discovered by the Core at startup. */
    public List<OperationDTO> getOperations() throws IOException {
        var response = request(new Request("getOperations", null));

        return List.of(
            MAPPER.treeToValue(
                response.result(), OperationDTO[].class
            )
        );
    }

    /** Returns all Family interfaces discovered by the Core at startup. */
    public List<FamilyDTO> getFamilies() throws IOException {
        var response = request(new Request("getFamilies", null));

        return List.of(
            MAPPER.treeToValue(
                response.result(), FamilyDTO[].class
            )
        );
    }

    /** Reads Core's installed and currently available system resources on demand. */
    public SystemResources getSystemResources() throws IOException {
        var response = request(new Request("getSystemResources", null));
        return MAPPER.treeToValue(response.result(), SystemResources.class);
    }

    /** Returns lightweight summaries for all Runs retained in memory for the current session. */
    public List<RunSummary> getSessionRunSummaries() throws IOException {
        var response = request(new Request("getSessionRunSummaries", null));

        return List.of(
            MAPPER.treeToValue(response.result(), RunSummary[].class)
        );
    }

    /** Returns summaries of Runs currently active in Core. */
    public List<RunSummary> getActiveRunSummaries() throws IOException {
        var response = request(new Request("getActiveRunSummaries", null));
        return List.of(MAPPER.treeToValue(response.result(), RunSummary[].class));
    }

    /** Returns changed session summaries. Supply zero for the first request after connecting. */
    public RunSummaryUpdate getSessionRunSummaries(long afterRevision) throws IOException {
        var response = request(new Request("getSessionRunSummaryUpdates", MAPPER.valueToTree(afterRevision)));
        return MAPPER.treeToValue(response.result(), RunSummaryUpdate.class);
    }

    /** Returns the latest session summaries by most recent lifecycle change. */
    public List<RunSummary> getRecentSessionRunSummaries(int limit) throws IOException {
        var response = request(new Request("getRecentSessionRunSummaries", MAPPER.valueToTree(limit)));
        return List.of(MAPPER.treeToValue(response.result(), RunSummary[].class));
    }

    /** Returns lightweight summaries for all Runs (SQLite history overlaid with current session Runs). */
    public List<RunSummary> getRunSummaries() throws IOException {
        var response = request(new Request("getRunSummaries", null));

        return List.of(
            MAPPER.treeToValue(response.result(), RunSummary[].class)
        );
    }

    /** Returns session summaries filtered by caller and bounded by most recent start time. */
    public List<RunSummary> getSessionRunSummaries(String callerId, int limit) throws IOException {
        return queryRunSummaries("getSessionRunSummaries", callerId, limit);
    }

    /** Queries history and live summaries without transferring unrelated Run summaries. */
    public List<RunSummary> getRunSummaries(String callerId, int limit) throws IOException {
        return queryRunSummaries("getRunSummaries", callerId, limit);
    }

    private List<RunSummary> queryRunSummaries(String method, String callerId, int limit) throws IOException {
        var arguments = MAPPER.createObjectNode();
        arguments.put("callerId", callerId);
        arguments.put("limit", limit);
        var response = request(new Request(method, arguments));
        return List.of(MAPPER.treeToValue(response.result(), RunSummary[].class));
    }

    /** Returns the recorded Run for the given UUID, or {@code null} if not found. */
    public RunDTO getRun(UUID id) throws IOException {
        var response = request(new Request("getRun", MAPPER.valueToTree(id)));
        return MAPPER.treeToValue(response.result(), RunDTO.class);
    }

    /**
     * Requests interruption of a single active Run without affecting unrelated Runs.
     *
     * @return {@code true} if the Run was active and interruption was signaled, {@code false} otherwise
     */
    public boolean stopRun(UUID id) throws IOException {
        var response = request(new Request("stopRun", MAPPER.valueToTree(id)));
        return response.result().asBoolean();
    }

    /** Returns all saved editable Routine sources stored in SQLite. */
    public List<RoutineSource> getRoutines() throws IOException {
        var response = request(new Request("getRoutines", null));
        return List.of(MAPPER.treeToValue(response.result(), RoutineSource[].class));
    }

    /** Saves an editable Routine source without compiling it. */
    public void saveRoutine(RoutineSource source) throws IOException {
        request(new Request("saveRoutine", MAPPER.valueToTree(source)));
    }

    /** Deletes a saved Routine. A compiled copy already loaded by Core stays available until restart. */
    public void deleteRoutine(String className) throws IOException {
        request(new Request("deleteRoutine", MAPPER.valueToTree(className)));
    }

    /** Saves the Routine source and compiles it in the Core, returning compiler diagnostics. */
    public CompilationResult compileRoutine(RoutineSource source) throws IOException {
        var response = request(
            new Request("compileRoutine", MAPPER.valueToTree(source))
        );
        return MAPPER.treeToValue(response.result(), CompilationResult.class);
    }

    /** Returns all pending notifications and unanswered questions currently queued in the Core. */
    public List<Notification> getNotifications() throws IOException {
        var response = request(new Request("getNotifications", null));
        return List.of(MAPPER.treeToValue(response.result(), Notification[].class));
    }

    /** Sends an owner reply (or dismissal with {@code null} answer) for a pending notification. */
    public void respondNotification(UUID id, String answer) throws IOException {
        request(new Request(
            "respondNotification",
            MAPPER.valueToTree(new NotificationResponse(id, answer))
        ));
    }

    /** Returns all Trigger types discovered by the Core at startup. */
    public List<TriggerTypeDTO> getTriggerTypes() throws IOException {
        var response = request(new Request("getTriggerTypes", null));
        return List.of(MAPPER.treeToValue(response.result(), TriggerTypeDTO[].class));
    }

    /** Returns all configured Triggers persisted in the Core. */
    public List<TriggerDTO> getTriggers() throws IOException {
        var response = request(new Request("getTriggers", null));
        return List.of(MAPPER.treeToValue(response.result(), TriggerDTO[].class));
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
            input == null ? null : MAPPER.valueToTree(input),
            config == null ? null : MAPPER.valueToTree(config),
            enabled
        );
        var response = request(new Request("createTrigger", MAPPER.valueToTree(arguments)));
        return MAPPER.treeToValue(response.result(), TriggerDTO.class);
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
            input == null ? null : MAPPER.valueToTree(input),
            config == null ? null : MAPPER.valueToTree(config),
            enabled
        );
        var response = request(new Request("updateTrigger", MAPPER.valueToTree(arguments)));
        return MAPPER.treeToValue(response.result(), TriggerDTO.class);
    }

    /** Enables or disables a persisted Trigger live without restarting Core. */
    public TriggerDTO setTriggerEnabled(UUID id, boolean enabled) throws IOException {
        var arguments = new TriggerEnableRequest(id, enabled);
        var response = request(new Request("setTriggerEnabled", MAPPER.valueToTree(arguments)));
        return MAPPER.treeToValue(response.result(), TriggerDTO.class);
    }

    /** Deletes a Trigger from Core and SQLite, stopping any active listener for it. */
    public void deleteTrigger(UUID id) throws IOException {
        request(new Request("deleteTrigger", MAPPER.valueToTree(id)));
    }

    /** Declares or updates a named event for discovery and {@code EventTrigger} binding. */
    public void declareEvent(String name, String description) throws IOException {
        var arguments = new DeclaredEventDTO(name, description);
        request(new Request("declareEvent", MAPPER.valueToTree(arguments)));
    }

    /** Returns all declared named events ordered by name. */
    public List<DeclaredEventDTO> getDeclaredEvents() throws IOException {
        var response = request(new Request("getDeclaredEvents", null));
        return List.of(MAPPER.treeToValue(response.result(), DeclaredEventDTO[].class));
    }

    /** Emits a named event with an optional payload, returning the UUIDs of any started Runs. */
    public List<UUID> emitEvent(String eventName, Object payload) throws IOException {
        var arguments = new EventEmissionDTO(
            eventName,
            payload == null ? null : MAPPER.valueToTree(payload)
        );
        var response = request(new Request("emitEvent", MAPPER.valueToTree(arguments)));
        return List.of(MAPPER.treeToValue(response.result(), UUID[].class));
    }

    /** Activates a specific enabled Trigger by ID with optional event data, returning its Run UUID or null. */
    public UUID fireTrigger(UUID id, Object payload) throws IOException {
        var arguments = new FireTriggerRequest(
            id,
            payload == null ? null : MAPPER.valueToTree(payload)
        );
        var response = request(new Request("fireTrigger", MAPPER.valueToTree(arguments)));
        if (response.result() == null || response.result().isNull()) {
            return null;
        }
        return MAPPER.treeToValue(response.result(), UUID.class);
    }

    /** Requests orderly shutdown and returns the identity of the stopping process. */
    public long stopCore() throws IOException {
        return request(new Request(Request.STOP, null)).result().asLong();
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
            MAPPER.valueToTree(input),
            callerId
        );

        var request = new Request(
            "run",
            MAPPER.valueToTree(arguments)
        );

        Response response = request(request);

        return MAPPER.treeToValue(
            response.result(),
            UUID.class
        );
    }
}
