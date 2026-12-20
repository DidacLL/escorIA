package escoria.routines;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.core.Routine;
import escoria.families.TextExtract;
import escoria.families.TextRank;
import escoria.operations.LexicalTextRank;
import escoria.operations.OnnxQaExtract;
import escoria.toolkit.Documents;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Predicate;

/** Retrieves a relevant passage from a document and optionally extracts a source span with a QA model. */
public class DocumentQaRoutine extends Routine<DocumentQaRoutine.Input, DocumentQaRoutine.Result> {

    private static final int DEFAULT_CHUNK_CHARS = 800;

    private final Class<? extends Operation<TextRank.Input, TextRank.Result>> ranker;
    private final Predicate<TextRank.Match> isRelevant;
    private final Class<? extends Operation<TextExtract.Input, TextExtract.Result>> extractor;

    public record Input(String documentPath, String question, int chunkChars) {}

    /**
     * Answer offsets are relative to the retrieved passage. A null extraction means the
     * extraction stage did not run. An extraction with found=false is a model abstention.
     */
    public record Result(String passage, TextExtract.Result extraction) {}

    public DocumentQaRoutine(Core core) {
        // A positive BM25 score means there is at least one query term in the passage.
        this(core, LexicalTextRank.class, match -> match.score() > 0.0, OnnxQaExtract.class);
    }

    /** Supplies each Operation and the relevance rule for the chosen ranker's scores. */
    public DocumentQaRoutine(
        Core core,
        Class<? extends Operation<TextRank.Input, TextRank.Result>> ranker,
        Predicate<TextRank.Match> isRelevant,
        Class<? extends Operation<TextExtract.Input, TextExtract.Result>> extractor
    ) {
        super(core);
        this.ranker = Objects.requireNonNull(ranker);
        this.isRelevant = Objects.requireNonNull(isRelevant);
        this.extractor = Objects.requireNonNull(extractor);
    }

    @Override
    public Result execute(Input input, Consumer<Result> output) {
        String text;
        try {
            text = Documents.read(Path.of(input.documentPath()));
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }

        int chunkChars = input.chunkChars() > 0 ? input.chunkChars() : DEFAULT_CHUNK_CHARS;
        List<String> chunks = Documents.chunk(text, chunkChars);
        TextRank.Result ranked = core.run(
            ranker, new TextRank.Input(input.question(), chunks, 1)
        ).await();

        if (ranked.matches().isEmpty() || !isRelevant.test(ranked.matches().getFirst())) {
            return new Result("", null);
        }

        String passage = ranked.matches().getFirst().text();
        // Retrieval still gives the owner a passage when the default QA model is unavailable.
        if (extractor == OnnxQaExtract.class && !OnnxQaExtract.isConfigured()) {
            return new Result(passage, null);
        }

        TextExtract.Result answer = core.run(
            extractor, new TextExtract.Input(passage, input.question())
        ).await();
        return new Result(passage, answer);
    }
}
