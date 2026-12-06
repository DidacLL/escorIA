package escoria.core.foundation;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import escoria.callable.RuntimeBindings;
import escoria.callable.semantic.E5Role;
import escoria.core.FoundationAccess;
import escoria.core.Operations;
import escoria.core.PlanDSettings;
import escoria.core.Settings;
import escoria.core.learning.LearningOperations;
import escoria.core.semantic.E5Encoder;
import escoria.core.semantic.SemanticOperations;
import escoria.core.text.QwenLocalGenerator;
import escoria.core.text.TextOperations;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CoreFoundationTest {
    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;
    private static final Set<String> EXPECTED_OPERATION_IDS = Set.of(
            "files.properties",
            "owner.ask",
            "owner.choose",
            "compare.exact",
            "compare.edit",
            "compare.tokens",
            "compare.e5",
            "represent.lexical",
            "represent.e5",
            "retrieve.lexical",
            "retrieve.e5",
            "rank.lexical",
            "rank.e5",
            "retrieve.prepared.lexical",
            "retrieve.prepared.e5",
            "choose.alias",
            "choose.ranked.lexical",
            "choose.ranked.e5",
            "choose.criterion.qwen",
            "judge.text-condition",
            "judge.support.qwen",
            "text.extract.regex",
            "text.extract.literal",
            "text.extract.qwen",
            "text.summarize.extractive",
            "text.summarize.qwen",
            "text.reformulate.lines",
            "text.reformulate.qwen",
            "classify.examples.nearest",
            "classify.examples.nb",
            "classify.nb.fit",
            "classify.nb.fitted",
            "estimate.mean",
            "estimate.median",
            "estimate.mean.update",
            "estimate.mean.prepared",
            "match.keys",
            "match.weighted",
            "allocate.feasible.search");
    private static final Set<String> PLAN_D_FAMILIES = Set.of(
            "escoria.callable.learning.ClassifyExamples",
            "escoria.callable.semantic.RankText",
            "escoria.callable.semantic.RetrieveText",
            "escoria.callable.semantic.ChooseText",
            "escoria.callable.text.ExtractEvidence",
            "escoria.callable.text.SummarizeText",
            "escoria.callable.text.ReformulateText");

    @TempDir
    Path tempDir;

    @Test
    void coreRuntimeRegistersPlanDSettingsAndClosesCleanly() throws IOException {
        try (var runtime = FoundationAccess.newRuntime(tempDir, event -> {})) {
            for (String group : List.of(
                    PlanDSettings.CHOOSE_RANKED_LEXICAL,
                    PlanDSettings.CHOOSE_RANKED_E5,
                    PlanDSettings.CLASSIFY_EXAMPLES_NEAREST,
                    PlanDSettings.CLASSIFY_NB,
                    PlanDSettings.ENCODER_E5,
                    PlanDSettings.GENERATOR_QWEN,
                    PlanDSettings.SUMMARIZE_STOPWORDS)) {
                ObjectNode got = runtime.request("settings.get", JSON.objectNode().put("group", group));
                assertEquals(group, got.path("group").asText());
                assertEquals(0, got.path("problems").size());
            }

            ObjectNode listed = runtime.request("operation.list", JSON.objectNode());
            Set<String> opIds = listed.path("operations").findValuesAsText("operationId")
                    .stream().collect(Collectors.toSet());
            assertEquals(39, opIds.size());
            assertEquals(EXPECTED_OPERATION_IDS, opIds);
            assertEquals(10, listed.path("families").size());
            Set<String> familyNames = listed.path("families").findValuesAsText("family")
                    .stream().collect(Collectors.toSet());
            assertTrue(familyNames.containsAll(PLAN_D_FAMILIES));
            assertNotNull(runtime.bindings().operations());
        }
    }

    @Test
    void operationsAndPackageRegistrarSeamsAreAccessibleAcrossPackages() {
        Settings settings = FoundationAccess.newSettings(tempDir);
        PlanDSettings.register(settings);
        try (E5Encoder e5 = new E5Encoder(settings, tempDir.resolve("native"));
             QwenLocalGenerator qwen = new QwenLocalGenerator(settings)) {
            RuntimeBindings bindings = new RuntimeBindings() {
                @Override
                public escoria.callable.OperationLookup operations() {
                    return null;
                }

                @Override
                public <I, O> O observe(
                        escoria.callable.Operation<I, O> operation, I input, escoria.callable.CheckedWork<O> body)
                        throws Exception {
                    return body.run();
                }

                @Override
                public void reportEffect(String description) {}
            };
            Operations operations = FoundationAccess.newOperations(bindings, settings, e5, qwen);
            assertEquals(39, FoundationAccess.entries(operations).size());
            Set<String> registeredIds = FoundationAccess.entries(operations).stream()
                    .map(Operations.Entry::id)
                    .collect(Collectors.toSet());
            assertEquals(EXPECTED_OPERATION_IDS, registeredIds);

            // Verify domain registrar seams register their expected operation counts across packages
            List<Operations.Entry<?, ?>> semanticEntries = new ArrayList<>();
            List<Operations.Entry<?, ?>> textEntries = new ArrayList<>();
            List<Operations.Entry<?, ?>> learningEntries = new ArrayList<>();
            SemanticOperations.register(semanticEntries::add, bindings, settings, e5, qwen);
            TextOperations.register(textEntries::add, bindings, settings, qwen);
            LearningOperations.register(learningEntries::add, bindings, settings);
            assertEquals(18, semanticEntries.size());
            assertEquals(7, textEntries.size());
            assertEquals(11, learningEntries.size());
        }
    }

    @Test
    @EnabledIf("escoria.core.foundation.E5EncoderTest#hasLocalE5Assets")
    void coreRuntimeWithEnabledE5DoesNotStageNativeDllsInsideAppDataAndDeletesCleanly(@TempDir Path appData)
            throws IOException {
        Path assets = E5EncoderTest.localE5AssetsDir();
        Files.writeString(appData.resolve("encoder-e5.json"), JSON.objectNode()
                .put("enabled", true)
                .put("modelDirectory", assets.toString())
                .put("threads", 2)
                .toString());

        try (var runtime = FoundationAccess.newRuntime(appData, event -> {})) {
            E5Encoder encoder = runtime.e5Encoder();
            assertTrue(encoder.unavailabilityReason().isEmpty());
            float[] vector = encoder.encode("Quan arriba el tren?", E5Role.QUERY);
            assertEquals(384, vector.length);
            assertFalse(Files.exists(appData.resolve("native-tokenizer")),
                    "CoreRuntime must not stage native tokenizer DLLs inside applicationData");
        }

        assertFalse(Files.exists(appData.resolve("native-tokenizer")));
        try (var walk = Files.walk(appData)) {
            for (Path path : walk.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(path);
            }
        }
        assertFalse(Files.exists(appData));
    }
}
