package escoria.core.semantic;

import escoria.callable.Operation;
import escoria.callable.RuntimeBindings;
import escoria.callable.semantic.DenseText;
import escoria.callable.semantic.EncodeTextRequest;
import escoria.callable.semantic.RankText;
import escoria.callable.semantic.RankedResult;
import escoria.callable.semantic.RetrievalRequest;
import escoria.callable.semantic.RetrieveText;
import escoria.callable.semantic.RetrievedResult;
import escoria.callable.semantic.Score;
import escoria.callable.semantic.ScoredId;
import escoria.callable.semantic.SelectionRequest;
import escoria.callable.semantic.TextCandidate;
import escoria.callable.semantic.TextPair;

import java.util.ArrayList;
import java.util.List;

import static escoria.callable.semantic.E5Role.PASSAGE;
import static escoria.callable.semantic.E5Role.QUERY;
import static escoria.core.semantic.SemanticOperations.E5_RELEVANCE;
import static escoria.core.semantic.SemanticOperations.cosine;
import static escoria.core.semantic.SemanticOperations.highest;
import static escoria.core.semantic.SemanticOperations.item;
import static escoria.core.semantic.SemanticOperations.validateAlternatives;
import static escoria.core.semantic.SemanticOperations.validateLimit;

public final class EncoderOperations {
    private EncoderOperations() {}

    private static List<ScoredId> rank(E5Encoder encoder, String query, List<TextCandidate> candidates, int limit)
            throws Exception {
        validateLimit(limit);
        validateAlternatives(query, candidates);
        if (candidates.isEmpty() || limit == 0) return List.of();

        float[] queryValues = encoder.encode(new EncodeTextRequest(query, QUERY)).values();
        var scores = new ArrayList<ScoredId>(candidates.size());
        for (TextCandidate candidate : candidates) {
            float[] values = encoder.encode(new EncodeTextRequest(candidate.text(), PASSAGE)).values();
            scores.add(item(candidate.id(), E5_RELEVANCE, cosine(queryValues, values)));
        }
        return highest(scores, limit);
    }

    public static final class Compare extends Operation<TextPair, Score> {
        private final E5Encoder encoder;

        public Compare(RuntimeBindings bindings, E5Encoder encoder) {
            super(bindings);
            this.encoder = encoder;
        }

        @Override protected Score execute(TextPair input) throws Exception {
            float[] left = encoder.encode(new EncodeTextRequest(input.left(), QUERY)).values();
            float[] right = encoder.encode(new EncodeTextRequest(input.right(), QUERY)).values();
            return new Score("e5-qq-cosine", cosine(left, right));
        }
    }

    public static final class Represent extends Operation<EncodeTextRequest, DenseText> {
        private final E5Encoder encoder;

        public Represent(RuntimeBindings bindings, E5Encoder encoder) {
            super(bindings);
            this.encoder = encoder;
        }

        @Override protected DenseText execute(EncodeTextRequest input) throws Exception {
            return encoder.encode(input);
        }
    }

    public static final class Rank extends Operation<SelectionRequest, RankedResult> implements RankText {
        private final E5Encoder encoder;

        public Rank(RuntimeBindings bindings, E5Encoder encoder) {
            super(bindings);
            this.encoder = encoder;
        }

        @Override protected RankedResult execute(SelectionRequest input) throws Exception {
            return new RankedResult(rank(encoder, input.query(), input.candidates(), input.candidates().size()));
        }
    }

    public static final class Retrieve extends Operation<RetrievalRequest, RetrievedResult> implements RetrieveText {
        private final E5Encoder encoder;

        public Retrieve(RuntimeBindings bindings, E5Encoder encoder) {
            super(bindings);
            this.encoder = encoder;
        }

        @Override protected RetrievedResult execute(RetrievalRequest input) throws Exception {
            return new RetrievedResult(rank(encoder, input.query(), input.collection(), input.limit()));
        }
    }
}
