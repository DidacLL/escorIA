package escoria.operations;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.TextRank;
import escoria.toolkit.LlamaClient;
import escoria.toolkit.TextProcessing;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Dense embedding ranking using any embedding GGUF served by a local {@code llama-server}
 * ({@code llama.embedding.url} in {@link escoria.toolkit.ModelConfig}, defaulting to {@code llama.url}).
 */
public class LlamaEmbeddingRank extends Operation<TextRank.Input, TextRank.Result> implements TextRank {

    public LlamaEmbeddingRank(Core core) {
        super(core);
    }

    @Override
    public TextRank.Result execute(TextRank.Input input, Consumer<TextRank.Result> output) {
        if (input == null || input.candidates() == null || input.candidates().isEmpty()) {
            return new TextRank.Result(List.of());
        }
        String url = LlamaClient.baseUrlFor("llama.embedding.url", LlamaClient.baseUrl());
        try {
            Map<String, float[]> cache = OnnxEmbeddingRank.loadCache(input.cacheName());
            var toEncode = new ArrayList<String>();
            toEncode.add(input.query());
            var uncached = new ArrayList<String>();
            for (String candidate : input.candidates()) {
                if (!cache.containsKey(candidate)) {
                    uncached.add(candidate);
                    toEncode.add(candidate);
                }
            }

            List<float[]> vectors = LlamaClient.embeddings(url, toEncode);
            float[] queryVec = vectors.get(0);
            boolean cacheDirty = false;
            for (int i = 0; i < uncached.size(); i++) {
                float[] vec = vectors.get(i + 1);
                cache.put(uncached.get(i), vec);
                if (input.cacheName() != null && !input.cacheName().isBlank()) {
                    cacheDirty = true;
                }
            }
            if (cacheDirty) {
                OnnxEmbeddingRank.saveCache(input.cacheName(), cache);
            }

            var scored = new ArrayList<TextRank.Match>(input.candidates().size());
            for (int i = 0; i < input.candidates().size(); i++) {
                String candidate = input.candidates().get(i);
                scored.add(new TextRank.Match(i, candidate, TextProcessing.cosine(queryVec, cache.get(candidate))));
            }
            scored.sort(Comparator.comparingDouble(TextRank.Match::score).reversed()
                .thenComparingInt(TextRank.Match::index));
            int limit = input.topK() > 0 ? Math.min(input.topK(), scored.size()) : scored.size();
            return new TextRank.Result(List.copyOf(scored.subList(0, limit)));
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Embedding request interrupted", interrupted);
        }
    }
}
