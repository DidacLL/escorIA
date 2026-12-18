package escoria.protocol;

import java.io.IOException;
import java.net.Socket;
import java.util.List;
import java.util.UUID;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

public class CoreClient {

    private final String host;
    private final int port;

    private final ObjectMapper mapper =
        JsonMapper.builder().build();

    private Socket socket;

    public CoreClient(String host, int port) {
        this.host = host;
        this.port = port;
    }

    public void connect() throws IOException {
        socket = new Socket(host, port);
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
