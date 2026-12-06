package escoria.core.foundation;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import escoria.core.FoundationAccess;
import escoria.core.PlanDSettings;
import escoria.core.Settings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlanDSettingsTest {
    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;

    @TempDir
    Path tempDir;

    @Test
    void registersAllSevenGroupsWithCleanDefaultsAndStartupSnapshots() throws IOException {
        Settings settings = FoundationAccess.newSettings(tempDir);
        PlanDSettings.register(settings);

        for (String group : List.of(
                PlanDSettings.CHOOSE_RANKED_LEXICAL,
                PlanDSettings.CHOOSE_RANKED_E5,
                PlanDSettings.CLASSIFY_EXAMPLES_NEAREST,
                PlanDSettings.CLASSIFY_NB,
                PlanDSettings.ENCODER_E5,
                PlanDSettings.GENERATOR_QWEN,
                PlanDSettings.SUMMARIZE_STOPWORDS)) {
            ObjectNode described = FoundationAccess.getSettings(settings, JSON.objectNode().put("group", group));
            assertEquals(group, described.path("group").asText());
            assertFalse(described.path("restartRequired").asBoolean(), "Unexpected restartRequired on fresh " + group);
            assertEquals(0, described.path("problems").size(), "Unexpected problems on fresh " + group);
            assertTrue(described.path("effective").isObject(), "Expected object effective for " + group);
        }

        // Save valid update on startup-loaded group -> restartRequired = true, effective keeps startup snapshot
        ObjectNode update = JSON.objectNode().put("minimum", 0.5).put("lead", 0.2);
        ObjectNode saved = FoundationAccess.saveSettings(settings,
                JSON.objectNode().put("group", PlanDSettings.CHOOSE_RANKED_LEXICAL).set("value", update));
        assertTrue(saved.path("restartRequired").asBoolean());
        assertEquals(0, saved.path("problems").size());
        assertTrue(saved.path("effective").path("minimum").isNull());
        assertEquals(0.5, saved.path("saved").path("minimum").asDouble());

        // Reload in new Settings instance -> effective picks up saved values
        Settings reloaded = FoundationAccess.newSettings(tempDir);
        PlanDSettings.register(reloaded);
        JsonNode reloadedEffective = reloaded.effective(PlanDSettings.CHOOSE_RANKED_LEXICAL);
        assertEquals(0.5, reloadedEffective.path("minimum").asDouble());
        assertEquals(0.2, reloadedEffective.path("lead").asDouble());
    }

    @Test
    void rejectsInvalidBoundaryValuesWithoutSilentFallback() throws IOException {
        Settings settings = FoundationAccess.newSettings(tempDir);
        PlanDSettings.register(settings);

        assertInvalid(settings, PlanDSettings.CHOOSE_RANKED_LEXICAL,
                JSON.objectNode().put("minimum", 0.0).put("lead", 0.2));
        assertInvalid(settings, PlanDSettings.CHOOSE_RANKED_LEXICAL,
                JSON.objectNode().put("minimum", 1.1).put("lead", 0.2));
        assertInvalid(settings, PlanDSettings.CHOOSE_RANKED_LEXICAL,
                JSON.objectNode().put("minimum", 0.5).put("lead", 0.0));
        assertInvalid(settings, PlanDSettings.CHOOSE_RANKED_LEXICAL,
                JSON.objectNode().put("minimum", 0.5).putNull("lead"));
        assertInvalid(settings, PlanDSettings.CHOOSE_RANKED_LEXICAL,
                JSON.objectNode().put("minimum", 0.5).put("lead", 0.2).put("extra", 1));

        assertInvalid(settings, PlanDSettings.CHOOSE_RANKED_E5,
                JSON.objectNode().put("minimum", -1.1).put("lead", 0.5));
        assertInvalid(settings, PlanDSettings.CHOOSE_RANKED_E5,
                JSON.objectNode().put("minimum", 0.5).put("lead", 2.1));

        assertInvalid(settings, PlanDSettings.CLASSIFY_EXAMPLES_NEAREST,
                JSON.objectNode().put("minimum", -0.1).put("margin", 0.0));
        assertInvalid(settings, PlanDSettings.CLASSIFY_EXAMPLES_NEAREST,
                JSON.objectNode().put("minimum", 0.5).put("margin", 1.1));

        assertInvalid(settings, PlanDSettings.CLASSIFY_NB,
                JSON.objectNode().put("minimumLogLead", -0.01));

        assertInvalid(settings, PlanDSettings.ENCODER_E5,
                JSON.objectNode().put("enabled", false).putNull("modelDirectory").put("threads", 0));
        assertInvalid(settings, PlanDSettings.ENCODER_E5,
                JSON.objectNode().put("enabled", true).put("modelDirectory", tempDir.resolve("missing").toString()).put("threads", 2));
        ObjectNode blankModelDirResult = FoundationAccess.saveSettings(settings,
                JSON.objectNode().put("group", PlanDSettings.ENCODER_E5)
                        .set("value", JSON.objectNode().put("enabled", true).put("modelDirectory", "   ").put("threads", 2)));
        assertEquals(1, blankModelDirResult.path("problems").size(),
                "Blank modelDirectory when enabled=true should emit only the type/blank validation message");
        ObjectNode nullModelDirResult = FoundationAccess.saveSettings(settings,
                JSON.objectNode().put("group", PlanDSettings.ENCODER_E5)
                        .set("value", JSON.objectNode().put("enabled", true).putNull("modelDirectory").put("threads", 2)));
        assertEquals(1, nullModelDirResult.path("problems").size());

        assertInvalid(settings, PlanDSettings.GENERATOR_QWEN,
                qwenJson(false, null, null, -1, 4096, 4, 512));
        assertInvalid(settings, PlanDSettings.GENERATOR_QWEN,
                qwenJson(false, null, null, 70000, 4096, 4, 512));
        assertInvalid(settings, PlanDSettings.GENERATOR_QWEN,
                qwenJson(false, null, null, 0, 512, 4, 1024));
        assertInvalid(settings, PlanDSettings.GENERATOR_QWEN,
                qwenJson(true, tempDir.resolve("missing.exe").toString(), tempDir.resolve("missing.gguf").toString(), 0, 4096, 4, 512));

        assertInvalid(settings, PlanDSettings.SUMMARIZE_STOPWORDS,
                JSON.objectNode().set("filesByLanguage", JSON.objectNode().put("und", tempDir.toString())));
        assertInvalid(settings, PlanDSettings.SUMMARIZE_STOPWORDS,
                JSON.objectNode().set("filesByLanguage", JSON.objectNode().put("not_a_tag!", tempDir.toString())));
        assertInvalid(settings, PlanDSettings.SUMMARIZE_STOPWORDS,
                JSON.objectNode().set("filesByLanguage", JSON.objectNode().put("en", tempDir.resolve("absent.txt").toString())));

        // Verify persisted invalid file produces null effective on startup (no silent default fallback)
        Files.writeString(tempDir.resolve("classify-nb.json"), "{\"minimumLogLead\":-1.0}");
        Settings reloaded = FoundationAccess.newSettings(tempDir);
        PlanDSettings.register(reloaded);
        assertTrue(reloaded.effective(PlanDSettings.CLASSIFY_NB).isNull());
        ObjectNode described = FoundationAccess.getSettings(reloaded, JSON.objectNode().put("group", PlanDSettings.CLASSIFY_NB));
        assertFalse(described.path("problems").isEmpty());
    }

    @Test
    void acceptsValidStopwordsFileAndEnabledEnginePaths() throws IOException {
        Path stopwordFile = tempDir.resolve("en-stopwords.txt");
        Files.writeString(stopwordFile, "the\na\n");

        Path e5Dir = tempDir.resolve("e5-model");
        Files.createDirectories(e5Dir);
        Files.writeString(e5Dir.resolve("tokenizer.json"), "{}");
        Files.writeString(e5Dir.resolve("e5.onnx"), "dummy");

        Path qwenExe = tempDir.resolve("llama-server.exe");
        Path qwenModel = tempDir.resolve("qwen.gguf");
        Files.writeString(qwenExe, "exe");
        Files.writeString(qwenModel, "gguf");

        Settings settings = FoundationAccess.newSettings(tempDir);
        PlanDSettings.register(settings);

        ObjectNode stopwordsSaved = FoundationAccess.saveSettings(settings,
                JSON.objectNode().put("group", PlanDSettings.SUMMARIZE_STOPWORDS)
                        .set("value", JSON.objectNode().set("filesByLanguage",
                                JSON.objectNode().put("en", stopwordFile.toString()))));
        assertEquals(0, stopwordsSaved.path("problems").size());

        ObjectNode e5Saved = FoundationAccess.saveSettings(settings,
                JSON.objectNode().put("group", PlanDSettings.ENCODER_E5)
                        .set("value", JSON.objectNode()
                                .put("enabled", true)
                                .put("modelDirectory", e5Dir.toString())
                                .put("threads", 2)));
        assertEquals(0, e5Saved.path("problems").size());

        ObjectNode qwenSaved = FoundationAccess.saveSettings(settings,
                JSON.objectNode().put("group", PlanDSettings.GENERATOR_QWEN)
                        .set("value", qwenJson(true, qwenExe.toString(), qwenModel.toString(), 0, 4096, 4, 512)));
        assertEquals(0, qwenSaved.path("problems").size());
    }

    private static ObjectNode qwenJson(
            boolean enabled, String exe, String model, int port, int contextSize, int threads, int maxTokens) {
        ObjectNode node = JSON.objectNode().put("enabled", enabled);
        if (exe == null) node.putNull("executablePath");
        else node.put("executablePath", exe);
        if (model == null) node.putNull("modelPath");
        else node.put("modelPath", model);
        return node.put("port", port)
                .put("contextSize", contextSize)
                .put("threads", threads)
                .put("maxTokens", maxTokens)
                .put("startupTimeoutSeconds", 60)
                .put("queueTimeoutSeconds", 120)
                .put("requestTimeoutSeconds", 120);
    }

    private static void assertInvalid(Settings settings, String group, ObjectNode value) throws IOException {
        ObjectNode result = FoundationAccess.saveSettings(settings,
                JSON.objectNode().put("group", group).set("value", value));
        assertFalse(result.path("problems").isEmpty(), "Expected validation problems for " + group + ": " + value);
    }
}
