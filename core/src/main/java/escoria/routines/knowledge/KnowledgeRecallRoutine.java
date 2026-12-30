package escoria.routines.knowledge;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Routine;
import escoria.families.Rank;
import escoria.operations.support.LlamaSupport;
import escoria.operations.support.ModelConfig;
import escoria.protocol.InputHint;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Everyday-assistance Routine that recalls relevant notes from a Routine-owned SQLite + FTS5
 * knowledge area, re-ranks candidates using {@link Rank#adaptive(Core)}, and optionally
 * synthesizes a grounded answer via {@link LlamaSupport} when configured and requested.
 *
 * <p>Operates cleanly with zero models installed (SQLite FTS5 + {@code LexicalRank}), upgrading
 * automatically to hybrid ONNX ranking and optional direct {@code llama.cpp} synthesis when local
 * resources are configured.
 */
@Describe(
    title = "Recall Knowledge",
    category = "Personal Knowledge",
    value = "Searches a local knowledge area with FTS5 + adaptive ranking and optional local LLM synthesis."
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

        int candidatePoolSize = Math.max(maxResults * 4, 20);
        List<KnowledgeStore.StoredNote> candidates = KnowledgeStore.searchCandidates(
            core.getRoot(), area, query, candidatePoolSize);
        if (candidates.isEmpty()) {
            return new Result(area, query, List.of(), null, false);
        }

        List<String> candidateTexts = candidates.stream()
            .map(KnowledgeRecallRoutine::formatForRanking)
            .toList();

        Rank.Result ranked = core.run(
            Rank.adaptive(core),
            new Rank.Input(query, candidateTexts, maxResults)
        ).await();

        var matches = new ArrayList<Match>(ranked.matches().size());
        for (Rank.Match hit : ranked.matches()) {
            if (hit.index() < 0 || hit.index() >= candidates.size()) {
                continue;
            }
            KnowledgeStore.StoredNote note = candidates.get(hit.index());
            matches.add(new Match(
                note.id(), note.title(), note.content(), note.source(), note.tags(), hit.score()));
        }

        String synthesized = null;
        boolean usedLlm = false;
        if (Boolean.TRUE.equals(input.synthesize()) && !matches.isEmpty()) {
            ModelConfig config = ModelConfig.loadFromRoot(core.getRoot());
            if (LlamaSupport.isAdaptiveCandidate(core, config, 2)) {
                try {
                    String prompt = buildSynthesisPrompt(query, matches);
                    var response = LlamaSupport.generate(config, LlamaSupport.Request.of(prompt, SYNTHESIS_MAX_TOKENS));
                    if (response.text() != null && !response.text().isBlank()) {
                        synthesized = response.text().strip();
                        usedLlm = true;
                    }
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                } catch (IOException | RuntimeException unavailable) {
                    logger.log(Level.WARNING, "Optional llama.cpp synthesis failed; returning ranked matches only.", unavailable);
                }
            }
        }

        return new Result(area, query, List.copyOf(matches), synthesized, usedLlm);
    }

    private static String formatForRanking(KnowledgeStore.StoredNote note) {
        var sb = new StringBuilder();
        sb.append(note.title()).append('\n').append(note.content());
        if (!note.tags().isEmpty()) {
            sb.append("\nTags: ").append(String.join(", ", note.tags()));
        }
        return sb.toString();
    }

    static String buildSynthesisPrompt(String query, List<Match> matches) {
        var sb = new StringBuilder();
        sb.append("Answer the user's question concisely using only the notes below.\n\nNotes:\n");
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
