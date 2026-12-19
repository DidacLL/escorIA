package escoria.routines;

import escoria.core.Core;
import escoria.core.Routine;
import escoria.families.TextExtract;
import escoria.families.TextRank;
import escoria.toolkit.Documents;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

/**
 * Composed Routine that reads a local document directly via {@link Documents} (Developer Toolkit),
 * chunks it, ranks chunks via {@link TextRank#adaptive(Core)}, and extracts an answer span via
 * {@link TextExtract#best(Core)}.
 */
public class DocumentQaRoutine extends Routine<DocumentQaRoutine.Input, DocumentQaRoutine.Result> {

    public record Input(String documentPath, String question, int chunkChars, String cacheName) {}

    public record Result(String answer, String matchedChunk, double rankScore, boolean found) {}

    public DocumentQaRoutine(Core core) {
        super(core);
    }

    @Override
    public Result execute(Input input, Consumer<Result> output) {
        String text;
        try {
            text = Documents.read(Path.of(input.documentPath()));
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }

        List<String> chunks = Documents.chunk(text, input.chunkChars() > 0 ? input.chunkChars() : 800);
        if (chunks.isEmpty()) {
            return new Result("", "", 0.0, false);
        }

        TextRank.Result ranked = core.run(
            TextRank.adaptive(core),
            new TextRank.Input(input.question(), chunks, 1, input.cacheName())
        ).await();

        TextRank.Match bestChunk = ranked.matches().get(0);
        TextExtract.Result extracted = core.run(
            TextExtract.best(core),
            new TextExtract.Input(bestChunk.text(), input.question())
        ).await();

        return new Result(extracted.answer(), bestChunk.text(), bestChunk.score(), extracted.found());
    }
}
