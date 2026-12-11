import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import escoria.dashboard.CoreClient;
import escoria.protocol.CoreEndpoint;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;

import static java.util.concurrent.TimeUnit.SECONDS;

/** Drives the production core across process boundaries using the dashboard's production client. */
class ResidentCoreCheck {
    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;
    private static final String CHOOSE = "escoria.callable.semantic.ChooseText";
    private static final String PATH = "java.nio.file.Path";
    private static final String STRING = "java.lang.String";
    private static final long TIMEOUT = 20;

    private final Path data;
    private final List<String> launcher;
    private Process core;

    private ResidentCoreCheck(Path data, List<String> launcher) {
        this.data = data;
        this.launcher = launcher;
    }

    public static void main(String[] args) throws Exception {
        String java = ProcessHandle.current().info().command().orElseThrow();
        List<String> launcher = args.length == 2 ? List.of(args[1])
                : List.of(java, "-cp", args[0], "escoria.core.CoreMain");
        Path root = Files.createTempDirectory("escoria-resident-check-").toAbsolutePath();
        try {
            var check = new ResidentCoreCheck(root, launcher);
            try {
                check.verify();
            } finally {
                check.endProcess();
            }
        } finally {
            try (var paths = Files.walk(root)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
            }
        }
        System.out.println("Verified resident execution, saved Routines, owner replies, inspection and restart.");
    }

