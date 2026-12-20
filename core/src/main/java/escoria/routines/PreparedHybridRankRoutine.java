package escoria.routines;

import ai.onnxruntime.OrtException;
import escoria.core.Core;
import escoria.core.Routine;
import escoria.families.PreparedRank;
import escoria.families.Rank;
import escoria.operations.ranking.LexicalIndexPrepare;
import escoria.operations.ranking.OnnxVectorPrepare;
import escoria.operations.ranking.PreparedLexicalRank;
import escoria.operations.similarity.VectorSimilarity;
import escoria.operations.support.ModelConfig;
import escoria.operations.support.OnnxTextEncoder;
import escoria.toolkit.ComputationalStateStore;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/** Lexical shortlist over retained corpus statistics followed by dense reranking of shortlisted items only. */
public class PreparedHybridRankRoutine extends Routine<PreparedRank.Input, PreparedRank.Result>
        implements PreparedRank {

    private static final Comparator<Rank.Match> BEST_FIRST =
        Comparator.comparingDouble(Rank.Match::score).reversed().thenComparingInt(Rank.Match::index);

    public PreparedHybridRankRoutine(Core core) {
        super(core);
    }

    @Override
    public PreparedRank.Result execute(PreparedRank.Input input, Consumer<PreparedRank.Result> output) {
        Objects.requireNonNull(input, "input");
        try {
            var validated = loadAndValidate(input.collectionName());
            var metadata = validated.vectorArtifact().metadata();
            var state = validated.vectorArtifact().payload();
            int size = state.items().size();
            if (size == 0) {
                return new PreparedRank.Result(List.of());
            }

            int limit = input.topK() <= 0 ? size : Math.min(size, input.topK());
            int shortlistSize = (int) Math.min(size, Math.max(32L, 4L * limit));
            PreparedRank.Result lexical = runLexicalShortlist(core, input.query(), input.collectionName(), shortlistSize);

            float[] queryVector;
            try (var encoder = new OnnxTextEncoder(ModelConfig.load())) {
                if (!metadata.modelId().equals(encoder.modelId())) {
                    throw new IllegalArgumentException("Retained vectors use a different encoder.");
                }
                queryVector = encoder.encode(input.query(), true);
            }
            return rerankShortlist(core, metadata, state, lexical, queryVector, limit);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        } catch (OrtException failure) {
            throw new IllegalStateException("ONNX query encoding failed.", failure);
        }
    }

    /**
     * Offline helper accepting a precomputed query vector without invoking {@link OnnxTextEncoder}.
     * Validates matching {@link LexicalIndexPrepare} and {@link OnnxVectorPrepare} state, shortlists
     * via {@link PreparedLexicalRank}, and scores only the shortlisted indices against stored vectors.
     */
    public static PreparedRank.Result rankWithVector(
        Core core,
        String query,
        float[] queryVector,
        String expectedModelId,
        String collectionName,
        int topK
    ) {
        Objects.requireNonNull(query, "query");
        Objects.requireNonNull(queryVector, "queryVector");
        Objects.requireNonNull(collectionName, "collectionName");
        if (queryVector.length == 0) {
            throw new IllegalArgumentException("Query vector must have positive dimensions.");
        }
        try {
            var validated = loadAndValidate(collectionName);
            var metadata = validated.vectorArtifact().metadata();
            var state = validated.vectorArtifact().payload();
            if (expectedModelId != null && !metadata.modelId().equals(expectedModelId)) {
                throw new IllegalArgumentException("Retained vectors use a different encoder.");
            }
            int size = state.items().size();
            if (size == 0) {
                return new PreparedRank.Result(List.of());
            }
            int limit = topK <= 0 ? size : Math.min(size, topK);
            int shortlistSize = (int) Math.min(size, Math.max(32L, 4L * limit));
            PreparedRank.Result lexical = runLexicalShortlist(core, query, collectionName, shortlistSize);
            return rerankShortlist(core, metadata, state, lexical, queryVector, limit);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private record ValidatedStates(
        LexicalIndexPrepare.Index lexicalIndex,
        ComputationalStateStore.Artifact<OnnxVectorPrepare.Vectors> vectorArtifact
    ) {}

    private static ValidatedStates loadAndValidate(String collectionName) throws IOException {
        var store = new ComputationalStateStore();
        LexicalIndexPrepare.Index lexicalIndex = store.load(
            LexicalIndexPrepare.KIND,
            collectionName,
            LexicalIndexPrepare.METADATA,
            LexicalIndexPrepare.Index.class
        );
        var vectorArtifact = store.read(
            OnnxVectorPrepare.KIND,
            collectionName,
            OnnxVectorPrepare.Vectors.class
        );
        var metadata = vectorArtifact.metadata();
        var state = vectorArtifact.payload();
        if (!OnnxVectorPrepare.FORMAT.equals(metadata.format())
                || metadata.modelId() == null || metadata.modelId().isBlank()
                || metadata.dimensions() == null || metadata.dimensions() <= 0
                || state.role() != OnnxVectorPrepare.Role.PASSAGE
                || state.items() == null || state.vectors() == null
                || state.items().size() != state.vectors().length
                || state.items().stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("Incompatible retained passage vectors.");
        }
        var documents = lexicalIndex.documents();
        if (documents == null || documents.size() != state.items().size()) {
            throw new IllegalArgumentException(
                "Lexical and vector prepared states have mismatched item counts for " + collectionName);
        }
        for (int i = 0; i < documents.size(); i++) {
            var doc = documents.get(i);
            if (doc == null || doc.itemIndex() != i || !Objects.equals(doc.text(), state.items().get(i))) {
                throw new IllegalArgumentException(
                    "Lexical and vector prepared states have mismatched items at index " + i + " for " + collectionName);
            }
        }
        return new ValidatedStates(lexicalIndex, vectorArtifact);
    }

    private static PreparedRank.Result runLexicalShortlist(
        Core core,
        String query,
        String collectionName,
        int shortlistSize
    ) {
        var lexicalInput = new PreparedRank.Input(query, collectionName, shortlistSize);
        if (core != null && core.getRoutineCompiler() != null) {
            return core.run(PreparedLexicalRank.class, lexicalInput).await();
        }
        return new PreparedLexicalRank(core).execute(lexicalInput, ignored -> {});
    }

    private static PreparedRank.Result rerankShortlist(
        Core core,
        ComputationalStateStore.Metadata metadata,
        OnnxVectorPrepare.Vectors state,
        PreparedRank.Result lexical,
        float[] queryVector,
        int limit
    ) {
        if (queryVector.length != metadata.dimensions()) {
            throw new IllegalArgumentException("Incompatible query dimensions.");
        }
        var shortlist = lexical.matches().stream()
            .sorted(Comparator.comparingInt(Rank.Match::index))
            .toList();
        var similarity = new VectorSimilarity(core);
        var scored = new ArrayList<Rank.Match>(shortlist.size());
        for (var match : shortlist) {
            int idx = match.index();
            if (idx < 0 || idx >= state.items().size()) {
                throw new IllegalArgumentException("Shortlisted index out of bounds: " + idx);
            }
            double score = similarity.execute(
                new VectorSimilarity.Input(queryVector, state.vectors()[idx]), ignored -> {}).score();
            scored.add(new Rank.Match(idx, state.items().get(idx), score));
        }
        scored.sort(BEST_FIRST);
        int resultLimit = Math.min(limit, scored.size());
        return new PreparedRank.Result(List.copyOf(scored.subList(0, resultLimit)));
    }
}
