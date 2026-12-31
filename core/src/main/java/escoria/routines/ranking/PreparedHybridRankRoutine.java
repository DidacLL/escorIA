package escoria.routines.ranking;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Routine;
import escoria.families.PreparedRank;
import escoria.families.Rank;
import escoria.operations.encoding.OnnxTextEncode;
import escoria.operations.ranking.LexicalIndexPrepare;
import escoria.operations.ranking.OnnxVectorPrepare;
import escoria.operations.ranking.PreparedLexicalRank;
import escoria.operations.similarity.VectorScoreMatrix;
import escoria.toolkit.ComputationalStateStore;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/** Lexical shortlist over retained corpus statistics followed by dense reranking of shortlisted items only. */
@Describe(title = "Prepared Hybrid Rank", advanced = true, value = "Shortlists a saved collection with keyword search, then re-orders the shortlist by meaning.")
public class PreparedHybridRankRoutine extends Routine<PreparedRank.Input, PreparedRank.Result>
        implements PreparedRank, AutoCloseable {

    private static final Comparator<Rank.Match> BEST_FIRST =
        Comparator.comparingDouble(Rank.Match::score).reversed().thenComparingInt(Rank.Match::index);

    private final OnnxTextEncode encoder;
    private final boolean createdInternally;

    public PreparedHybridRankRoutine(Core core) {
        super(core);
        this.encoder = new OnnxTextEncode(core);
        this.createdInternally = true;
    }

    public PreparedHybridRankRoutine(Core core, OnnxTextEncode encoder) {
        super(core);
        this.encoder = Objects.requireNonNull(encoder, "encoder");
        this.createdInternally = false;
    }

    @Override
    protected PreparedRank.Result execute(PreparedRank.Input input, Consumer<PreparedRank.Result> output) {
        Objects.requireNonNull(input, "input");
        try {
            var validated = loadAndValidate(core, input.collectionName());
            var metadata = validated.vectorArtifact().metadata();
            var state = validated.vectorArtifact().payload();
            int size = state.items().size();
            if (size == 0) {
                return new PreparedRank.Result(List.of());
            }

            // Stage 1: shortlist top candidates cheaply using the retained BM25 lexical index.
            int limit = input.topK() <= 0 ? size : Math.min(size, input.topK());
            int shortlistSize = (int) Math.min(size, Math.max(32L, 4L * limit));
            PreparedRank.Result lexical = core.run(
                new PreparedLexicalRank(core, input.collectionName(), validated.lexicalIndex()),
                new PreparedRank.Input(input.query(), input.collectionName(), shortlistSize)
            ).await();

            // Stage 2: encode only the query and rerank the shortlisted indices against stored vectors.
            OnnxTextEncode.Result encoded = core.run(
                encoder, new OnnxTextEncode.Input(List.of(input.query()), OnnxVectorPrepare.Role.QUERY)
            ).await();
            if (!metadata.modelId().equals(encoded.modelId())) {
                throw new IllegalArgumentException("Retained vectors use a different encoder.");
            }
            return rerankShortlist(core, metadata, state, lexical, encoded.vectors()[0], limit);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    /**
     * Offline helper accepting a precomputed query vector without invoking {@link OnnxTextEncode}.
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
        Objects.requireNonNull(core, "core");
        Objects.requireNonNull(query, "query");
        Objects.requireNonNull(queryVector, "queryVector");
        Objects.requireNonNull(collectionName, "collectionName");
        if (queryVector.length == 0) {
            throw new IllegalArgumentException("Query vector must have positive dimensions.");
        }
        try {
            var validated = loadAndValidate(core, collectionName);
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
            PreparedRank.Result lexical = core.run(
                new PreparedLexicalRank(core, collectionName, validated.lexicalIndex()),
                new PreparedRank.Input(query, collectionName, shortlistSize)
            ).await();
            return rerankShortlist(core, metadata, state, lexical, queryVector, limit);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private record ValidatedStates(
        LexicalIndexPrepare.Index lexicalIndex,
        ComputationalStateStore.Artifact<OnnxVectorPrepare.Vectors> vectorArtifact
    ) {}

    private static ValidatedStates loadAndValidate(Core core, String collectionName) throws IOException {
        var store = ComputationalStateStore.forApplicationRoot(core.getRoot());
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
        if (shortlist.isEmpty()) {
            return new PreparedRank.Result(List.of());
        }
        var shortlistVectors = new float[shortlist.size()][];
        for (int i = 0; i < shortlist.size(); i++) {
            int idx = shortlist.get(i).index();
            if (idx < 0 || idx >= state.items().size()) {
                throw new IllegalArgumentException("Shortlisted index out of bounds: " + idx);
            }
            shortlistVectors[i] = state.vectors()[idx];
        }
        VectorScoreMatrix.Result matrix = core.run(
            VectorScoreMatrix.class,
            new VectorScoreMatrix.Input(new float[][] { queryVector }, shortlistVectors)
        ).await();
        double[] row = matrix.scores()[0];

        var scored = new ArrayList<Rank.Match>(shortlist.size());
        for (int i = 0; i < shortlist.size(); i++) {
            int idx = shortlist.get(i).index();
            scored.add(new Rank.Match(idx, state.items().get(idx), row[i]));
        }
        scored.sort(BEST_FIRST);
        int resultLimit = Math.min(limit, scored.size());
        return new PreparedRank.Result(List.copyOf(scored.subList(0, resultLimit)));
    }

    @Override
    public void close() {
        if (createdInternally) {
            encoder.close();
        }
    }
}
