package escoria.operations;

import ai.djl.huggingface.tokenizers.Encoding;
import ai.djl.huggingface.tokenizers.HuggingFaceTokenizer;
import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.TextRank;
import escoria.protocol.ApplicationPaths;
import escoria.toolkit.ModelConfig;
import escoria.toolkit.OnnxSupport;
import escoria.toolkit.TextProcessing;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Dense embedding ranking using any owner-configured local ONNX text encoder
 * ({@code embedding.onnx.model} + {@code embedding.onnx.tokenizer} in {@link ModelConfig}).
 *
 * <p>When {@code cacheName} is provided, passage vectors are persisted under
 * {@code <escoria.root>/information/embeddings/} and reused across sessions to compare
 * prepared vs. fresh encoding.
 */
public class OnnxEmbeddingRank extends Operation<TextRank.Input, TextRank.Result> implements TextRank {

    private static final ObjectMapper JSON = JsonMapper.builder().build();

    public OnnxEmbeddingRank(Core core) {
        super(core);
    }

    @Override
    public TextRank.Result execute(TextRank.Input input, Consumer<TextRank.Result> output) {
        if (input == null || input.candidates() == null || input.candidates().isEmpty()) {
            return new TextRank.Result(List.of());
        }
        Path modelPath = ModelConfig.getPath("embedding.onnx.model").orElseThrow(() ->
            new IllegalStateException("Configure embedding.onnx.model in " + ModelConfig.FILE));
        Path tokenizerPath = ModelConfig.getPath("embedding.onnx.tokenizer").orElseThrow(() ->
            new IllegalStateException("Configure embedding.onnx.tokenizer in " + ModelConfig.FILE));
        String queryPrefix = ModelConfig.get("embedding.onnx.queryPrefix", "");
        String passagePrefix = ModelConfig.get("embedding.onnx.passagePrefix", "");

        try (HuggingFaceTokenizer tokenizer = OnnxSupport.openTokenizer(tokenizerPath);
             OrtSession session = OnnxSupport.openSession(modelPath)) {

            float[] queryVec = encode(session, tokenizer, queryPrefix + input.query());
            Map<String, float[]> cache = loadCache(input.cacheName());
            boolean cacheDirty = false;

            var scored = new ArrayList<TextRank.Match>(input.candidates().size());
            for (int i = 0; i < input.candidates().size(); i++) {
                String candidate = input.candidates().get(i);
                float[] vec = cache.get(candidate);
                if (vec == null) {
                    vec = encode(session, tokenizer, passagePrefix + candidate);
                    if (input.cacheName() != null && !input.cacheName().isBlank()) {
                        cache.put(candidate, vec);
                        cacheDirty = true;
                    }
                }
                scored.add(new TextRank.Match(i, candidate, TextProcessing.cosine(queryVec, vec)));
            }
            if (cacheDirty) {
                saveCache(input.cacheName(), cache);
            }

            scored.sort(Comparator.comparingDouble(TextRank.Match::score).reversed()
                .thenComparingInt(TextRank.Match::index));
            int limit = input.topK() > 0 ? Math.min(input.topK(), scored.size()) : scored.size();
            return new TextRank.Result(List.copyOf(scored.subList(0, limit)));
        } catch (OrtException failure) {
            throw new IllegalStateException("ONNX embedding inference failed: " + failure.getMessage(), failure);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private static float[] encode(OrtSession session, HuggingFaceTokenizer tokenizer, String text)
        throws OrtException {

        Encoding encoded = tokenizer.encode(text);
        Map<String, OnnxTensor> tensors = OnnxSupport.buildTextInputs(session, encoded);
        try {
            String outputName = session.getOutputNames().contains("last_hidden_state")
                ? "last_hidden_state"
                : session.getOutputNames().iterator().next();
            try (var result = session.run(tensors, Set.of(outputName))) {
                Object value = result.get(0).getValue();
                if (value instanceof float[][][] hidden) {
                    return meanPoolAndNormalize(hidden[0], encoded.getAttentionMask());
                }
                if (value instanceof float[][] pooled) {
                    return normalize(pooled[0]);
                }
                throw new IllegalStateException("Unsupported ONNX embedding output type: " + value.getClass());
            }
        } finally {
            OnnxSupport.closeAll(tensors);
        }
    }

    private static float[] meanPoolAndNormalize(float[][] tokens, long[] mask) {
        int dim = tokens[0].length;
        double[] sum = new double[dim];
        double count = 0.0;
        for (int t = 0; t < tokens.length && t < mask.length; t++) {
            if (mask[t] == 0) {
                continue;
            }
            count += 1.0;
            for (int d = 0; d < dim; d++) {
                sum[d] += tokens[t][d];
            }
        }
        float[] vec = new float[dim];
        if (count > 0.0) {
            for (int d = 0; d < dim; d++) {
                vec[d] = (float) (sum[d] / count);
            }
        }
        return normalize(vec);
    }

    private static float[] normalize(float[] vec) {
        double norm = 0.0;
        for (float v : vec) {
            norm += (double) v * v;
        }
        norm = Math.sqrt(norm);
        if (norm > 0.0) {
            for (int i = 0; i < vec.length; i++) {
                vec[i] = (float) (vec[i] / norm);
            }
        }
        return vec;
    }

    static Map<String, float[]> loadCache(String cacheName) throws IOException {
        var map = new LinkedHashMap<String, float[]>();
        if (cacheName == null || cacheName.isBlank()) {
            return map;
        }
        Path path = cachePath(cacheName);
        if (!Files.isRegularFile(path)) {
            return map;
        }
        var root = JSON.readTree(path.toFile());
        for (var entry : root.properties()) {
            var arr = entry.getValue();
            float[] vec = new float[arr.size()];
            for (int i = 0; i < arr.size(); i++) {
                vec[i] = (float) arr.get(i).asDouble();
            }
            map.put(entry.getKey(), vec);
        }
        return map;
    }

    static void saveCache(String cacheName, Map<String, float[]> cache) throws IOException {
        Path path = cachePath(cacheName);
        Files.createDirectories(path.getParent());
        JSON.writeValue(path.toFile(), cache);
    }

    private static Path cachePath(String cacheName) {
        String safe = cacheName.replaceAll("[^a-zA-Z0-9._-]", "_");
        return ApplicationPaths.INFORMATION.resolve("embeddings").resolve(safe + ".json");
    }
}
