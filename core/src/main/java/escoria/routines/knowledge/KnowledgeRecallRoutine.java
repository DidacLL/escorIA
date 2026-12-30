package escoria.routines.knowledge;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Routine;
import escoria.families.Rank;
import escoria.operations.knowledge.KnowledgeStore;
import escoria.operations.support.LlamaSupport;
import escoria.operations.support.OnnxTextEncoder;
import escoria.routines.ranking.VectorRankRoutine;
import escoria.operations.generation.LocalTextGenerate;
import escoria.operations.support.ModelConfig;
import escoria.protocol.InputHint;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Everyday-assistance Routine that recalls relevant notes from a Routine-owned SQLite + FTS5
 * knowledge area, optionally re-ranks its lexical candidates with dense embeddings and
 * requests a synthesis using {@link LocalTextGenerate} when configured and requested.
 *
 * <p>Operates cleanly with zero models installed (SQLite FTS5 BM25), upgrading
 * automatically to ONNX dense reranking and optional direct {@code llama.cpp} synthesis when local
 * resources are configured.
 */
@Describe(
    title = "Recall Knowledge",
    category = "Personal Knowledge",
    value = "Searches a local knowledge area with FTS5 and optional adaptive reranking and optional local LLM synthesis."
)
public class KnowledgeRecallRoutine
        extends Routine<KnowledgeRecallRoutine.Input, KnowledgeRecallRoutine.Result> {

    private static final Logger logger = Logger.getLogger(KnowledgeRecallRoutine.class.getName());
    private static final int DEFAULT_MAX_RESULTS = 5;
    private static final int MAX_RESULTS_CAP = 50;
    private static final int SYNTHESIS_MAX_TOKENS = 256;

    @Describe("Query and optional area, result limit, and local LLM synthesis toggle.")
    public record Input(
        @Describe(value = "Optional knowledge area name (defaults to 'personal').", inputHint = InputHint.SHORT_TEXT)
        String area,
        @Describe("Question or keywords to search in retained notes.")
        String query,
        @Describe("Optional maximum number of matches to return (defaults to 5).")
        Integer maxResults,
        @Describe("Optional toggle to synthesize a concise answer using a configured local llama.cpp model.")
        Boolean synthesize
    ) {
        public Input(String query) {
            this(null, query, null, Boolean.FALSE);
        }
    }

    public record Match(
        long id,
        String title,
        String content,
        String source,
        List<String> tags,
        double score
    ) {}

    @Describe("Ranked matching notes and optional synthesized answer.")
    public record Result(
        String area,
        String query,
        List<Match> matches,
        String synthesizedAnswer,
        boolean usedLocalLlm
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
        int maxResults = input.maxResults() == null
            ? DEFAULT_MAX_RESULTS
            : Math.clamp(input.maxResults(), 1, MAX_RESULTS_CAP);

        boolean dense = OnnxTextEncoder.isAdaptiveCandidate(core, 2);
        int candidatePoolSize = dense ? Math.max(maxResults * 4, 20) : maxResults;
        List<KnowledgeStore.StoredNote> candidates = KnowledgeStore.searchCandidates(
            core.getRoot(), area, query, candidatePoolSize);
        if (candidates.isEmpty()) {
            return new Result(area, query, List.of(), null, false);
        }

        var matches = new ArrayList<Match>();
        if (!dense) {
            for (var note : candidates) matches.add(toMatch(note, note.score()));
        } else {
            List<String> candidateTexts = candidates.stream()
                .map(KnowledgeRecallRoutine::formatForRanking).toList();
            try {
                Rank.Result ranked = core.run(VectorRankRoutine.class, new Rank.Input(query, candidateTexts, maxResults)).await();
                for (Rank.Match hit : ranked.matches()) {
                    matches.add(toMatch(candidates.get(hit.index()), hit.score()));
                }
            } catch (RuntimeException unavailable) {
                if (Thread.currentThread().isInterrupted()) throw unavailable;
                logger.log(Level.WARNING, "Optional reranking failed; returning FTS matches.", unavailable);
                for (var note : candidates.stream().limit(maxResults).toList()) matches.add(toMatch(note, note.score()));
            }
        }

        String synthesized = null;
        boolean usedLlm = false;
        if (Boolean.TRUE.equals(input.synthesize()) && !matches.isEmpty()) {
            try {
                ModelConfig config = ModelConfig.loadFromRoot(core.getRoot());
                if (LlamaSupport.isAdaptiveCandidate(core, config, 2)) {
                    String instruction = config.get("knowledge.synthesisInstruction",
                        "Answer the user's question concisely using only the notes below.");
                    String prompt = buildSynthesisPrompt(instruction, query, matches);
                    int maxTokens = config.getInt("knowledge.synthesisMaxTokens", SYNTHESIS_MAX_TOKENS);
                    String response = core.run(LocalTextGenerate.class,
                        new LocalTextGenerate.Input(prompt, maxTokens, null, null, null)).await();
                    if (response != null && !response.isBlank()) {
                        synthesized = response.strip();
                        usedLlm = true;
                    }
                }
            } catch (RuntimeException unavailable) {
                if (Thread.currentThread().isInterrupted()) throw unavailable;
                logger.log(Level.WARNING, "Optional llama.cpp synthesis failed; returning ranked matches only.", unavailable);
            }
        }

        return new Result(area, query, List.copyOf(matches), synthesized, usedLlm);
    }

    private static Match toMatch(KnowledgeStore.StoredNote note, double score) {
        return new Match(note.id(), note.title(), note.content(), note.source(), note.tags(), score);
    }

    private static String formatForRanking(KnowledgeStore.StoredNote note) {
        var sb = new StringBuilder();
        sb.append(note.title()).append('\n').append(note.content());
        if (!note.tags().isEmpty()) {
            sb.append("\nTags: ").append(String.join(", ", note.tags()));
        }
        return sb.toString();
    }

    static String buildSynthesisPrompt(String instruction, String query, List<Match> matches) {
        var sb = new StringBuilder();
        sb.append(instruction).append("\n\nNotes:\n");
        int limit = Math.min(matches.size(), 5);
        for (int i = 0; i < limit; i++) {
            Match m = matches.get(i);
            sb.append("[").append(i + 1).append("] ").append(m.title()).append(": ")
              .append(m.content()).append('\n');
        }
        sb.append("\nQuestion: ").append(query).append("\nAnswer:");
        return sb.toString();
    }
}
