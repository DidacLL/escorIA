package escoria.protocol;

import java.io.IOException;
import java.net.InetAddress;
import java.net.Socket;
import java.util.List;
import java.util.UUID;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

public class CoreClient {

    private final ObjectMapper mapper =
        JsonMapper.builder().build();

    private Socket socket;

    public void connect() throws IOException {
        socket = new Socket(
            InetAddress.getLoopbackAddress(),
            LocalProtocol.PORT
        );
    }

    public void disconnect() throws IOException {
        if (socket != null) {
            socket.close();
            socket = null;
        }
    }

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

    public List<OperationDTO> getOperations() throws IOException {
        var response = request(new Request("getOperations", null));

        return List.of(
            mapper.treeToValue(
                response.result(), OperationDTO[].class
            )
        );
    }

    public List<FamilyDTO> getFamilies() throws IOException {
        var response = request(new Request("getFamilies", null));

        return List.of(
            mapper.treeToValue(
                response.result(), FamilyDTO[].class
            )
        );
    }

    public List<RunDTO> getActiveRuns() throws IOException {
        var response = request(new Request("getActiveRuns", null));

        return List.of(
            mapper.treeToValue(response.result(), RunDTO[].class)
        );
    }

    public List<RunDTO> getRuns() throws IOException {
        var response = request(new Request("getRuns", null));

        return List.of(
            mapper.treeToValue(response.result(), RunDTO[].class)
        );
    }

    public RunDTO getRun(UUID id) throws IOException {
        var response = request(new Request("getRun", mapper.valueToTree(id)));
        return mapper.treeToValue(response.result(), RunDTO.class);
    }

    public List<RoutineSource> getRoutines() throws IOException {
        var response = request(new Request("getRoutines", null));
        return List.of(mapper.treeToValue(response.result(), RoutineSource[].class));
    }

    public void saveRoutine(RoutineSource source) throws IOException {
        request(new Request("saveRoutine", mapper.valueToTree(source)));
    }

    public CompilationResult compileRoutine(RoutineSource source) throws IOException {
        var response = request(
            new Request("compileRoutine", mapper.valueToTree(source))
        );
        return mapper.treeToValue(response.result(), CompilationResult.class);
    }

    public UUID run(
        String operationClass,
        Object input
    ) throws IOException {

        var arguments = new RunRequest(
            operationClass,
            mapper.valueToTree(input)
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
