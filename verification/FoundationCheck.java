import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import escoria.dashboard.CoreClient;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.LinkedBlockingQueue;

import static java.util.concurrent.TimeUnit.SECONDS;

/** Invokes the real core using the dashboard's production client in a separate JVM. */
class FoundationCheck {
    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;
    private static final String OPERATION = "files.properties";

    public static void main(String[] args) throws Exception {
        String java = ProcessHandle.current().info().command().orElseThrow();
        Process core = new ProcessBuilder(java, "-cp", args[0], "escoria.core.CoreCheckServer")
                .redirectError(ProcessBuilder.Redirect.INHERIT).start();
        try {
            BufferedReader witness = core.inputReader(StandardCharsets.UTF_8);
            int port = Integer.parseInt(readWitness(witness));
            var events = new LinkedBlockingQueue<ObjectNode>();
            try (var client = new CoreClient(port, events::add)) {
                verify(client, events);
            }
        } finally {
            core.destroy();
            if (!core.waitFor(5, SECONDS)) {
                core.destroyForcibly().waitFor();
            }
        }
        System.out.println("Verified files.properties through the dashboard client and core on loopback.");
    }

    private static void verify(CoreClient client, BlockingQueue<ObjectNode> events)
            throws Exception {
        var list = client.request("operation.list", JSON.objectNode());
        var invalid = invoke(client, JSON.numberNode(7));
        JsonNode listing = list.get(10, SECONDS);
        JsonNode registration = listing.required("operations").valueStream()
                .filter(row -> OPERATION.equals(row.path("operationId").textValue())).findFirst().orElseThrow();
        check(registration.required("available").booleanValue(), "Operation unavailable: " + registration);
        check(!registration.required("name").asText().isBlank(), "Missing Operation name");
        Set<String> families = new HashSet<>();
        for (var family : listing.required("families")) {
            families.add(family.required("family").textValue());
        }
        check(families.containsAll(Set.of("escoria.callable.files.IdentifyLineEdits",
                "escoria.callable.learning.ClassifyExamples", "escoria.callable.recognition.RecognizeImageText",
                "escoria.callable.recognition.TranscribeSpeech", "escoria.callable.semantic.RankText",
                "escoria.callable.semantic.RetrieveText", "escoria.callable.semantic.ChooseText",
                "escoria.callable.semantic.ChooseByCriterion", "escoria.callable.semantic.JudgeEvidence",
                "escoria.callable.text.ExtractEvidence", "escoria.callable.text.SummarizeText",
                "escoria.callable.text.ReformulateText")), "Missing public family: " + families);
        expectRequestError(invalid);
        expectRequestError(invoke(client, JSON.textNode("relative.txt")));

        Path fixture = Files.createTempDirectory("escoria-foundation-");
        Path file = fixture.resolve("café-測試.txt");
        Path directory = fixture.resolve("folder");
        try {
            Files.writeString(file, "A local file with non-ASCII text: àéí\n");
            Files.createDirectory(directory);
            completedCall(client, events, file, "REGULAR_FILE");
            completedCall(client, events, directory, "DIRECTORY");
            Path missing = fixture.resolve("missing.txt");
            check(Files.notExists(missing), "Missing-path test fixture must not exist");
            completedCall(client, events, missing, "MISSING");
        } finally {
            Files.deleteIfExists(file);
            Files.deleteIfExists(directory);
            Files.delete(fixture);
        }
    }

    private static CompletableFuture<JsonNode> invoke(CoreClient client, JsonNode input) {
        ObjectNode params = JSON.objectNode().put("operationId", OPERATION);
        params.putObject("arguments").set("input", input);
        return client.request("operation.invoke", params);
    }

    private static void completedCall(CoreClient client, BlockingQueue<ObjectNode> events,
                                      Path path, String outcome) throws Exception {
        String id = invoke(client, JSON.textNode(path.toString())).get(10, SECONDS).required("executionId").textValue();
        UUID.fromString(id);
        for (;;) {
            ObjectNode event = events.poll(10, SECONDS);
            check(event != null, "Timed out waiting for " + id);
            if (!id.equals(event.path("data").path("executionId").textValue())) continue;
            check("execution.changed".equals(event.path("name").textValue())
                            && id.equals(event.path("data").path("executionId").textValue()),
                    "Expected execution.changed for " + id + ", got " + event);
            var inspection = client.request("execution.inspect", JSON.objectNode().put("executionId", id))
                    .get(10, SECONDS);
            var state = inspection.required("execution").required("state").asText();
            if ("running".equals(state)) continue;
            var observed = inspection.required("calls").get(0);
            check(observed.required("inputType").asText().equals("java.nio.file.Path")
                    && observed.required("outputType").asText().equals("escoria.callable.files.FileInfo"),
                    "Missing executed declaration: " + observed);
            check(observed.required("input").asText().equals(path.toString()), "Unexpected Java input: " + observed);
            if ("MISSING".equals(outcome)) {
                check("failed".equals(state) && "java.nio.file.NoSuchFileException".equals(
                        observed.required("exception").required("type").asText()), "Unexpected failure: " + observed);
            } else {
                var attributes = Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                var result = observed.required("result");
                check("returned".equals(state) && outcome.equals(result.required("kind").asText())
                        && result.required("path").asText().equals(path.toString())
                        && (attributes.isRegularFile() ? result.required("sizeBytes").longValue() == attributes.size()
                                : result.required("sizeBytes").isNull())
                        && result.required("creationTime").asText().equals(attributes.creationTime().toInstant().toString())
                        && result.required("lastModified").asText().equals(attributes.lastModifiedTime().toInstant().toString())
                        && result.required("lastAccess").isTextual(), "Unexpected Java outcome: " + result);
            }
            return;
        }
    }
    private static String readWitness(BufferedReader witness) throws Exception {
        var next = new FutureTask<String>(witness::readLine);
        Thread.startVirtualThread(next);
        String line = next.get(10, SECONDS);
        check(line != null, "Core exited before reporting its observation");
        return line;
    }

    private static void expectRequestError(CompletableFuture<JsonNode> reply) throws Exception {
        try {
            JsonNode result = reply.get(10, SECONDS);
            throw new AssertionError("Invalid input accepted: " + result);
        } catch (ExecutionException problem) {
            check(problem.getCause() instanceof IOException error && !error.getMessage().isBlank(),
                    "Expected an informative request error: " + problem);
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
