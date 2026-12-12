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
        List<String> launcher = args.length >= 2 && !"-".equals(args[1]) ? List.of(args[1])
                : List.of(java, "-cp", args[0], "escoria.core.CoreMain");
        Path root = Files.createTempDirectory("escoria-resident-check-").toAbsolutePath();
        try {
            var check = new ResidentCoreCheck(root, launcher);
            try {
                check.verify();
                if (args.length >= 4 && !"-".equals(args[2])) check.verifyRecognition(Path.of(args[2]), Path.of(args[3]));
                if (args.length == 5) check.verifyQa(Path.of(args[4]));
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
            verifyFiles(client);
            verifyComputer(client);
            verifyConventional(client);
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
            verifyRetainedClassifier(client);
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

    private void verifyComputer(CoreClient client) throws Exception {
        Path executable = Path.of(ProcessHandle.current().info().command().orElseThrow());
        Path fixture = data.resolve("computer-fixture").resolve("ComputerFixture.java");
        Files.createDirectories(fixture.getParent());
        Files.writeString(fixture, """
                import java.nio.file.*;
                import java.nio.charset.StandardCharsets;
                import java.util.Arrays;

                class ComputerFixture {
                    public static void main(String[] args) throws Exception {
                        switch (args[0]) {
                            case "streams" -> {
                                Thread stderr = Thread.ofPlatform().start(() -> System.err.print("E".repeat(262_144)));
                                byte[] argv = (Arrays.toString(Arrays.copyOfRange(args, 1, args.length)) + "\\n")
                                        .getBytes(StandardCharsets.UTF_8);
                                System.out.write(argv);
                                System.out.print("O".repeat(262_144));
                                System.out.write(System.in.readAllBytes());
                                stderr.join();
                                System.exit(7);
                            }
                            case "malformed" -> System.out.write(new byte[] {(byte) 0xf0, (byte) 0x9f});
                            case "sleep" -> Thread.sleep(8000);
                            case "write" -> Files.writeString(Path.of(args[1]), args[2]);
                        }
                    }
                }
                """);

        var program = key("executable", executable.toString()).put("stdin", "Hola més 🌍");
        program.putArray("arguments").add(fixture.toString()).add("streams").add("a b").add("").add("é中")
                .add("a\"b").add("\"quoted\"").add("a\\\"b").add("two words\\");
        var inspected = finished(client, invoke(client, target("computer.program.run", program)));
        var process = result(inspected);
        var out = process.path("stdout");
        var err = process.path("stderr");
        require(process.path("completion").asText().equals("EXITED") && process.path("exitCode").asInt() == 7
                && out.path("complete").asBoolean() && !out.path("decodingReplacement").asBoolean()
                && out.path("text").asText().equals("[a b, , é中, a\"b, \"quoted\", a\\\"b, two words\\]\n"
                        + "O".repeat(262_144) + "Hola més 🌍")
                && err.path("complete").asBoolean() && err.path("text").asText().equals("E".repeat(262_144)),
                "Program invocation changed arguments, streams, or nonzero exit");
        JsonNode call = inspected.path("calls").get(0);
        require(call.path("inputType").asText().equals("escoria.callable.computer.ProgramRequest")
                && call.path("outputType").asText().equals("escoria.callable.computer.ProgramResult")
                && call.path("input").path("charset").asText().equals("UTF-8")
                && call.path("input").path("timeoutMillis").asLong() == 60_000
                && call.path("effects").toString().contains("Started process " + process.path("pid").asLong()),
                "Program declaration, defaults, or started PID were not observed: " + call.path("effects"));

        var malformed = key("executable", executable.toString());
        malformed.putArray("arguments").add(fixture.toString()).add("malformed");
        var decoded = result(finished(client, invoke(client, target("computer.program.run", malformed)))).path("stdout");
        require(decoded.path("complete").asBoolean() && decoded.path("decodingReplacement").asBoolean()
                && decoded.path("text").asText().equals("\uFFFD"), "Malformed UTF-8 was not flagged");

        var slow = key("executable", executable.toString()).put("timeoutMillis", 100);
        slow.putArray("arguments").add(fixture.toString()).add("sleep");
        var timed = result(finished(client, invoke(client, target("computer.program.run", slow))));
        require(timed.path("completion").asText().equals("TIMED_OUT") && !timed.path("processAliveAtReturn").asBoolean(),
                "Program timeout did not end the child");

        var system = JSON.objectNode();
        system.putArray("volumes").add(data.toString()).add(data.resolve("missing-volume").toString());
        var observed = result(finished(client, invoke(client, target("computer.system.observe", system))));
        require(observed.path("volumes").get(0).path("totalBytes").asLong() > 0
                && observed.path("volumes").get(1).path("problem").isTextual()
                && observed.path("screens").isEmpty(), "Volume observation or omitted display default changed");
        var snapshot = result(finished(client, invoke(client, target("computer.processes.list", JSON.objectNode()))));
        require(java.util.stream.StreamSupport.stream(snapshot.path("processes").spliterator(), false)
                        .anyMatch(p -> p.path("pid").asLong() == core.pid()),
                "OS process snapshot omitted the resident core PID");

        Path effect = data.resolve("computer-fixture").resolve("launched.txt");
        var configured = JSON.arrayNode();
        configured.addObject().put("id", "fixture").put("name", "Wítñess").put("executable", executable.toString())
                .putArray("arguments").add(fixture.toString()).add("write").add(effect.toString()).add("actual launch");
        configured.addObject().put("id", "invalid").put("name", "Missing executable")
                .put("executable", data.resolve("missing.exe").toString());
        ObjectNode settings = key("group", "computerApplications").set("value", configured);
        var saved = request(client, "settings.save", settings);
        require(saved.path("effective").size() == 1 && saved.path("problems").size() == 1
                && !saved.path("restartRequired").asBoolean(), "Applications settings did not expose partial assessment");
        var catalog = result(finished(client, invoke(client, target("computer.apps.discover", JSON.objectNode()))));
        JsonNode reference = null;
        for (JsonNode entry : catalog.path("entries")) {
            if (entry.path("displayName").asText().equals("Wítñess")) reference = entry.path("ref");
        }
        require(reference != null && !catalog.path("incompleteSources").isEmpty(), "Live settings did not affect discovery");
        var launch = result(finished(client, invoke(client, target("computer.apps.launch", reference))));
        require(launch.path("startedPid").asLong() > 0 && launch.path("ref").equals(reference),
                "Configured launch did not return its observed PID");
        for (long end = deadline(); !Files.exists(effect) && System.nanoTime() < end;) {
            Thread.sleep(25);
        }
        require(Files.readString(effect).equals("actual launch"), "The started application did not write the fixture");

        var path = data.resolve("source.png");
        var raster = result(finished(client, invoke(client, target("computer.image.read", JSON.textNode(path.toString())))));
        var image = ImageIO.read(Path.of(raster.path("imagePath").asText()).toFile());
        require(image.getWidth() == 3 && image.getHeight() == 5 && image.getRGB(1, 2) == 0x7aff1188,
                "Direct image Operation failed to preserve the raster");
        System.out.println("Verified actual process streams and effects, live application settings and launch, and image acquisition.");
    }



    private JsonNode call(CoreClient client, String id, JsonNode input) throws Exception {
        return result(finished(client, invoke(client, target(id, input))));
    }

    private void verifyFiles(CoreClient client) throws Exception {
        Path directory = Files.createDirectory(data.resolve("files"));
        Path first = directory.resolve("café-測試.txt");
        Path copied = directory.resolve("copied.txt");
        Path moved = directory.resolve("moved.txt");
        String text = "Café 🚀\r\n";
        var write = key("path", first.toString()).put("charset", "UTF-8").put("text", text)
                .put("collision", "FAIL_IF_EXISTS");
        var written = finished(client, invoke(client, target("files.write-text", write)));
        require(result(written).asText().equals(first.toString()) && Files.readString(first).equals(text)
                && !written.path("calls").get(0).path("effects").isEmpty(), "Write did not record its actual effect");
        var retry = finished(client, invoke(client, target("files.write-text", write)));
        require(retry.path("execution").path("state").asText().equals("failed") && Files.readString(first).equals(text),
                "Collision overwrote an existing file");

        var reading = key("path", first.toString()).put("charset", "UTF-8");
        require(call(client, "files.read-text", reading).asText().equals(text), "File text changed during decoding");
        var raw = call(client, "files.read-bytes", JSON.textNode(first.toString()));
        require(java.util.Arrays.equals(Base64.getDecoder().decode(raw.asText()), Files.readAllBytes(first)),
                "Read bytes did not match the retained file");
        require(call(client, "documents.text", reading.deepCopy().put("format", "PLAIN_TEXT"))
                .path("parts").get(0).path("text").asText().equals(text), "Plain text acquisition changed source text");

        var transfer = key("source", first.toString()).put("destination", copied.toString()).put("collision", "FAIL_IF_EXISTS");
        call(client, "files.copy", transfer);
        require(Files.mismatch(first, copied) == -1, "Copy changed the bytes");
        call(client, "files.move", transfer.put("source", copied.toString()).put("destination", moved.toString()));
        require(Files.notExists(copied) && Files.mismatch(first, moved) == -1, "Move did not relocate the file");
        var found = call(client, "files.discover", key("root", directory.toString()).put("maxDepth", 1).put("maxEntries", 2));
        require(found.path("limitReached").asBoolean() && found.path("entries").size() == 2, "Discovery did not honor its cap");

        call(client, "files.write-bytes", key("path", moved.toString()).put("bytes", "/w==").put("collision", "REPLACE"));
        var invalid = finished(client, invoke(client, target("files.read-text", reading.put("path", moved.toString()))));
        require(invalid.path("execution").path("state").asText().equals("failed") && Files.size(moved) == 1
                && Files.readAllBytes(moved)[0] == (byte) 255, "Malformed UTF-8 was accepted or replacement bytes changed");

        var diff = JSON.objectNode();
        diff.putArray("before").add("A").add("B").add("C").add("D");
        diff.putArray("after").add("A").add("X").add("C").add("D").add("E");
        var edits = call(client, "text.line-edits.myers", diff).path("edits");
        require(edits.size() == 2 && edits.get(0).path("before").path("startInclusive").asInt() == 1
                && edits.get(1).path("before").path("startInclusive").asInt() == 4
                && edits.get(1).path("after").path("endExclusive").asInt() == 5, "Line edits lost original ranges");
    }

    private void verifyConventional(CoreClient client) throws Exception {
        var request = new com.fasterxml.jackson.databind.ObjectMapper();
        var supported = request.readTree("""
                {"text":"invoice","examples":[{"label":"invoice","text":"invoice amount due"},
                {"label":"meeting","text":"meeting time"}]}
                """);
        for (String id : List.of("classify.examples.nearest", "classify.examples.nb")) {
            require(call(client, id, supported).path("label").asText().equals("invoice"), "Wrong label from " + id);
        }
        var fitting = JSON.objectNode().set("examples", supported.path("examples"));
        var model = call(client, "classify.nb.fit", fitting);
        var codec = new com.fasterxml.jackson.databind.ObjectMapper();
        Path retained = data.resolve("fitted-counts.json");
        call(client, "files.write-text", key("path", retained.toString()).put("charset", "UTF-8")
                .put("collision", "FAIL_IF_EXISTS").put("text", codec.writeValueAsString(model)));

        var match = request.readTree("""
                {"leftIds":["A","B"],"rightIds":["X","Y"],"evidence":[{"leftId":"A","rightId":"X","weight":9},
                {"leftId":"A","rightId":"Y","weight":8},{"leftId":"B","rightId":"X","weight":8}]}
                """);
        var weighted = call(client, "match.weighted", match);
        require(weighted.path("totalWeight").asLong() == 16 && weighted.path("matches").path("pairs").size() == 2,
                "Weighted match picked the greedy optimum");

        var allocation = (ObjectNode) request.readTree("""
                {"items":[{"id":"a","demand":4,"eligibleDestinations":["X","Y"]},
                {"id":"b","demand":3,"eligibleDestinations":["X","Y"]},
                {"id":"c","demand":2,"eligibleDestinations":["X","Y"]}],
                "destinations":[{"id":"X","capacity":5},{"id":"Y","capacity":4}],"maxNodes":100,"maxMillis":1000}
                """);
        var feasible = call(client, "allocate.feasible.search", allocation);
        require(feasible.path("status").asText().equals("FEASIBLE")
                && feasible.path("placements").get(0).path("destinationId").asText().equals("Y"), "Backtracking lost feasible arrangement");
        require(call(client, "allocate.feasible.search", allocation.put("maxNodes", 1))
                .path("status").asText().equals("NODE_LIMIT"), "Node limit was treated as proof");

        var extraction = (ObjectNode) request.readTree("""
                {"sources":[{"sourceId":"note","text":"📄 Due: Tuesday. Cost: EUR 50."}],
                "regex":"Due: ([A-Za-z]+)","captureGroup":1,"maxMatches":4}
                """);
        var evidence = call(client, "text.extract.regex", extraction).path("spans").get(0);
        require(evidence.path("sourceId").asText().equals("note") && evidence.path("start").asInt() == 8
                && evidence.path("text").asText().equals("Tuesday"), "Extraction lost original UTF-16 offsets");
        extraction.remove(List.of("regex", "captureGroup", "maxMatches"));
        extraction.put("focus", "cost").put("languageTag", "en").put("maxChars", 80);
        require(call(client, "text.summarize.extractive", extraction).path("text").asText().equals("Cost: EUR 50."),
                "Focused summary selected the wrong sentence");
        Path wording = data.resolve("wording-rules.json");
        var rules = JSON.objectNode();
        rules.putArray("compress retained currency wording").addObject()
                .put("pattern", "Cost: EUR ([0-9]+)\\.").put("replacement", "Cost: €$1.");
        Files.writeString(wording, rules.toString());
        request(client, "settings.save", key("group", "text.reformulate.rules")
                .set("value", key("path", wording.toString())));
        request(client, "settings.save", key("group", "text.summarize.abstractive")
                .set("value", key("purpose", "compress retained currency wording").put("materialChars", 80)));
        var composed = finished(client, invoke(client, target("text.summarize.abstractive",
                extraction.deepCopy().put("maxChars", 10))));
        require(result(composed).path("text").asText().equals("Cost: €50.")
                && result(composed).path("excerpts").isEmpty(), "Composed summary changed facts or exceeded its bound");
        var nested = composed.path("calls");
        require(nested.size() == 4 && nested.get(1).path("result").path("excerpts").get(0)
                .path("text").asText().equals("Cost: EUR 50.")
                && nested.get(3).path("inputType").asText().equals("escoria.callable.text.WordingEditsRequest"),
                "Composed summary lost original selection or actual edits");
        var substitutions = key("text", "dept. and acct.").set("replacements",
                key("dept.", "department").put("acct.", "account"));
        require(call(client, "text.reformulate.dictionary", substitutions).path("text").asText().equals("department and account"),
                "Literal dictionary rewrite changed text unexpectedly");
    }

    private void verifyRetainedClassifier(CoreClient client) throws Exception {
        var fitted = call(client, "files.read-text",
                key("path", data.resolve("fitted-counts.json").toString()).put("charset", "UTF-8"));
        var model = new com.fasterxml.jackson.databind.ObjectMapper().readTree(fitted.asText());
        var classify = key("text", "invoice").set("model", model);
        require(call(client, "classify.nb.fitted", classify).path("label").asText().equals("invoice"),
                "Fitted counts did not survive an independent execution and restart");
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

    /** Optional native check using the reference OCR and recorded-speech fixtures. */
    private void verifyRecognition(Path assets, Path library) throws Exception {
        String ocr = "recognition.ocr.tesseract";
        String vosk = "recognition.speech.vosk";
        String speechType = "escoria.callable.recognition.TranscribeInput";
        String nested;
        String readRetained;
        String retainedExecution;
        String retainedText;
        Path retained = data.resolve("transcript.txt");

        start();
        try (var client = attach()) {
            require(!recognitionAvailable(client, ocr) && !recognitionAvailable(client, vosk),
                    "Recognition requires configured artifacts");
            var ocrSettings = key("dataDirectory", assets.resolve("tessdata").toString()).put("engineMode", 1);
            var speechSettings = key("nativeLibrary", library.toString());
            var languages = speechSettings.putObject("languages");
            languages.putObject("en").put("modelDirectory", assets.resolve("vosk-model-small-en-us-0.15").toString());
            languages.putObject("es").put("modelDirectory", assets.resolve("vosk-model-small-es-0.42").toString());
            languages.putObject("ca").put("modelDirectory", assets.resolve("vosk-model-small-ca-0.4").toString());
            require(request(client, "settings.save", key("group", "tesseract").set("value", ocrSettings))
                    .path("problems").isEmpty(), "Unexpected Tesseract settings issues");
            require(request(client, "settings.save", key("group", "vosk").set("value", speechSettings))
                    .path("problems").isEmpty(), "Unexpected Vosk settings issues");
            require(recognitionAvailable(client, ocr) && recognitionAvailable(client, vosk),
                    "Recognition settings did not take effect immediately");

            var expected = java.util.Map.of("en", "Invoice total: 123 euros.",
                    "es", "Mañana habrá café en la estación.", "ca", "Demà hi haurà cafè a l'estació.");
            for (String tag : List.of("en", "es", "ca")) {
                Path image = assets.resolve(tag + ".png");
                if (tag.equals("ca")) {
                    Path bmp = data.resolve("catalan.bmp");
                    var original = ImageIO.read(image.toFile());
                    var opaque = new BufferedImage(original.getWidth(), original.getHeight(), BufferedImage.TYPE_INT_RGB);
                    var drawing = opaque.createGraphics();
                    try {
                        drawing.drawImage(original, 0, 0, java.awt.Color.WHITE, null);
                    } finally {
                        drawing.dispose();
                    }
                    require(ImageIO.write(opaque, "bmp", bmp.toFile()),
                            "Cannot create BMP acquisition fixture");
                    image = bmp;
                }
                var input = key("imagePath", image.toString()).put("layout", "SINGLE_BLOCK");
                input.putArray("languageTags").add(tag);
                var observation = finished(client, invoke(client, target(ocr, input)));
                var call = observation.path("calls").get(0);
                var result = result(observation);
                require("escoria.callable.recognition.OcrInput".equals(call.path("inputType").asText())
                        && call.path("input").path("image").path("width").asInt() == 1200
                        && result.path("text").asText().stripTrailing().equals(expected.get(tag))
                        && !result.path("words").isEmpty(), "Wrong OCR text, boxes or observed raster for " + tag);
                for (var word : result.path("words")) {
                    require(word.path("left").asInt(-1) >= 0 && word.path("top").asInt(-1) >= 0
                            && word.path("width").asInt() > 0 && word.path("height").asInt() > 0
                            && word.path("left").asLong() + word.path("width").asLong() <= result.path("imageWidth").asLong()
                            && word.path("top").asLong() + word.path("height").asLong() <= result.path("imageHeight").asLong(),
                            "OCR word box outside the original raster");
                }
            }

            var badRecording = key("recording", assets.resolve("truncated.wav").toString()).put("languageTag", "en");
            var failure = finished(client, invoke(client, target(vosk, badRecording)));
            require("failed".equals(failure.path("execution").path("state").asText())
                    && failure.path("calls").get(0).path("exception").path("message").asText().contains("source frames"),
                    "Truncated speech did not produce the actual failure");

            nested = save(client, null, "Recognize and retain speech", declaration(speechType, STRING), """
                    var speech = operations().require("recognition.speech.vosk", TranscribeSpeech.class).call(input);
                    Files.writeString(input.recording().resolveSibling("transcript.txt"),
                        speech.text());
                    reportEffect("Saved transcript.txt");
                    return speech.text();
                    """);
            readRetained = save(client, null, "Read retained transcript", declaration(PATH, STRING),
                    "return Files.readString(input);");
            stop(client);
        }

        start();
        try (var client = attach()) {
            var recording = data.resolve("ca.wav");
            Files.copy(assets.resolve("ca.wav"), recording);
            var input = key("recording", recording.toString()).put("languageTag", "ca");
            retainedExecution = invoke(client, target(nested, input));
            require(inspect(client, retainedExecution).path("execution").path("state").asText().equals("running"),
                    "Speech fixture finished before checking overlap");
            var independent = finished(client, invoke(client, target("files.properties", JSON.textNode(recording.toString()))));
            require(Files.size(recording) == result(independent).path("sizeBytes").asLong()
                    && inspect(client, retainedExecution).path("execution").path("state").asText().equals("running"),
                    "Independent file properties did not finish during speech recognition");
            var observation = finished(client, retainedExecution);
            var call = observation.path("calls").get(1);
            retainedText = result(observation).asText();
            require(retainedText.contains("els esports més coneguts")
                    && retainedText.equals(Files.readString(retained))
                    && retainedText.equals(call.path("result").path("text").asText())
                    && vosk.equals(call.path("operationId").asText())
                    && recording.toString().equals(call.path("input").path("recording").asText())
                    && call.path("elapsedNanos").asLong() > 0
                    && "Saved transcript.txt".equals(observation.path("calls").get(0)
                    .path("effects").path(0).path("description").asText())
                    && speechType.equals(call.path("inputType").asText())
                    && "escoria.callable.recognition.Transcript".equals(call.path("outputType").asText()),
                    "Nested call, observed transcription or retained file did not match");
            double previous = 0;
            for (var word : call.path("result").path("words")) {
                double start = word.path("startSeconds").asDouble(-1);
                double end = word.path("endSeconds").asDouble(-1);
                require(start >= previous && end >= start && end <= 17.18, "Invalid absolute word times");
                previous = start;
            }
            require(previous > 14, "The late words from the supplied recording are missing");
            var spanish = key("recording", assets.resolve("es-pcm16.wav").toString()).put("languageTag", "es");
            require(result(finished(client, invoke(client, target(vosk, spanish)))).path("text").asText()
                    .startsWith("se recomienda enfáticamente"), "Unexpected Spanish speech content");
            for (String fixture : List.of("silence-44100.wav", "silence-48000.wav")) {
                var silence = key("recording", assets.resolve(fixture).toString()).put("languageTag", "en");
                var transcript = result(finished(client, invoke(client, target(vosk, silence))));
                require(transcript.path("text").isTextual() && transcript.path("text").asText().isEmpty()
                        && transcript.path("words").isEmpty(), "Converted silence did not yield an empty transcript");
            }
            stop(client);
        }

        start();
        try (var client = attach()) {
            require(retainedText.equals(result(inspect(client, retainedExecution)).asText())
                    && retainedText.equals(result(finished(client, invoke(client,
                    target(readRetained, JSON.textNode(retained.toString()))))).asText()),
                    "Saved speech or independently retained transcript was lost on restart");
            stop(client);
        }
        System.out.println("Verified configured OCR, recorded speech, nested call and retention across restart.");
    }

    private static boolean recognitionAvailable(CoreClient client, String id) throws Exception {
        for (var entry : request(client, "operation.list", JSON.objectNode()).path("operations")) {
            if (id.equals(entry.path("operationId").asText())) return entry.path("available").asBoolean();
        }
        throw new AssertionError("Missing recognition registration: " + id);
    }


    private void verifyQa(Path selectedSettings) throws Exception {
        String qa = "text.extract.qa";
        String requestType = "escoria.callable.text.EvidenceRequest";
        String resultType = "escoria.callable.text.EvidenceResult";
        String typed;
        var configured = new com.fasterxml.jackson.databind.ObjectMapper().readTree(selectedSettings.toFile());
        if (!(configured instanceof ObjectNode config)) {
            throw new IllegalArgumentException("Expected a text.extract.qa settings object: " + selectedSettings);
        }

        start();
        try (var client = attach()) {
            var saved = request(client, "settings.save", key("group", qa).set("value", config));
            require(saved.path("problems").isEmpty() && saved.path("restartRequired").asBoolean(),
                    "QA startup setting did not save as a pending restart");
            rejects(client, "operation.invoke", target(qa, qaInput("before", "Evidence", "What evidence?")), "Unavailable");
            stop(client);
        }
        start();
        String text = "🚀 café. The annual conference will take place in Québec.";
        String question = "Where will the annual conference take place?";
        try (var client = attach()) {
            var direct = finished(client, invoke(client, target(qa, qaInput("original", text, question))));
            checkQa(direct.path("calls").get(0), "original", text, 50, 56);
            String quotation = "text.extract.quote";
            var quoted = finished(client, invoke(client, target(quotation, qaInput("original", text, question))));
            var quoteCalls = quoted.path("calls");
            require(quoteCalls.size() == 2 && quoteCalls.get(1).path("operationId").asText().equals(qa),
                    "Quotation did not compose the registered QA Operation");
            checkQa(quoteCalls.get(1), "original", text, 50, 56);
            checkQa(quoteCalls.get(0), "original", text, text.indexOf("The annual"), text.length());
            var noQuote = finished(client, invoke(client, target(quotation, qaInput("original", text,
                    "How many elephants live in the Amazon rainforest?"))));
            require(result(noQuote).path("spans").isEmpty(), "Quotation selected a passage without an answer");
            System.out.println("Verified exact contextual quotation from configured QA through the production protocol.");
            System.out.printf("QA direct reference compiled graph %.3fs%n",
                    direct.path("calls").get(0).path("elapsedNanos").asLong() / 1e9);
            for (var pair : List.of(
                    List.of("es", "🚀 café. La reunión anual se celebrará en Córdoba.",
                            "¿En qué ciudad se celebrará la reunión anual?"),
                    List.of("ca", "🚀 cafè. La reunió anual tindrà lloc a Girona.",
                            "En quina ciutat tindrà lloc la reunió anual?"))) {
                var computed = finished(client, invoke(client, target(qa, qaInput(pair.get(0), pair.get(1), pair.get(2)))));
                System.out.printf("QA %s %s%n", pair.get(0), result(computed));
            }
            var empty = finished(client, invoke(client, target(qa, qaInput("original", text,
                    "How many elephants live in the Amazon rainforest?"))));
            require(result(empty).path("spans").isArray() && result(empty).path("spans").isEmpty(), "Unanswerable QA");
            String filename = data.resolve("qa-retained.txt").toString().replace("\\", "\\\\");
            typed = save(client, null, "Find and retain evidence", declaration(requestType, resultType), """
                    var answer = operations().require("text.extract.qa", ExtractEvidence.class).call(input);
                    Files.writeString(Path.of("%s"), answer.spans().getFirst().text());
                    reportEffect("Retained QA evidence");
                    return answer;
                    """.formatted(filename));
            stop(client);
        }
        start();
        try (var restarted = attach()) {
            String longSource = "A work crew maintains the equipment throughout the year. ".repeat(13)
                    + text + " Teams are told to review the agenda. ".repeat(4);
            String work = invoke(restarted, target(typed, qaInput("late", longSource, question)));
            String owner = invoke(restarted, target("owner.ask", key("prompt", "Respond during QA")));
            var pending = pending(restarted, owner);
            request(restarted, "interaction.reply", key("interactionId", pending.path("interactionId").asText())
                    .put("answer", "done"));
            require("done".equals(result(finished(restarted, owner)).asText())
                    && "running".equals(inspect(restarted, work).path("execution").path("state").asText()),
                    "Independent owner interaction did not return during QA");
            var execution = finished(restarted, work);
            require("Retained QA evidence".equals(execution.path("calls").get(0)
                    .path("effects").path(0).path("description").asText())
                    && Files.readString(data.resolve("qa-retained.txt")).equals("Québec"),
                    "QA Routine did not retain the actual evidence");
            checkQa(execution.path("calls").get(1), "late", longSource, 791, 797);
            System.out.printf("QA nested with overflowing windows %.3fs%n",
                    execution.path("calls").get(1).path("elapsedNanos").asLong() / 1e9);
            config.put("nullTokenId", 0).put("nullAnswerMargin", 1_000);
            var pendingSettings = request(restarted, "settings.save", key("group", qa).set("value", config));
            require(pendingSettings.path("restartRequired").asBoolean()
                    && pendingSettings.path("effective").path("nullAnswerMargin").asDouble() < 1_000,
                    "QA effective configuration changed before restart");
            stop(restarted);
        }
        start();
        try (var client = attach()) {
            var ignored = finished(client, invoke(client, target(qa, qaInput("original",
                    "The annual conference will take place in Québec.", "Where will the annual conference take place?"))));
            require(result(ignored).path("spans").isArray() && result(ignored).path("spans").isEmpty(),
                    "The saved null-answer margin did not take effect after restart");
            stop(client);
        }
        System.out.println("Verified actual QA through core protocol and typed Routine, exact source spans, owner overlap and retention.");
    }

    private static ObjectNode qaInput(String sourceId, String text, String criterion) {
        var input = key("criterion", criterion).put("maxMatches", 1);
        input.putArray("sources").add(key("sourceId", sourceId).put("text", text));
        return input;
    }

    private static void checkQa(JsonNode call, String sourceId, String text, int start, int end) {
        var spans = call.path("result").path("spans");
        var selected = spans.path(0);
        require(call.path("inputType").asText().equals("escoria.callable.text.EvidenceRequest")
                && call.path("outputType").asText().equals("escoria.callable.text.EvidenceResult")
                && call.path("input").path("sources").path(0).path("text").asText().equals(text)
                && call.path("elapsedNanos").asLong() > 0
                && spans.size() == 1 && selected.path("sourceId").asText().equals(sourceId)
                && selected.path("start").asInt() == start && selected.path("end").asInt() == end
                && selected.path("text").asText().equals(text.substring(start, end)),
                "Wrong executed declarations, inspected original text or exact evidence span: " + call);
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
