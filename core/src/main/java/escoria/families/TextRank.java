package escoria.families;

import escoria.core.Core;
import escoria.core.Family;
import escoria.core.Operation;
import escoria.operations.FuzzyTextRank;
import escoria.operations.LexicalTextRank;
import escoria.operations.OnnxEmbeddingRank;
import escoria.toolkit.ModelConfig;
import escoria.toolkit.SystemResources;

import java.util.List;

/**
 * Family for ranking candidate passages against a query.
 *
 * <p>Alternative implementations span fast lexical scoring ({@link LexicalTextRank}),
 * edit-distance/fuzzy matching ({@link FuzzyTextRank}), and in-process local ONNX dense embeddings
 * ({@link OnnxEmbeddingRank}, with model-fingerprinted prepared vector caching).
 */
public interface TextRank extends Family<TextRank.Input, TextRank.Result> {

    record Input(String query, List<String> candidates, int topK, String cacheName) {}

    record Match(int index, String text, double score) {}

    record Result(List<Match> matches) {}

    /** Fastest available implementation (pure CPU lexical BM25). */
    static Class<? extends Operation<Input, Result>> fastest() {
        return LexicalTextRank.class;
    }

    /** Most capable available implementation: in-process ONNX embeddings when configured, else lexical BM25. */
    static Class<? extends Operation<Input, Result>> best(Core core) {
        if (ModelConfig.hasExistingPaths("embedding.onnx.model", "embedding.onnx.tokenizer")) {
            return OnnxEmbeddingRank.class;
        }
        return LexicalTextRank.class;
    }

    /**
     * Adaptive selector: uses in-process ONNX embeddings when configured and system CPU/memory
     * headroom is available; falls back to lightweight lexical BM25 under heavy load.
     */
    static Class<? extends Operation<Input, Result>> adaptive(Core core) {
        if (!SystemResources.isUnderLoad(1024)
            && ModelConfig.hasExistingPaths("embedding.onnx.model", "embedding.onnx.tokenizer")) {
            return OnnxEmbeddingRank.class;
        }
        return LexicalTextRank.class;
    }
}