    private void verify() throws Exception {
        Files.writeString(CoreEndpoint.descriptor(data), "malformed stale descriptor");
        Path fixture = data.resolve("café-測試.txt");
        Files.writeString(fixture, "original content");
        Path retained = data.resolve("retained.txt");
        String original = "// Café 🚀\r\n\treturn missingName;\r\n";
        String corrected = """
                var properties = operations().require("files.properties", Path.class, FileInfo.class).call(input);
                Files.writeString(input.resolveSibling("retained.txt"), properties.path().toString());
                reportEffect("Wrote retained.txt");
                Logger.getLogger(getClass().getName()).info("Recorded the original path");
                return properties.path().toString();
                """;

        start();
        String nested;
        String bytes;
        String raster;
        String first;
        String preferred;
        String nestedChoice;
        String mean;
        String duration;
        try (var client = attach()) {
            var duplicate = launch();
            require(duplicate.waitFor(5, SECONDS) && duplicate.exitValue() == 0, "Duplicate core kept running");
            try (var peer = attach()) {
                require(request(peer, "operation.list", JSON.objectNode()).path("operations").size() >= 3,
                        "The existing core stopped serving");
            }

            var before = request(client, "execution.list", JSON.objectNode()).path("executions").size();
            rejects(client, "operation.invoke", target("files.properties", JSON.numberNode(7)), "Expected a JSON string");
            rejects(client, "operation.invoke", target("files.properties", JSON.textNode("relative.txt")), "absolute");
            rejects(client, "operation.invoke", target("missing", JSON.textNode(fixture.toString())), "Unknown");
            require(request(client, "execution.list", JSON.objectNode()).path("executions").size() == before,
                    "Rejected inputs created a call");

            nested = save(client, null, "Save file path", declaration(PATH, STRING), original);
            var definition = request(client, "routine.get", key("routineId", nested));
            require(original.equals(definition.path("body").textValue()) && !definition.path("loaded").asBoolean(),
                    "A saved body changed or was activated before restart");
            require(definition.path("wrapper").path("prefix").asText().contains("extends Routine<"),
                    "Missing generated wrapper");

            bytes = save(client, null, "Read retained bytes", declaration(PATH, "byte[]"),
                    "return Files.readAllBytes(input);");
            mean = save(client, null, "Preserve exact mean state",
                    declaration("escoria.callable.NoInput", "escoria.callable.learning.MeanState"),
                    "return new MeanState(1, new java.math.BigDecimal(\"1234567890123456789.0012300\"));");
            duration = save(client, null, "Preserve duration",
                    declaration("escoria.callable.NoInput", "java.time.Duration"),
                    "return Duration.ofNanos(1);");
            raster = save(client, null, "Inspect a loaded raster",
                    declaration("escoria.callable.recognition.OcrInput", "java.awt.image.BufferedImage"),
                    "return input.image();");
            first = save(client, null, "Exact text choice", key("family", CHOOSE), """
                    return new ChoiceResult(input.candidates().stream()
                        .filter(candidate -> candidate.text().equals(input.query()))
                        .map(TextCandidate::id).findFirst());
                    """);
            preferred = save(client, null, "Alias choice", key("family", CHOOSE), """
                    return new ChoiceResult(input.candidates().stream()
                        .filter(candidate -> candidate.aliases().contains(input.query()))
                        .map(TextCandidate::id).findFirst());
                    """);
            nestedChoice = save(client, null, "Use preferred chooser",
                    declaration("escoria.callable.semantic.SelectionRequest", "escoria.callable.semantic.ChoiceResult"),
                    "return operations().preferred(ChooseText.class).call(input);");
            stop(client);
        }

        start();
        try (var client = attach()) {
            var invalid = request(client, "routine.get", key("routineId", nested));
            require(!invalid.path("loaded").asBoolean() && original.equals(invalid.path("body").textValue()),
                    "Invalid Routine became active or lost its saved text");
            var point = invalid.path("diagnostics").get(0);
            require(point.path("line").asInt() == 2 && point.path("offset").asInt() == original.indexOf("missingName"),
                    "Wrong compiler location: " + point);
            require(request(client, "routine.list", JSON.objectNode()).path("routines").size() == 8,
                    "Failed Routine hid a saved definition");
            require(save(client, nested, "Save file path", declaration(PATH, STRING), corrected).equals(nested),
                    "A correction allocated a new ID");
            require(request(client, "routine.get", key("routineId", nested)).path("restartRequired").asBoolean(),
                    "Correction should require restart");
            rejects(client, "operation.invoke", target(nested, JSON.textNode(fixture.toString())), "Unknown");

            var selection = JSON.objectNode().put("query", "Editor");
            selection.putArray("candidates").addObject().put("id", "exact").put("text", "Editor").putArray("aliases");
            selection.withArray("candidates").addObject().put("id", "alias").put("text", "Text tool")
                    .putArray("aliases").add("Editor");
            rejects(client, "operation.invoke", family(null, selection), "Select an implementation");
            choosePreference(client, "missing");
            rejects(client, "operation.invoke", family(null, selection), "Saved preference");
            require(selected(client, family(first, selection)).equals("exact"), "Explicit override applied preference");
            rejects(client, "operation.invoke", family("files.properties", selection), "does not implement");

            var badPreferences = JSON.objectNode().put(CHOOSE, true);
            request(client, "settings.save", settings(badPreferences));
            require(request(client, "operation.list", JSON.objectNode()).path("operations").isArray(),
                    "Malformed preference made discovery unavailable");
            require(!request(client, "settings.get", key("group", "familyPreferences")).path("problems").isEmpty(),
                    "Malformed preference was hidden");
            rejects(client, "operation.invoke", family(null, selection), "Expected a callable ID");
            choosePreference(client, preferred);
            require(selected(client, family(null, selection)).equals("alias"), "Direct choice lost saved preference");
            var composition = finished(client, invoke(client, target(nestedChoice, selection)));
            require(composition.path("calls").get(1).path("operationId").asText().equals(preferred)
                    && composition.path("calls").get(0).path("result").path("selectedId").asText().equals("alias"),
                    "Java lookup and direct resolution disagree: " + composition);
            stop(client);
        }

        start();
        String answered;
        var notifications = new LinkedBlockingQueue<ObjectNode>();
        var choose = JSON.objectNode().put("prompt", "Select an editor");
        choose.putArray("alternatives").add("Editor").add("Editor");
        try (var client = CoreClient.attach(data, notifications::add)) {
            answered = invoke(client, target("owner.choose", choose));
            var event = notifications.poll(TIMEOUT, SECONDS);
            require(event != null && event.path("name").asText().equals("execution.changed")
                    && event.path("data").path("executionId").asText().equals(answered),
                    "Started work did not emit an event after acknowledgement");
        }

        String retainedExecution;
        String failed;
        String interrupted;
        try (var client = attach()) {
            var question = pending(client, answered);
            require(question.path("operationId").asText().equals("owner.ask")
                    && question.path("prompt").asText().contains("2. Editor"), "Wrong nested question: " + question);
            require(inspect(client, answered).path("execution").path("state").asText().equals("waitingForAnswer"),
                    "Detached question not reflected in current state");
            rejects(client, "interaction.reply", key("interactionId", question.path("interactionId").asText())
                    .put("answer", 2), "Expected a string");

            require(request(client, "routine.get", key("routineId", nested)).path("loaded").asBoolean(),
                    "Corrected Routine did not load");
            retainedExecution = invoke(client, target(nested, JSON.textNode(fixture.toString())));
            var written = finished(client, retainedExecution);
            var parent = written.path("calls").get(0);
            var child = written.path("calls").get(1);
            require(parent.path("inputType").asText().equals(PATH)
                    && parent.path("outputType").asText().equals(STRING)
                    && child.path("inputType").asText().equals(PATH)
                    && child.path("outputType").asText().equals("escoria.callable.files.FileInfo"),
                    "Nested calls lost their executed declarations: " + written);
            require(child.path("parentCallId").equals(parent.path("callId"))
                    && child.path("operationId").asText().equals("files.properties")
                    && child.path("input").asText().equals(fixture.toString())
                    && child.path("result").path("path").asText().equals(fixture.toString())
                    && child.path("result").path("kind").asText().equals("REGULAR_FILE")
                    && child.path("result").path("sizeBytes").asLong() == Files.size(fixture)
                    && child.path("elapsedNanos").asLong() > 0
                    && parent.path("elapsedNanos").asLong() >= child.path("elapsedNanos").asLong()
                    && parent.path("effects").get(0).path("description").asText().equals("Wrote retained.txt")
                    && parent.path("logs").get(0).path("message").asText().equals("Recorded the original path"),
                    "Nested values, timing, logs or effects lost: " + written);
            require(Files.readString(retained).equals(fixture.toString()), "The Routine did not retain the actual path");

            var answer = key("interactionId", question.path("interactionId").asText()).put("answer", " 2 ");
            try (var peer = attach()) {
                var one = client.request("interaction.reply", answer);
                var two = peer.request("interaction.reply", answer);
                int acknowledged = 0;
                for (var reply : List.of(one, two)) {
                    try {
                        reply.get(TIMEOUT, SECONDS);
                        acknowledged++;
                    } catch (ExecutionException rejected) {
                        require(rejected.getCause().getMessage().contains("already answered"), "Unexpected reply rejection");
                    }
                }
                require(acknowledged == 1, "Exactly one reply must win");
            }
            var completed = finished(client, answered);
            require(completed.path("calls").get(0).path("result").path("selectedIndex").asInt(-1) == 1
                    && completed.path("calls").get(1).path("result").asText().equals(" 2 "),
                    "The selection position or actual delimited reply was lost: " + completed);

            var emptyReply = invoke(client, target("owner.ask", key("prompt", "Reply with empty text")));
            var emptyQuestion = pending(client, emptyReply);
            request(client, "interaction.reply", key("interactionId", emptyQuestion.path("interactionId").asText())
                    .put("answer", ""));
            var empty = result(finished(client, emptyReply));
            require(empty.isTextual() && empty.asText().isEmpty(),
                    "Empty owner reply changed");

            var malformedChoice = invoke(client, target("owner.choose", choose));
            var selectionQuestion = pending(client, malformedChoice);
            request(client, "interaction.reply", key("interactionId", selectionQuestion.path("interactionId").asText())
                    .put("answer", "3"));
            require(result(finished(client, malformedChoice)).path("selectedIndex").isNull(),
                    "An out-of-range answer produced a selection");
            var blankQuestion = finished(client, invoke(client, target("owner.ask", key("prompt", "   "))));
            require(blankQuestion.path("execution").path("state").asText().equals("failed"),
                    "Callable validation did not produce an observed failure");

            failed = invoke(client, target(nested, JSON.textNode(data.resolve("missing.txt").toString())));
            var failure = finished(client, failed);
            require(failure.path("execution").path("state").asText().equals("failed")
                    && failure.path("calls").get(0).path("exception").path("type").asText().equals("java.nio.file.NoSuchFileException")
                    && failure.path("calls").get(1).path("exception").path("type").asText().equals("java.nio.file.NoSuchFileException"),
                    "Thrown nested failure was replaced: " + failure);

            var raw = result(finished(client, invoke(client, target(bytes, JSON.textNode(retained.toString())))));
            require(java.util.Arrays.equals(Base64.getDecoder().decode(raw.asText()), Files.readAllBytes(retained)),
                    "Recorded bytes changed");
            verifyRaster(client, raster);
            verifyNumerical(client);
            var meanState = result(finished(client, invoke(client, target(mean, JSON.objectNode()))));
            require(meanState.path("sum").asText().equals("1234567890123456789.0012300"),
                    "Recorded decimal lost precision or scale: " + meanState);
            var observedDuration = result(finished(client, invoke(client, target(duration, JSON.objectNode()))));
            require(observedDuration.asText().equals("PT0.000000001S"), "Wrong duration: " + observedDuration);

            byte[] large = new byte[16_000_000];
            new java.util.Random(86).nextBytes(large);
            Path largeFile = data.resolve("large.bin");
            Files.write(largeFile, large);
            var observed = result(finished(client, invoke(client, target(bytes, JSON.textNode(largeFile.toString())))));
            require(java.util.Arrays.equals(large, Base64.getDecoder().decode(observed.asText())),
                    "Large recorded bytes changed");

            verifyLoggingFailure(client, nested, fixture, retained);

            require(save(client, nested, "New signature", declaration(STRING, STRING), "return input;").equals(nested),
                    "Signature edit changed Routine identity");
            interrupted = invoke(client, target("owner.ask", key("prompt", "Leave this pending")));
            pending(client, interrupted);
        }

        require(core.destroyForcibly().waitFor(TIMEOUT, SECONDS), "Could not terminate the core fixture");
        require(Files.exists(CoreEndpoint.descriptor(data)), "Force termination did not leave the stale descriptor fixture");
        Files.write(data.resolve("logs").resolve(interrupted + ".jsonl"),
                new byte[] { '{', '"', 's', '"', ':', '"', (byte) 0xf0, (byte) 0x9f },
                java.nio.file.StandardOpenOption.APPEND);
        start();
        try (var client = attach()) {
            require(request(client, "execution.list", JSON.objectNode()).path("executions").isArray(), "Torn log tail broke history");
            require(inspect(client, interrupted).path("execution").path("state").asText().equals("noRecordedEnd")
                    && request(client, "interaction.pending", JSON.objectNode()).path("interactions").isEmpty(),
                    "Interrupted work was resumed after restart");
            require(inspect(client, answered).path("execution").path("state").asText().equals("returned")
                    && inspect(client, failed).path("execution").path("state").asText().equals("failed")
                    && result(inspect(client, retainedExecution)).asText().equals(fixture.toString()),
                    "Earlier recorded outcomes were lost after restart");
            var oldCall = inspect(client, retainedExecution).path("calls").get(0);
            require(oldCall.path("inputType").asText().equals(PATH)
                    && oldCall.path("outputType").asText().equals(STRING),
                    "Earlier observation lost the original executed declaration: " + oldCall);
            var revised = finished(client, invoke(client, target(nested, JSON.textNode("new signature"))));
            require(revised.path("calls").get(0).path("inputType").asText().equals(STRING)
                    && result(revised).asText().equals("new signature"),
                    "New Routine signature not reflected in its own call: " + revised);
            require(request(client, "settings.get", key("group", "familyPreferences")).path("effective")
                    .path(CHOOSE).asText().equals(preferred), "Family preference did not survive restart");
            stop(client);
        }
    }

