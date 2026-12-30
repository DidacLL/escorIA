package escoria.operations.support;

import escoria.application.ApplicationConfiguration;
import escoria.core.Core;
import escoria.families.Rank;
import escoria.operations.ranking.LexicalRank;
import escoria.routines.ranking.HybridRankRoutine;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

class ModelConfigurationTest {
    @TempDir Path temp;

    @Test
    void applicationOwnsTemplateAndCoreScopedPathsAndSelectorsUseTheirOwnRoot() throws Exception {
        Path first = temp.resolve("first");
        Path second = temp.resolve("second");
        Path config = first.resolve("configuration/escoria.properties");
        assertEquals("CPU", ModelConfig.loadFromRoot(first).get("onnx.provider", "CPU"));
        assertFalse(Files.exists(config));
        ApplicationConfiguration.ensureTemplate(first);
        String template = Files.readString(config);
        assertTrue(template.contains("[mean | cls | pooled]"));
        assertTrue(template.contains("[CPU | CUDA]"));
        assertFalse(template.contains("DIRECT_ML"));

        Files.createDirectories(first.resolve("models"));
        Files.writeString(first.resolve("models/model.onnx"), "fixture");
        Files.writeString(first.resolve("models/tokenizer.json"), "fixture");
        String owner = """
            embedding.onnx.model=models/model.onnx
            embedding.onnx.tokenizer=models/tokenizer.json
            onnx.device=2
            """;
        Files.writeString(config, owner);
        ApplicationConfiguration.ensureTemplate(first);
        assertEquals(owner, Files.readString(config));
        var settings = ModelConfig.loadFromRoot(first);
        assertEquals(first.resolve("models/model.onnx"), settings.requirePath("embedding.onnx.model"));
        assertTrue(OnnxTextEncoder.isConfigured(first));
        assertFalse(OnnxTextEncoder.isConfigured(second));
        assertEquals(2, OnnxSupport.configuredDevice(settings));
        assertEquals(HybridRankRoutine.class, Rank.best(new Core(first)));
        assertEquals(LexicalRank.class, Rank.best(new Core(second)));
        assertFalse(Files.exists(second.resolve("configuration/escoria.properties")));
    }

    @Test
    void poolingMethodsHonorTokenAndPooledShapesAndKeepExistingIdentities() {
        var mask = new long[]{1, 1, 0};
        var mean = OnnxTextEncoder.parsePooling("mean");
        var cls = OnnxTextEncoder.parsePooling("cls");
        var pooled = OnnxTextEncoder.parsePooling("pooled");
        var states = new float[][][]{{{3, 0}, {0, 3}, {100, 100}}};
        float expected = (float) Math.sqrt(0.5);

        assertArrayEquals(new float[]{expected, expected},
            OnnxTextEncoder.pooledVector(states, mask, mean, "tokens"), 0.00001f);
        assertArrayEquals(new float[]{1, 0}, OnnxTextEncoder.pooledVector(states, mask, cls, "tokens"), 0.00001f);
        assertArrayEquals(new float[]{0.6f, 0.8f},
            OnnxTextEncoder.pooledVector(new float[][]{{3, 4}}, mask, pooled, "pooled"), 0.00001f);
        assertThrows(IllegalArgumentException.class, () -> OnnxTextEncoder.pooledVector(
            new float[][]{{3, 4}}, mask, cls, "pooled"));
        assertThrows(IllegalArgumentException.class, () -> OnnxTextEncoder.parsePooling("unknown"));
        assertEquals("true", OnnxTextEncoder.poolingIdentity(mean));
        assertEquals("false", OnnxTextEncoder.poolingIdentity(pooled));
        assertEquals("cls", OnnxTextEncoder.poolingIdentity(cls));
    }

    @Test
    void embeddingIdentityTracksExternalOnnxWeightsAndTheirContent() throws Exception {
        Path model = temp.resolve("model.onnx");
        Path tokenizer = temp.resolve("tokenizer.json");
        Path external = temp.resolve("model.onnx_data");
        Files.createDirectories(temp.resolve("configuration"));
        Files.writeString(model, "graph");
        Files.writeString(tokenizer, "tokenizer");
        Files.writeString(temp.resolve("configuration/escoria.properties"), """
            embedding.onnx.model=model.onnx
            embedding.onnx.tokenizer=tokenizer.json
            """);
        ModelConfig config = ModelConfig.loadFromRoot(temp);
        var pooling = OnnxTextEncoder.parsePooling("mean");
        String withoutExternal = OnnxTextEncoder.identity(config, "", "", "last_hidden_state", pooling);

        Files.writeString(external, "weights-a");
        String withExternal = OnnxTextEncoder.identity(config, "", "", "last_hidden_state", pooling);
        assertNotEquals(withoutExternal, withExternal);

        Files.writeString(external, "weights-b");
        Files.setLastModifiedTime(external, FileTime.from(Instant.parse("2025-01-01T00:00:00Z")));
        String changedExternal = OnnxTextEncoder.identity(config, "", "", "last_hidden_state", pooling);
        assertNotEquals(withExternal, changedExternal);
    }
}
