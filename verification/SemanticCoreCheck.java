import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import escoria.dashboard.CoreClient;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import static java.util.concurrent.TimeUnit.SECONDS;

/** Runs conventional and configured semantic methods across the production core protocol. */
class SemanticCoreCheck {
    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;
    private static final String SEMANTIC = "escoria.callable.semantic.";
    private static final long TIMEOUT = 40;

    private final String coreClasspath;
    private final Path data;
    private Process core;

    SemanticCoreCheck(String coreClasspath, Path data) {
        this.coreClasspath = coreClasspath;
        this.data = data;
    }

    public static void main(String[] args) throws Exception {
        if (args.length < 1 || args.length > 3) {
            throw new IllegalArgumentException("Expected core classpath, optional settings directory, optional alternate encoder JSON");
        }
        Path data = Files.createTempDirectory("escoria-semantic-core-");
        var check = new SemanticCoreCheck(args[0], data);
        try {
            if (args.length >= 2) {
                for (String group : List.of("encoder.e5", "judge.evidence.nli")) {
                    Path config = Path.of(args[1]).resolve(group + ".json");
                    if (Files.isRegularFile(config)) Files.copy(config, data.resolve(config.getFileName()));
                }
            }
            check.verify(args.length == 3 ? Path.of(args[2]) : null);
        } finally {
            if (check.core != null && check.core.isAlive()) check.core.destroyForcibly().waitFor(TIMEOUT, SECONDS);
            try (var paths = Files.walk(data)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
            }
        }
    }

