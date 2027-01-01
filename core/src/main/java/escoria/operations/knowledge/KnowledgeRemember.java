package escoria.operations.knowledge;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Operation;
import escoria.protocol.InputHint;

import java.util.List;
import java.util.function.Consumer;

/**
 * Everyday-assistance Operation that stores or updates a note in a Routine-owned SQLite + FTS5
 * knowledge area under {@code information/knowledge/<area>.db}.
 *
 * <p>Matching an explicit existing title (case-insensitively) within the same area updates that entry
 * in place; otherwise a new indexed note is created. Works with zero local models installed.
 */
@Describe(
    title = "Remember Note",
    category = "Personal Knowledge",
    value = "Saves or updates a searchable note in a local SQLite + FTS5 knowledge area for later recall."
)
public class KnowledgeRemember
        extends Operation<KnowledgeRemember.Input, KnowledgeRemember.Result> {

    @Describe("Note content and optional area, title, provenance, and tags to retain.")
    public record Input(
        @Describe(value = "Optional knowledge area name (defaults to 'personal').", inputHint = InputHint.SHORT_TEXT)
        String area,
        @Describe(value = "Optional title (derived from the first line of content when omitted). An explicit existing title updates the note.", inputHint = InputHint.SHORT_TEXT)
        String title,
        @Describe("Note, fact, snippet, or excerpt to remember.")
        String content,
        @Describe(value = "Optional source or provenance (application, file path, or reference).", inputHint = InputHint.SHORT_TEXT)
        String source,
        @Describe("Optional tags aiding later search and organization.")
        List<String> tags
    ) {
        public Input(String content) {
            this(null, null, content, null, List.of());
        }
    }

    @Describe("Confirmation of the retained note and the total number of entries in that area.")
    public record Result(
        long id,
        String area,
        String title,
        boolean created,
        int totalEntries
    ) {}

    public KnowledgeRemember(Core core) {
        super(core);
    }

    @Override
    protected Result execute(Input input, Consumer<Result> output) {
        if (input == null) {
            throw new IllegalArgumentException("Input is required.");
        }
        String area = KnowledgeStore.normalizeArea(input.area());
        var saved = KnowledgeStore.open(core.getRoot(), area).put(
            input.title(),
            input.content(),
            input.source(),
            input.tags()
        );
        return new Result(saved.id(), area, saved.title(), saved.created(), saved.totalEntries());
    }
}
