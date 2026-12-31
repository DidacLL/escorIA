package escoria.routines.knowledge;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Routine;
import escoria.families.Extract;
import escoria.families.Rank;
import escoria.operations.knowledge.KnowledgeStore;
import escoria.toolkit.IndexedTextStore;
import escoria.operations.extraction.OnnxQaExtract;
import escoria.operations.support.OnnxTextEncoder;
import escoria.routines.ranking.VectorRankRoutine;
import escoria.protocol.InputHint;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Everyday-assistance Routine that recalls relevant notes from a Routine-owned SQLite + FTS5
 * knowledge area. Configured embeddings can rerank lexical candidates, and a configured
 * extractive QA model can locate a question's answer directly in the retrieved notes.
 */
@Describe(
    title = "Recall Knowledge",
    category = "Personal Knowledge",
    value = "Searches a local knowledge area, optionally reranks candidates and extracts a source-grounded answer."
)
public class KnowledgeRecallRoutine
        extends Routine<KnowledgeRecallRoutine.Input, KnowledgeRecallRoutine.Result> {

    private static final Logger logger = Logger.getLogger(KnowledgeRecallRoutine.class.getName());
    private static final int DEFAULT_MAX_RESULTS = 5;

    @Describe("Query, optional area and result limit, and whether to extract an answer.")
    public record Input(
        @Describe(value = "Optional knowledge area name (defaults to 'personal').", inputHint = InputHint.SHORT_TEXT)
        String area,
        @Describe("Question or keywords to search in retained notes.")
        String query,
        @Describe("Optional maximum number of matches to return (defaults to 5).")
        Integer maxResults,
        @Describe("Extract an answer from matching notes when a compatible QA model is available.")
        Boolean extractAnswer
    ) {
        public Input(String query) {
            this(null, query, null, Boolean.FALSE);
        }
    }

    public enum RankingMethod { FTS5_BM25, EMBEDDING_COSINE }

    public record Match(
        long id,
        String title,
        String content,
        String source,
        List<String> tags,
        @Describe("Method-specific relevance score; higher means more relevant.") double score,
        RankingMethod rankingMethod,
        String excerpt
    ) {}

    @Describe("An answer extracted from a matching note, with exact source offsets and QA score.")
    public record Answer(long noteId, String text, int start, int end, double score) {}

    @Describe("Ranked matching notes and optional extractive answer.")
    public record Result(
        String area,
        String query,
        List<Match> matches,
        Answer answer
    ) {}

    public KnowledgeRecallRoutine(Core core) {
        super(core);
    }

    @Override
    protected Result execute(Input input, Consumer<Result> output) {
        if (input == null || input.query() == null || input.query().isBlank()) {
            throw new IllegalArgumentException("Query must not be blank.");
        }
        String area = KnowledgeStore.normalizeArea(input.area());
        String query = input.query().strip();
        int maxResults = input.maxResults() == null ? DEFAULT_MAX_RESULTS : input.maxResults();
        if (maxResults <= 0) throw new IllegalArgumentException("Maximum results must be positive.");

        boolean dense = OnnxTextEncoder.isAdaptiveCandidate(core, 2);
        int candidatePoolSize = dense ? (int) Math.min(Integer.MAX_VALUE, Math.max(maxResults * 4L, 20L)) : maxResults;
        List<IndexedTextStore.Entry> candidates = KnowledgeStore.open(core.getRoot(), area)
            .search(query, candidatePoolSize);
        if (candidates.isEmpty()) {
            return new Result(area, query, List.of(), null);
        }

        var matches = new ArrayList<Match>();
        if (!dense || candidates.size() == 1) {
            for (var note : candidates) matches.add(toMatch(note, note.score(), RankingMethod.FTS5_BM25));
        } else {
            List<String> candidateTexts = candidates.stream()
                .map(KnowledgeRecallRoutine::formatForRanking).toList();
            try {
                Rank.Result ranked = core.run(VectorRankRoutine.class, new Rank.Input(query, candidateTexts, maxResults)).await();
                for (Rank.Match hit : ranked.matches()) {
                    matches.add(toMatch(candidates.get(hit.index()), hit.score(), RankingMethod.EMBEDDING_COSINE));
                }
            } catch (RuntimeException unavailable) {
                if (Thread.currentThread().isInterrupted()) throw unavailable;
                logger.log(Level.WARNING, "Optional reranking failed; returning FTS matches.", unavailable);
                for (var note : candidates.stream().limit(maxResults).toList()) matches.add(toMatch(note, note.score(), RankingMethod.FTS5_BM25));
            }
        }

        Answer answer = Boolean.TRUE.equals(input.extractAnswer()) && !matches.isEmpty()
            ? extractAnswer(query, matches) : null;
        return new Result(area, query, List.copyOf(matches), answer);
    }

    private Answer extractAnswer(String question, List<Match> matches) {
        if (!OnnxQaExtract.isAdaptiveCandidate(core)) return null;
        var target = new Extract.ExtractionTarget(null, question, null);
        Answer best = null;
        // Reuse the configured QA model across the notes in this execution.
        try (var extractor = new OnnxQaExtract(core)) {
            for (Match match : matches) {
                Extract.Result span = core.run(extractor, new Extract.Input(match.content(), target)).await();
                if (span.found() && (best == null || span.score() > best.score())) {
                    best = new Answer(match.id(), span.value(), span.start(), span.end(), span.score());
                }
            }
        } catch (RuntimeException | LinkageError unavailable) {
            if (Thread.currentThread().isInterrupted()) throw unavailable;
            logger.log(Level.WARNING, "Optional extractive QA failed; returning ranked matches.", unavailable);
        }
        return best;
    }

    private static Match toMatch(IndexedTextStore.Entry note, double score, RankingMethod method) {
        return new Match(note.id(), note.title(), note.content(), note.source(), note.tags(), score, method, note.excerpt());
    }

    private static String formatForRanking(IndexedTextStore.Entry note) {
        var sb = new StringBuilder();
        sb.append(note.title()).append('\n').append(note.content());
        if (!note.tags().isEmpty()) {
            sb.append("\nTags: ").append(String.join(", ", note.tags()));
        }
        return sb.toString();
    }

}
