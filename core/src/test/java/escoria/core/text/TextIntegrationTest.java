package escoria.core.text;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import escoria.callable.text.EvidenceResult;
import escoria.callable.text.ExtractEvidence;
import escoria.callable.text.ReformulateText;
import escoria.callable.text.SummarizeText;
import escoria.callable.text.SummaryResult;
import escoria.callable.text.TextSpan;
import escoria.core.FoundationAccess;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TextIntegrationTest {
    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;

    @TempDir
    Path tempDir;

    @Test
    void registersAllSevenOperationsWithCorrectAvailabilityAndFamilySelection() throws Exception {
        try (var runtime = FoundationAccess.newRuntime(tempDir, event -> {})) {
            ObjectNode listed = runtime.request("operation.list", JSON.objectNode());
            Map<String, JsonNode> ops = toMap(listed.path("operations"), "operationId");

            for (String deterministicId : List.of(
                    "text.extract.regex",
                    "text.extract.literal",
                    "text.summarize.extractive",
                    "text.reformulate.lines")) {
                assertTrue(ops.containsKey(deterministicId), "Missing " + deterministicId);
                assertTrue(ops.get(deterministicId).path("available").asBoolean(),
                        deterministicId + " should be available offline");
            }

            for (String qwenId : List.of(
                    "text.extract.qwen",
                    "text.summarize.qwen",
                    "text.reformulate.qwen")) {
                assertTrue(ops.containsKey(qwenId), "Missing " + qwenId);
                assertFalse(ops.get(qwenId).path("available").asBoolean(),
                        qwenId + " should be unavailable when Qwen is disabled");
                assertFalse(ops.get(qwenId).path("reason").asText().isBlank(),
                        qwenId + " should expose unavailability reason");
            }

            // Calling unavailable Qwen op fails cleanly
            assertThrows(IllegalArgumentException.class, () -> runtime.invoke(JSON.objectNode()
                    .put("operationId", "text.extract.qwen")
                    .set("arguments", JSON.objectNode().set("input", JSON.objectNode()
                            .put("criterion", "date")
                            .put("maxMatches", 1)
                            .set("sources", JSON.arrayNode().add(
                                    JSON.objectNode().put("sourceId", "s1").put("text", "2026-12-01")))))));

            // Family resolution via Operations.preferred(...)
            assertTrue(runtime.bindings().operations().preferred(ExtractEvidence.class) != null);
            assertTrue(runtime.bindings().operations().preferred(SummarizeText.class) != null);
            assertThrows(IllegalArgumentException.class,
                    () -> runtime.bindings().operations().preferred(ReformulateText.class));

            // Direct JSON invocation of §6 examples & inspection
            runtime.invoke(JSON.objectNode()
                    .put("operationId", "text.extract.regex")
                    .set("arguments", JSON.objectNode().set("input", JSON.objectNode()
                            .put("regex", "Due: ([0-9-]+)")
                            .put("captureGroup", 1)
                            .put("maxMatches", 4)
                            .set("sources", JSON.arrayNode().add(
                                    JSON.objectNode().put("sourceId", "note-1")
                                            .put("text", "Due: 2026-12-01. Cost: EUR 50."))))));

            ObjectNode regexInspected = inspectLatest(runtime);
            assertEquals("returned", regexInspected.path("execution").path("state").asText());
            JsonNode spanOut = regexInspected.path("calls").get(0).path("result").path("spans").get(0);
            assertEquals("note-1", spanOut.path("sourceId").asText());
            assertEquals(5, spanOut.path("start").asInt());
            assertEquals(15, spanOut.path("end").asInt());
            assertEquals("2026-12-01", spanOut.path("text").asText());

            // Family invocation (SummarizeText -> text.summarize.extractive)
            runtime.invoke(JSON.objectNode()
                    .put("family", SummarizeText.class.getName())
                    .set("arguments", JSON.objectNode().set("input", JSON.objectNode()
                            .put("focus", "Cost")
                            .put("languageTag", "en")
                            .put("maxChars", 80)
                            .set("sources", JSON.arrayNode().add(
                                    JSON.objectNode().put("sourceId", "note-1")
                                            .put("text", "Due: 2026-12-01. Cost: EUR 50."))))));
            ObjectNode sumInspected = inspectLatest(runtime);
            assertEquals("text.summarize.extractive",
                    sumInspected.path("calls").get(0).path("operationId").asText());
            assertEquals("Cost: EUR 50.",
                    sumInspected.path("calls").get(0).path("result").path("text").asText());

            // DirectInput rejections: unknown LineForm enum, null source item, unpaired surrogate
            assertThrows(IllegalArgumentException.class, () -> runtime.invoke(JSON.objectNode()
                    .put("operationId", "text.reformulate.lines")
                    .set("arguments", JSON.objectNode().set("input", JSON.objectNode()
                            .put("text", "a\nb")
                            .put("form", "UNKNOWN")))));

            assertThrows(IllegalArgumentException.class, () -> runtime.invoke(JSON.objectNode()
                    .put("operationId", "text.extract.regex")
                    .set("arguments", JSON.objectNode().set("input", JSON.objectNode()
                            .put("regex", "a")
                            .put("captureGroup", 0)
                            .put("maxMatches", 1)
                            .set("sources", JSON.arrayNode().addNull())))));

            runtime.invoke(JSON.objectNode()
                    .put("operationId", "text.reformulate.lines")
                    .set("arguments", JSON.objectNode().set("input", JSON.objectNode()
                            .put("text", "bad\uD800")
                            .put("form", "BULLETS"))));
            ObjectNode badUnicodeInspected = inspectLatest(runtime);
            assertEquals("failed", badUnicodeInspected.path("execution").path("state").asText());
            assertFalse(badUnicodeInspected.path("execution").path("observationProblems").isEmpty());

            runtime.invoke(JSON.objectNode()
                    .put("operationId", "text.extract.regex")
                    .set("arguments", JSON.objectNode().set("input", JSON.objectNode()
                            .put("regex", "[")
                            .put("captureGroup", 0)
                            .put("maxMatches", 1)
                            .set("sources", JSON.arrayNode().add(
                                    JSON.objectNode().put("sourceId", "s1").put("text", "abc"))))));
            ObjectNode badRegexInspected = inspectLatest(runtime);
            assertEquals("failed", badRegexInspected.path("execution").path("state").asText());
            assertTrue(badRegexInspected.path("calls").get(0).path("exception").path("type").asText()
                    .contains("IllegalArgumentException"));
        }
    }

    @Test
    void composesNestedTextRoutineAndRetainsEvidenceAcrossExecutions() throws Exception {
        // Save Routine implementing §7 composition: text.extract.regex -> text.reformulate.lines
        String routineId;
        try (var runtime = FoundationAccess.newRuntime(tempDir, event -> {})) {
            ObjectNode savedTyped = runtime.request("routine.save", JSON.objectNode()
                    .put("displayName", "Extract And Bulletize")
                    .put("body", """
                            var regex = operations().require("text.extract.regex",
                                PatternExtractionRequest.class, EvidenceResult.class);
                            var evidence = regex.call(new PatternExtractionRequest(
                                input.sources(), input.criterion(), 1, input.maxMatches()));
                            var lines = evidence.spans().stream().map(TextSpan::text)
                                .collect(java.util.stream.Collectors.joining("\\n"));
                            var format = operations().require("text.reformulate.lines",
                                LineFormatRequest.class, ReformulationResult.class);
                            return format.call(new LineFormatRequest(lines, LineForm.BULLETS));""")
                    .set("declaration", JSON.objectNode()
                            .put("inputType", "EvidenceRequest")
                            .put("outputType", "ReformulationResult")));
            routineId = savedTyped.path("routineId").asText();
        }

        // Restart runtime to compile & load Routine, invoke it, and verify nested ExecutionTrace calls
        Path retainedJson = tempDir.resolve("retained-evidence.json");
        try (var runtime = FoundationAccess.newRuntime(tempDir, event -> {})) {
            runtime.invoke(JSON.objectNode()
                    .put("operationId", routineId)
                    .set("arguments", JSON.objectNode().set("input", JSON.objectNode()
                            .put("criterion", "Due: ([0-9-]+)")
                            .put("maxMatches", 10)
                            .set("sources", JSON.arrayNode()
                                    .add(JSON.objectNode().put("sourceId", "doc-1")
                                            .put("text", "Due: 2026-12-01. Due: 2026-12-15."))))));

            ObjectNode inspected = inspectLatest(runtime);
            assertEquals("returned", inspected.path("execution").path("state").asText());
            ArrayNode calls = (ArrayNode) inspected.path("calls");
            assertEquals(3, calls.size());
            String rootCallId = calls.get(0).path("callId").asText();
            assertEquals(routineId, calls.get(0).path("operationId").asText());
            assertEquals("- 2026-12-01\n- 2026-12-15", calls.get(0).path("result").path("text").asText());
            assertTrue(calls.get(0).path("effects").isEmpty());

            assertEquals("text.extract.regex", calls.get(1).path("operationId").asText());
            assertEquals(rootCallId, calls.get(1).path("parentCallId").asText());
            assertEquals("text.reformulate.lines", calls.get(2).path("operationId").asText());
            assertEquals(rootCallId, calls.get(2).path("parentCallId").asText());

            // Execution 1 for retained evidence check: extract spans and retain original text + spans in ordinary JSON
            String originalText = "Due: 2026-12-01. Cost: EUR 50.";
            var extractLiteral = runtime.bindings().operations().preferred(ExtractEvidence.class);
            EvidenceResult ev = extractLiteral.call(new escoria.callable.text.EvidenceRequest(
                    List.of(new escoria.callable.text.TextPart("note-1", originalText)), "EUR 50", 4));
            ObjectNode retained = JSON.objectNode().put("sourceText", originalText);
            retained.set("evidence", TextTestSupport.MAPPER.valueToTree(ev));
            Files.writeString(retainedJson, retained.toString());
        }

        // Separate CoreRuntime execution reads retained JSON, verifies span offsets, and re-extracts on edited text
        try (var runtime = FoundationAccess.newRuntime(tempDir, event -> {})) {
            JsonNode loaded = TextTestSupport.MAPPER.readTree(Files.readString(retainedJson));
            String retainedText = loaded.path("sourceText").asText();
            JsonNode span = loaded.path("evidence").path("spans").get(0);
            assertEquals(span.path("text").asText(),
                    retainedText.substring(span.path("start").asInt(), span.path("end").asInt()));

            String editedText = retainedText.replace("EUR 50", "EUR 75");
            var extractLiteral = runtime.bindings().operations().preferred(ExtractEvidence.class);
            EvidenceResult updated = extractLiteral.call(new escoria.callable.text.EvidenceRequest(
                    List.of(new escoria.callable.text.TextPart("note-1", editedText)), "EUR 75", 4));
            TextSpan newSpan = updated.spans().getFirst();
            assertEquals("EUR 75", editedText.substring(newSpan.start(), newSpan.end()));
        }
    }

    @Test
    @EnabledIf("escoria.core.text.TextTestSupport#hasLocalQwenAssets")
    void realQwenServerExecutesAllThreeQwenTextOperationsAndTerminatesOnClose() throws Exception {
        Files.writeString(tempDir.resolve("generator-qwen.json"),
                TextTestSupport.qwenConfig(
                                TextTestSupport.localLlamaExe(),
                                TextTestSupport.localQwenModel(),
                                0, 4096, 128, 60, 60, 60)
                        .toString());

        try (var runtime = FoundationAccess.newRuntime(tempDir, event -> {})) {
            ObjectNode listed = runtime.request("operation.list", JSON.objectNode());
            Map<String, JsonNode> ops = toMap(listed.path("operations"), "operationId");
            for (String qwenId : List.of("text.extract.qwen", "text.summarize.qwen", "text.reformulate.qwen")) {
                assertTrue(ops.get(qwenId).path("available").asBoolean(),
                        qwenId + " should be available when local Qwen assets are configured");
            }

            var extract = runtime.bindings().operations()
                    .require("text.extract.qwen", ExtractEvidence.class);
            String evidenceSource = "Delivery was postponed to Tuesday.";
            EvidenceResult extracted = extract.call(new escoria.callable.text.EvidenceRequest(
                    List.of(new escoria.callable.text.TextPart("s1", evidenceSource)),
                    "new delivery day", 2));
            for (TextSpan span : extracted.spans()) {
                assertEquals(span.text(), evidenceSource.substring(span.start(), span.end()));
                assertTrue(TextValidation.isSurrogateBoundary(evidenceSource, span.start()));
                assertTrue(TextValidation.isSurrogateBoundary(evidenceSource, span.end()));
            }

            var summarize = runtime.bindings().operations()
                    .require("text.summarize.qwen", SummarizeText.class);
            SummaryResult summary = summarize.call(new escoria.callable.text.SummaryRequest(
                    List.of(new escoria.callable.text.TextPart(
                            "s1", "Do not ship 12 units before Tuesday; Anna may confirm.")),
                    "shipping constraints", "en", 120));
            assertTrue(summary.excerpts().isEmpty());
            assertTrue(summary.text().length() <= 120);
            assertTrue(summary.text().isEmpty() || !summary.text().isBlank());

            var reformulate = runtime.bindings().operations()
                    .require("text.reformulate.qwen", ReformulateText.class);
            var rewritten = reformulate.call(new escoria.callable.text.ReformulationRequest(
                    "Send the report by Tuesday.", "make polite and concise", "en", 120));
            assertTrue(rewritten.text().length() <= 120);
            assertFalse(rewritten.text().isBlank());
        }
    }

    private static Map<String, JsonNode> toMap(JsonNode array, String keyField) {
        return java.util.stream.StreamSupport.stream(array.spliterator(), false)
                .collect(Collectors.toMap(node -> node.path(keyField).asText(), Function.identity()));
    }

    private static ObjectNode inspectLatest(FoundationAccess.CoreRuntimeHandle runtime) throws Exception {
        ObjectNode list = runtime.request("execution.list", JSON.objectNode());
        String latestId = list.path("executions").get(0).path("executionId").asText();
        return runtime.request("execution.inspect", JSON.objectNode().put("executionId", latestId));
    }
}
