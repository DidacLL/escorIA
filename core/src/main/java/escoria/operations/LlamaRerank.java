package escoria.operations;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.TextRank;
import escoria.toolkit.LlamaClient;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;

/**
 * Cross-encoder reranking using any reranker GGUF served by a local {@code llama-server}
 * ({@code llama.rerank.url} in {@link escoria.toolkit.ModelConfig}, defaulting to {@code llama.url}).
 */
public class LlamaRerank extends Operation<TextRank.Input, TextRank.Result> implements TextRank {

    public LlamaRerank(Core core) {
        super(core);
    }

    @Override
    public TextRank.Result execute(TextRank.Input input, Consumer<TextRank.Result> output) {
        if (input == null || input.candidates() == null || input.candidates().isEmpty()) {
            return new TextRank.Result(List.of());
        }
        String url = LlamaClient.baseUrlFor("llama.rerank.url", LlamaClient.baseUrl());
        try {
            double[] scores = LlamaClient.rerank(url, input.query(), input.candidates());
            var scored = new ArrayList<TextRank.Match>(input.candidates().size());
            for (int i = 0; i < input.candidates().size(); i++) {
                scored.add(new TextRank.Match(i, input.candidates().get(i), scores[i]));
            }
            scored.sort(Comparator.comparingDouble(TextRank.Match::score).reversed()
                .thenComparingInt(TextRank.Match::index));
            int limit = input.topK() > 0 ? Math.min(input.topK(), scored.size()) : scored.size();
            return new TextRank.Result(List.copyOf(scored.subList(0, limit)));
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Rerank request interrupted", interrupted);
        }
    }
}