    private void verifyLoggingFailure(CoreClient client, String routine, Path input, Path retained) throws Exception {
        Path logs = data.resolve("logs");
        Path backup = data.resolve("preserved-logs");
        Files.move(logs, backup);
        try {
            Files.writeString(logs, "blocks the log directory");
            Files.delete(retained);
            var execution = invoke(client, target(routine, JSON.textNode(input.toString())));
            var summary = finished(client, execution).path("execution");
            require(summary.path("state").asText().equals("returned") && !summary.path("observationProblems").isEmpty()
                    && Files.readString(retained).equals(input.toString()), "Observation failure changed the work: " + summary);
        } finally {
            Files.deleteIfExists(logs);
            Files.move(backup, logs);
        }
    }

    private void verifyNumerical(CoreClient client) throws Exception {
        var sample = JSON.objectNode();
        sample.putArray("values").add("10").add("12").add("8").add("20");
        var mean = result(finished(client, invoke(client, target("estimate.mean", sample))));
        var median = result(finished(client, invoke(client, target("estimate.median", sample))));
        require(mean.path("count").asLong() == 4 && mean.path("value").asText().equals("12.5")
                && new java.math.BigDecimal(median.path("value").asText()).compareTo(java.math.BigDecimal.valueOf(11)) == 0,
                "Incorrect numerical estimates");
        var update = JSON.objectNode();
        update.putObject("previous").put("count", 3).put("sum", "30");
        update.putArray("added").add("20");
        var retained = result(finished(client, invoke(client, target("estimate.mean.update", update))));
        require(retained.path("count").asLong() == 4 && retained.path("sum").asText().equals("50"),
                "Incorrect prepared state");
        Path stateFile = data.resolve("mean-state.json");
        Files.writeString(stateFile, retained.toString());
        var loaded = new com.fasterxml.jackson.databind.ObjectMapper().readTree(Files.readString(stateFile));
        var prepared = result(finished(client, invoke(client, target("estimate.mean.prepared", loaded))));
        require(prepared.equals(mean), "Prepared estimate differs from raw computation");
        var weighted = JSON.objectNode();
        weighted.putObject("weights").put("time", -2).put("quality", 1);
        var candidates = weighted.putArray("candidates");
        candidates.addObject().put("id", "A").putObject("attributes").put("time", 8).put("quality", 3);
        candidates.addObject().put("id", "B").putObject("attributes").put("time", 10).put("quality", 6);
        var rank = result(finished(client, invoke(client, target("rank.weighted", weighted))));
        require(rank.path("items").get(0).path("id").asText().equals("A")
                && rank.path("items").get(0).path("score").path("value").asDouble() == -13,
                "Wrong weighted order");
        require(result(finished(client, invoke(client, target("choose.weighted", weighted))))
                .path("selectedId").asText().equals("A"), "Wrong weighted choice");
        weighted.putObject("weights").put("time", -3).put("quality", 2);
        require(result(finished(client, invoke(client, target("choose.weighted", weighted))))
                .path("selectedId").isNull(), "A tied maximum must remain unresolved");
        var judgment = JSON.objectNode();
        judgment.putObject("observations").put("time", 8).put("quality", 3);
        var bounds = judgment.putObject("bounds");
        bounds.putObject("time").putNull("minimum").put("maximum", 9);
        bounds.putObject("quality").put("minimum", 3).putNull("maximum");
        require(result(finished(client, invoke(client, target("judge.bounds", judgment))))
                .asText().equals("SUPPORTED"), "Inclusive numerical bounds failed");
        judgment.putObject("observations").put("time", 8);
        require(result(finished(client, invoke(client, target("judge.bounds", judgment))))
                .asText().equals("UNDETERMINED"), "Missing observation is not a violation");
        judgment.putObject("observations").put("time", 10);
        require(result(finished(client, invoke(client, target("judge.bounds", judgment))))
                .asText().equals("CONTRADICTED"), "Known violation takes precedence over missing observation");
    }

