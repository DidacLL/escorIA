package escoria.protocol;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.List;
import java.util.UUID;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * Loopback TCP client used by frontends (Dashboard, Companion, tools) to talk to the resident Core.
 *
 * <p>Requests are sequential over a single socket connection ({@link #request(Request)} is synchronized).
 * Disconnecting a client never interrupts ongoing Runs in the Core.
 */
public class CoreClient {

    private static final int CONNECT_TIMEOUT_MS = 1000;

    private final ObjectMapper mapper =
        JsonMapper.builder().build();

    private volatile Socket socket;

    /** Opens a loopback TCP connection to the resident Core on {@link LocalProtocol#PORT}. */
    public void connect() throws IOException {
        var next = new Socket();
        next.connect(
            new InetSocketAddress(InetAddress.getLoopbackAddress(), LocalProtocol.PORT),
            CONNECT_TIMEOUT_MS
        );
        socket = next;
    }

    /** Closes the connection to the Core without waiting on in-flight requests or interrupting Runs. */
    public void disconnect() throws IOException {
        Socket current = socket;
        socket = null;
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

        Socket current = socket;
        if (current == null || current.isClosed()) {
            throw new IOException("Not connected to Core");
        }

        LocalProtocol.write(
            current.getOutputStream(),
            request
        );

        Response response = LocalProtocol.read(
            current.getInputStream(),
            Response.class
        );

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

    /** Requests orderly shutdown and returns the identity of the stopping process. */
    public long stopCore() throws IOException {
        return request(new Request("stop", null)).result().asLong();
    }

    /** Interrupts an active Run by UUID; returns {@code true} if the Run was active. */
    public boolean stopRun(UUID id) throws IOException {
        var response = request(new Request("stopRun", mapper.valueToTree(id)));
        return response.result().asBoolean();
    }

    /** Returns all concrete Trigger subclasses discovered by Core with their config schemas. */
    public List<TriggerTypeDTO> getTriggerTypes() throws IOException {
        var response = request(new Request("getTriggerTypes", null));
        return List.of(mapper.treeToValue(response.result(), TriggerTypeDTO[].class));
    }

    /** Returns all persisted triggers configured in Core. */
    public List<TriggerDTO> getTriggers() throws IOException {
        var response = request(new Request("getTriggers", null));
        return List.of(mapper.treeToValue(response.result(), TriggerDTO[].class));
    }

    /** Creates or updates a trigger in Core and returns the saved record (with assigned UUID). */
    public TriggerDTO saveTrigger(TriggerDTO trigger) throws IOException {
        var response = request(new Request("saveTrigger", mapper.valueToTree(trigger)));
        return mapper.treeToValue(response.result(), TriggerDTO.class);
    }

    /** Enables or disables a trigger live without restarting Core. */
    public void setTriggerEnabled(UUID id, boolean enabled) throws IOException {
        request(new Request(
            "setTriggerEnabled",
            mapper.valueToTree(new TriggerEnabledUpdate(id, enabled))
        ));
    }

    /** Deletes a persisted trigger and stops it if active. */
    public void deleteTrigger(UUID id) throws IOException {
        request(new Request("deleteTrigger", mapper.valueToTree(id)));
    }

    /** Declares a named event so Dashboard can list it when configuring {@code EventTrigger}s. */
    public void declareEvent(String name, String description) throws IOException {
        request(new Request(
            "declareEvent",
            mapper.valueToTree(new DeclaredEvent(name, description))
        ));
    }

    /** Returns all declared event names known to Core. */
    public List<DeclaredEvent> getEvents() throws IOException {
        var response = request(new Request("getEvents", null));
        return List.of(mapper.treeToValue(response.result(), DeclaredEvent[].class));
    }

    /** Emits a named event to Core, firing every enabled {@code EventTrigger} bound to it. */
    public void emit(String name, Object payload) throws IOException {
        request(new Request(
            "emit",
            mapper.valueToTree(new EventEmission(name, payload == null ? null : mapper.valueToTree(payload)))
        ));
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