    void verify(Path alternate) throws Exception {
        Files.writeString(data.resolve("choose.ranked.lexical.json"), "{\"minimum\":0.5,\"margin\":0.2}");
        Path rules = data.resolve("choice-rules.json");
        var lookup = key("query", "firefox browser");
        candidate(lookup.putArray("candidates").addObject(), "found", "Firefox web browser");
        candidate(lookup.withArray("candidates").addObject(), "notes", "Notes");
        String routine;
        String oldRepresentation = null;
        int dimension = 0;
        Path retained = data.resolve("retained-dense.json");
        JsonNode earlierHits = null;
        try (var client = start()) {
            var args = JSON.objectNode().put("displayName", "Choose by observed lexical rank");
            args.putObject("declaration").put("inputType", SEMANTIC + "SelectionRequest")
                    .put("outputType", SEMANTIC + "ChoiceResult");
            args.put("body", "return operations().require(\"choose.ranked.lexical\", ChooseText.class).call(input);");
            routine = request(client, "routine.save", args).path("routineId").asText();

            var inspected = finished(client, invoke(client, "choose.ranked.lexical", lookup));
            var calls = inspected.path("calls");
            require(calls.size() == 2 && result(inspected).path("selectedId").asText().equals("found")
                    && calls.get(1).path("operationId").asText().equals("rank.lexical")
                    && calls.get(1).path("input").equals(lookup)
                    && calls.get(1).path("inputType").asText().equals(SEMANTIC + "SelectionRequest")
                    && calls.get(1).path("elapsedNanos").asLong() > 0, "observed nested rank " + inspected);

            require(!available(client, "choose.criterion.rules"), "rule-built choice present before path");
            Files.writeString(rules, """
                    {"quiet":{"required":["ready"],"excluded":[],"preferences":[{"pattern":"quiet","weight":2}]}}
                    """);
            request(client, "settings.save", key("group", "choose.criterion.rules")
                    .set("value", key("path", rules.toString())));
            require(available(client, "choose.criterion.rules"), "rule settings did not enable choice");
            var judgment = key("criterion", "quiet");
            candidate(judgment.putArray("candidates").addObject(), "loud", "ready, loud");
            candidate(judgment.withArray("candidates").addObject(), "quiet", "ready, quiet");
            require(result(call(client, "choose.criterion.rules", judgment)).path("selectedId").asText().equals("quiet"),
                    "positive rule choice");
            Files.writeString(rules, """
                    {"quiet":{"required":["ready"],"excluded":[],"preferences":[{"pattern":"quiet","weight":-2}]}}
                    """);
            require(result(call(client, "choose.criterion.rules", judgment)).path("selectedId").asText().equals("loud"),
                    "negative edited rule choice");

            if (available(client, "represent.e5")) {
                var query = encoding("termini de lliurament", "QUERY");
                oldRepresentation = invoke(client, "represent.e5", query);
                awaitCall(client, oldRepresentation);
                var independent = call(client, "compare.exact", key("left", "a").put("right", "a"));
                require(result(independent).path("value").asDouble() == 1, "concurrent conventional call");
                JsonNode modelCall = finished(client, oldRepresentation);
                require(ended(independent).isAfter(started(modelCall)) && ended(independent).isBefore(ended(modelCall)),
                        "Conventional call did not complete during the model call");
                JsonNode vector = result(modelCall);
                dimension = vector.path("values").size();
                require(dimension > 0, "E5 vector empty");
                double squaredNorm = 0;
                for (JsonNode value : vector.path("values")) squaredNorm += value.asDouble() * value.asDouble();
                require(Math.abs(Math.sqrt(squaredNorm) - 1) <= 1e-4, "E5 vector not normalized");

                var relevance = key("query", query.path("text").asText());
                candidate(relevance.putArray("candidates").addObject(), "relevant", "fecha límite de entrega");
                candidate(relevance.withArray("candidates").addObject(), "browser", "configuración del navegador");
                candidate(relevance.withArray("candidates").addObject(), "warranty", "termini de garantia");
                ObjectNode prepared = JSON.objectNode().set("query", vector);
                prepared.put("limit", 3);
                var rows = prepared.putArray("collection");
                for (JsonNode item : relevance.path("candidates")) {
                    var passage = result(call(client, "represent.e5", encoding(item.path("text").asText(), "PASSAGE")));
                    rows.addObject().put("id", item.path("id").asText()).set("representation", passage);
                }
                var e5Rank = result(call(client, "rank.e5", relevance)).path("items");
                var hits = result(call(client, "retrieve.prepared.e5", prepared)).path("hits");
                require(e5Rank.equals(hits), "prepared E5 result differs from raw");
                Files.writeString(retained, prepared.toPrettyString());
                earlierHits = hits;
                System.out.printf("E5 dimension %d; relevance %s; lexical %s%n", dimension, e5Rank,
                        result(call(client, "rank.lexical", relevance)).path("items"));
                var overflow = call(client, "represent.e5", encoding("deadline ".repeat(1200), "QUERY"));
                require(overflow.path("execution").path("state").asText().equals("failed")
                        && overflow.path("calls").get(0).path("exception").path("message").asText().contains("Token count"),
                        "overlong input was not observed as a resource-limit failure " + overflow);
            }

            if (available(client, "choose.criterion.nli")) {
                var claim = "The application is compatible with Linux.";
                var contrary = "The application is not compatible with Linux.";
                var unknown = "The application was released last year.";
                var unary = key("criterion", claim);
                var options = unary.putArray("candidates");
                candidate(options.addObject(), "NONE", claim);
                candidate(options.addObject(), "other", contrary);
                var chosen = call(client, "choose.criterion.nli", unary);
                require(result(chosen).path("selectedId").asText().equals("NONE"), "original candidate ID");
                require(chosen.path("calls").size() == 3, "independent observed judgments");
                require(chosen.path("calls").get(1).path("input").equals(key("evidence", claim).put("claim", claim)),
                        "original description preserved");
                require(chosen.path("calls").get(2).path("input").equals(key("evidence", contrary).put("claim", claim)),
                        "other original description preserved");
                options.removeAll();
                candidate(options.addObject(), "unknown", unknown);
                candidate(options.addObject(), "NONE", claim);
                var unresolved = call(client, "choose.criterion.nli", unary);
                require(result(unresolved).path("selectedId").isNull(), "neutral competitor");
                var competing = key("evidence", claim + " " + contrary).put("claim", claim);
                var judged = call(client, "judge.evidence.sentences", competing);
                require(result(judged).asText().equals("UNDETERMINED"), "preserve opposing evidence");
                require(judged.path("calls").size() == 3
                        && judged.path("calls").get(1).path("result").asText().equals("SUPPORTED")
                        && judged.path("calls").get(2).path("result").asText().equals("CONTRADICTED"),
                        "actual child verdicts for two actual sentences");
                System.out.println("Native criterion choice and sentence evidence composition passed in production.");
            }
            var contradiction = key("evidence", "L'oficina tanca diumenge.").put("claim", "L'oficina obre diumenge.");
            observed(client, "judge.evidence.nli", contradiction, "CONTRADICTED");
            observed(client, "judge.evidence.nli", key("evidence", "The machine costs 920 euros.")
                    .put("claim", "The machine is cheaper than 800 euros."), "CONTRADICTED");
            stop(client);
        }
        if (alternate != null) {
            Files.copy(alternate, data.resolve("encoder.e5.json"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
        try (var client = start()) {
            var nested = call(client, routine, lookup);
            require(result(nested).path("selectedId").asText().equals("found")
                    && nested.path("calls").size() == 3, "typed installed Routine did not compose the observed calls");
            if (oldRepresentation != null) {
                var historical = result(request(client, "execution.inspect", key("executionId", oldRepresentation)));
                require(historical.path("values").size() == dimension, "previous vector lost on restart");
                var replay = new com.fasterxml.jackson.databind.ObjectMapper().readTree(Files.readString(retained));
                require(result(call(client, "retrieve.prepared.e5", replay)).path("hits").equals(earlierHits),
                        "Retained representations differed after a core restart");
                if (alternate != null) {
                    var substituted = result(call(client, "represent.e5", encoding("termini de lliurament", "QUERY")));
                    int alternateDimension = substituted.path("values").size();
                    require(alternateDimension > 0, "configured alternate encoder did not produce a vector");
                    System.out.printf("Same Operation after encoder substitution returned dimension %d (formerly %d).%n",
                            alternateDimension, dimension);
                }
            }
            stop(client);
        }
        System.out.println("Semantic production protocol check passed.");
    }

    private static void observed(CoreClient client, String id, ObjectNode input, String expected) throws Exception {
        if (!available(client, id)) {
            System.out.printf("%s skipped (no available resource configured)%n", id);
            return;
        }
        var inspection = call(client, id, input);
        var call = inspection.path("calls").get(0);
        require(inspection.path("execution").path("state").asText().equals("returned")
                && call.path("elapsedNanos").asLong() > 0, "computation failure " + inspection);
        System.out.printf("%s, expected %s, actual %s, %.1f ms%n", id, expected,
                result(inspection), call.path("elapsedNanos").asLong() / 1e6);
    }

    private static boolean available(CoreClient client, String id) throws Exception {
        for (var entry : request(client, "operation.list", JSON.objectNode()).path("operations")) {
            if (entry.path("operationId").asText().equals(id)) return entry.path("available").asBoolean();
        }
        throw new AssertionError("Missing Operation " + id);
    }

    private CoreClient start() throws Exception {
        String java = ProcessHandle.current().info().command().orElseThrow();
        core = new ProcessBuilder(java, "--enable-native-access=ALL-UNNAMED", "-cp", coreClasspath,
                "escoria.core.CoreMain", "--data-dir", data.toString()).inheritIO().start();
        long limit = deadline();
        while (core.isAlive() && System.nanoTime() < limit) {
            try {
                return CoreClient.attach(data, ignored -> {});
            } catch (IOException starting) {
                Thread.sleep(25);
            }
        }
        throw new AssertionError("Could not attach to production CoreMain");
    }

    private void stop(CoreClient client) throws Exception {
        request(client, "core.stop", JSON.objectNode());
        require(core.waitFor(TIMEOUT, SECONDS) && core.exitValue() == 0, "Core failed to stop");
    }

    private static ObjectNode encoding(String text, String role) {
        return key("text", text).put("role", role);
    }

    private static void candidate(ObjectNode candidate, String id, String text) {
        candidate.put("id", id).put("text", text).putArray("aliases");
    }

    private static String invoke(CoreClient client, String id, JsonNode input) throws Exception {
        var params = key("operationId", id);
        params.putObject("arguments").set("input", input);
        return request(client, "operation.invoke", params).path("executionId").asText();
    }

    private static JsonNode call(CoreClient client, String id, JsonNode input) throws Exception {
        return finished(client, invoke(client, id, input));
    }

    private static JsonNode finished(CoreClient client, String execution) throws Exception {
        long limit = deadline();
        while (System.nanoTime() < limit) {
            var inspection = request(client, "execution.inspect", key("executionId", execution));
            String state = inspection.path("execution").path("state").asText();
            if (state.equals("returned") || state.equals("failed")) return inspection;
            Thread.sleep(30);
        }
        throw new AssertionError("Unfinished execution " + execution);
    }

    private static void awaitCall(CoreClient client, String execution) throws Exception {
        long limit = deadline();
        while (System.nanoTime() < limit) {
            var inspection = request(client, "execution.inspect", key("executionId", execution));
            if (inspection.path("calls").size() > 0) return;
            Thread.sleep(15);
        }
        throw new AssertionError("Execution did not enter its call " + execution);
    }

    private static Instant started(JsonNode inspection) {
        return Instant.parse(inspection.path("calls").get(0).path("startedAt").asText());
    }

    private static Instant ended(JsonNode inspection) {
        return Instant.parse(inspection.path("calls").get(0).path("endedAt").asText());
    }

    private static long deadline() {
        return System.nanoTime() + SECONDS.toNanos(TIMEOUT);
    }

    private static JsonNode request(CoreClient client, String method, ObjectNode params) throws Exception {
        return client.request(method, params).get(TIMEOUT, SECONDS);
    }

    private static JsonNode result(JsonNode inspection) {
        require(inspection.path("execution").path("state").asText().equals("returned"), "Failed execution " + inspection);
        return inspection.path("calls").get(0).path("result");
    }

    private static ObjectNode key(String name, String value) {
        return JSON.objectNode().put(name, value);
    }

    private static void require(boolean passed, String message) {
        if (!passed) throw new AssertionError(message);
    }
}