    private void verifyRaster(CoreClient client, String raster) throws Exception {
        verifyRaster(client, raster, "png", BufferedImage.TYPE_INT_ARGB, 0x7aff1188);
        verifyRaster(client, raster, "bmp", BufferedImage.TYPE_INT_RGB, 0xffff1188);
    }

    private void verifyRaster(CoreClient client, String raster, String format, int type, int pixel)
            throws Exception {
        Path png = data.resolve("source." + format);
        var image = new BufferedImage(3, 5, type);
        image.setRGB(1, 2, pixel);
        require(ImageIO.write(image, format, png.toFile()), "Cannot create " + format + " fixture");
        var input = key("imagePath", png.toString()).put("layout", "AUTO");
        input.putArray("languageTags").add("en");
        var captured = finished(client, invoke(client, target(raster, input))).path("calls").get(0);
        for (var ref : List.of(captured.path("input").path("image"), captured.path("result"))) {
            var actual = ImageIO.read(Path.of(ref.path("imagePath").asText()).toFile());
            require(ref.path("width").asInt() == 3 && ref.path("height").asInt() == 5
                    && actual.getWidth() == 3 && actual.getHeight() == 5 && actual.getRGB(1, 2) == pixel,
                    "Observed raster changed dimensions or pixel: " + ref);
        }
    }

