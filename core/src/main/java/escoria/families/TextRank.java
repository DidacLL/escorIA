package escoria.families;

import escoria.core.Core;
import escoria.core.Family;
import escoria.core.Operation;
import escoria.operations.FuzzyTextRank;
import escoria.operations.LexicalTextRank;
import escoria.operations.LlamaEmbeddingRank;
import escoria.operations.LlamaRerank;
import escoria.operations.OnnxEmbeddingRank;
import escoria.toolkit.LlamaClient;
import escoria.toolkit.ModelConfig;

import java.util.List;

/**
 * Family for ranking candidate passages against a query.
 *
 * <p>Alternative implementations span fast lexical scoring ({@link LexicalTextRank}),
 * edit-distance/fuzzy matching ({@link FuzzyTextRank}), local ONNX dense embeddings
 * ({@link OnnxEmbeddingRank}), and {@code llama.cpp} embeddings/rerankers
 * ({@link LlamaEmbeddingRank}, {@link LlamaRerank}) — without hardcoding any specific model.
 */
public interface TextRank extends Family<TextRank.Input, TextRank.Result> {

    record Input(String query, List<String> candidates, int topK, String cacheName) {}

    record Match(int index, String text, double score) {}

    record Result(List<Match> matches) {}

    /** Fastest available implementation (pure CPU lexical BM25). */
    static Class<? extends Operation<Input, Result>> fastest() {
        return LexicalTextRank.class;
    }

    /** Most capable available implementation based on configured local resources. */
    static Operation<Input, Result> best(Core core) {
        if (ModelConfig.get("llama.rerank.url").map(LlamaClient::isReachable).orElse(false)) {
            return new LlamaRerank(core);
        }
        if (ModelConfig.hasExistingPaths("embedding.onnx.model", "embedding.onnx.tokenizer")) {
            return new OnnxEmbeddingRank(core);
        }
        if (ModelConfig.get("llama.embedding.url").map(LlamaClient::isReachable).orElse(false)) {
            return new LlamaEmbeddingRank(core);
        }
        return new LexicalTextRank(core);
    }

    /** Adaptive selector choosing neural ranking when configured on multi-core hardware, else lexical BM25. */
    static Operation<Input, Result> adaptive(Core core) {
        if (Runtime.getRuntime().availableProcessors() >= 4) {
            return best(core);
        }
        return new LexicalTextRank(core);
    }
}
