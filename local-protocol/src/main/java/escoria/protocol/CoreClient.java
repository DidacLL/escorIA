package escoria.protocol;

import java.io.IOException;
import java.net.InetAddress;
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

    private final ObjectMapper mapper =
        JsonMapper.builder().build();

    private Socket socket;

    /** Opens a loopback TCP connection to the resident Core on {@link LocalProtocol#PORT}. */
    public void connect() throws IOException {
        socket = new Socket(
            InetAddress.getLoopbackAddress(),
            LocalProtocol.PORT
        );
    }

    /** Closes the connection to the Core without affecting running Operations. */
    public void disconnect() throws IOException {
        if (socket != null) {
            socket.close();
            socket = null;
        }
    }

    /**
     * Sends one framed JSON request and blocks for its matching response.
     * Throws {@link IllegalStateException} if the Core returned an error message.
     */
    private synchronized Response request(
        Request request
    ) throws IOException {

        LocalProtocol.write(
            socket.getOutputStream(),
            request
        );

        Response response = LocalProtocol.read(
            socket.getInputStream(),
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

    /** Saves the Routine source and compiles it in the Core, returning compiler diagnostics. */
    public CompilationResult compileRoutine(RoutineSource source) throws IOException {
        var response = request(
            new Request("compileRoutine", mapper.valueToTree(source))
        );
        return mapper.treeToValue(response.result(), CompilationResult.class);
    }

    /**
     * Starts an Operation by fully qualified class name with no caller identifier.
     * Prefer {@link #run(String, Object, String)} so Activity can show which surface initiated the Run.
     */
    public UUID run(
        String operationClass,
        Object input
    ) throws IOException {
        return run(operationClass, input, null);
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

    // TODO: Add owner-question / answer endpoints once asynchronous owner interaction is designed.
}