    private void start() throws Exception {
        core = launch();
        long deadline = deadline();
        while (System.nanoTime() < deadline) {
            if (!core.isAlive()) throw new AssertionError("Core launcher failed: " + core.exitValue());
            try (var client = attach()) {
                return;
            } catch (IOException starting) {
                Thread.sleep(25);
            }
        }
        throw new AssertionError("Could not attach to newly started core");
    }

    private Process launch() throws IOException {
        var command = new ArrayList<>(launcher);
        command.addAll(List.of("--data-dir", data.toString()));
        return new ProcessBuilder(command).inheritIO().start();
    }

    private CoreClient attach() throws IOException, InterruptedException {
        return CoreClient.attach(data, ignored -> {});
    }

    private void stop(CoreClient client) throws Exception {
        request(client, "core.stop", JSON.objectNode());
        client.disconnected().toCompletableFuture().get(TIMEOUT, SECONDS);
        require(core.waitFor(TIMEOUT, SECONDS) && core.exitValue() == 0, "Deliberate stop did not end the core");
        require(!Files.exists(CoreEndpoint.descriptor(data)), "Deliberate stop left the endpoint descriptor");
    }

    private void endProcess() throws InterruptedException {
        if (core != null && core.isAlive()) core.destroyForcibly().waitFor(TIMEOUT, SECONDS);
    }

