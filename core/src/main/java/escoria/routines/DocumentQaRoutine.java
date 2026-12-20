package escoria.routines;

import escoria.core.Core;
import escoria.core.Routine;
import escoria.families.TextExtract;
import escoria.families.TextRank;
import escoria.operations.OnnxQaExtract;
import escoria.toolkit.Documents;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

/** Retrieves a relevant passage from a document and optionally extracts a source span with a QA model. */
public class DocumentQaRoutine extends Routine<DocumentQaRoutine.Input, DocumentQaRoutine.Result> {

    public record Input(String documentPath, String question, int chunkChars) {}

    /** Answer offsets, when present, are relative to the retrieved passage. */
    public record Result(String passage, TextExtract.Result extraction) {}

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
        TextRank.Result ranked = core.run(
            TextRank.fastest(), new TextRank.Input(input.question(), chunks, 1)
        ).await();

        if (ranked.matches().isEmpty() || ranked.matches().getFirst().score() <= 0.0) {
            return new Result("", null);
        }

        String passage = ranked.matches().getFirst().text();
        if (!OnnxQaExtract.isConfigured()) {
            return new Result(passage, null);
        }

        TextExtract.Result answer = core.run(
            OnnxQaExtract.class, new TextExtract.Input(passage, input.question())
        ).await();
        return new Result(passage, answer);
    }
}