    private static JsonNode request(CoreClient client, String method, ObjectNode params) throws Exception {
        return client.request(method, params).get(TIMEOUT, SECONDS);
    }

    private static void rejects(CoreClient client, String method, ObjectNode params, String cause) throws Exception {
        try {
            throw new AssertionError("Invalid request succeeded: " + request(client, method, params));
        } catch (ExecutionException rejected) {
            require(rejected.getCause().getMessage().contains(cause), "Wrong request failure: " + rejected.getCause());
        }
    }

    private static long deadline() {
        return System.nanoTime() + SECONDS.toNanos(TIMEOUT);
    }

    private static JsonNode pending(CoreClient client, String execution) throws Exception {
        long deadline = deadline();
        while (System.nanoTime() < deadline) {
            for (var question : request(client, "interaction.pending", JSON.objectNode()).path("interactions")) {
                if (question.path("executionId").asText().equals(execution)) return question;
            }
            Thread.sleep(20);
        }
        throw new AssertionError("No pending question for " + execution);
    }

    private static JsonNode finished(CoreClient client, String execution) throws Exception {
        long deadline = deadline();
        while (System.nanoTime() < deadline) {
            var inspection = inspect(client, execution);
            String state = inspection.path("execution").path("state").asText();
            if (state.equals("returned") || state.equals("failed")) return inspection;
            Thread.sleep(20);
        }
        throw new AssertionError("Execution did not finish: " + execution);
    }

    private static JsonNode inspect(CoreClient client, String execution) throws Exception {
        return request(client, "execution.inspect", key("executionId", execution));
    }

    private static String invoke(CoreClient client, ObjectNode params) throws Exception {
        return request(client, "operation.invoke", params).path("executionId").asText();
    }

    private static JsonNode result(JsonNode finished) {
        return finished.path("calls").get(0).path("result");
    }

    private static String selected(CoreClient client, ObjectNode parameters) throws Exception {
        return result(finished(client, invoke(client, parameters))).path("selectedId").asText();
    }

    private static void choosePreference(CoreClient client, String implementation) throws Exception {
        var values = key(CHOOSE, implementation);
        var saved = request(client, "settings.save", settings(values));
        require(saved.path("saved").equals(values) && saved.path("effective").equals(values)
                && !saved.path("restartRequired").asBoolean(), "Preference did not take effect immediately: " + saved);
    }

    private static ObjectNode settings(JsonNode value) {
        return key("group", "familyPreferences").set("value", value);
    }

    private static String save(CoreClient client, String id, String label, ObjectNode declaration, String body)
            throws Exception {
        var params = key("displayName", label).put("body", body);
        params.set("declaration", declaration);
        if (id != null) params.put("routineId", id);
        return request(client, "routine.save", params).path("routineId").asText();
    }

    private static ObjectNode declaration(String input, String output) {
        return key("inputType", input).put("outputType", output);
    }

    private static ObjectNode target(String id, JsonNode input) {
        var request = key("operationId", id);
        request.putObject("arguments").set("input", input);
        return request;
    }

    private static ObjectNode family(String id, JsonNode input) {
        var request = key("family", CHOOSE);
        if (id != null) request.put("implementationId", id);
        request.putObject("arguments").set("input", input);
        return request;
    }

    private static ObjectNode key(String name, String value) {
        return JSON.objectNode().put(name, value);
    }

    private static void require(boolean passed, String message) {
        if (!passed) throw new AssertionError(message);
    }
}
