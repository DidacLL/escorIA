package escoria.routines.knowledge;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Routine;
import escoria.protocol.InputHint;

import java.util.List;
import java.util.function.Consumer;

/**
 * Everyday-assistance Routine that stores or updates a note in a Routine-owned SQLite + FTS5
 * knowledge area under {@code information/knowledge/<area>.db}.
 *
 * <p>Matching an existing title (case-insensitively) within the same area updates that entry
 * in place; otherwise a new indexed note is created. Works with zero local models installed.
 */
@Describe(
    title = "Remember Note",
    category = "Personal Knowledge",
    value = "Saves or updates a searchable note in a local SQLite + FTS5 knowledge area for later recall."
)
public class KnowledgeRememberRoutine
        extends Routine<KnowledgeRememberRoutine.Input, KnowledgeRememberRoutine.Result> {

    @Describe("Note content and optional area, title, provenance, and tags to retain.")
    public record Input(
        @Describe(value = "Optional knowledge area name (defaults to 'personal').", inputHint = InputHint.SHORT_TEXT)
        String area,
        @Describe(value = "Optional title (derived from the first line of content when omitted). Updating an existing title replaces its content.", inputHint = InputHint.SHORT_TEXT)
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

    public KnowledgeRememberRoutine(Core core) {
        super(core);
    }

    @Override
    protected Result execute(Input input, Consumer<Result> output) {
        if (input == null) {
            throw new IllegalArgumentException("Input is required.");
        }
        var saved = KnowledgeStore.upsert(
            core.getRoot(),
            input.area(),
            input.title(),
            input.content(),
            input.source(),
            input.tags()
        );
        return new Result(saved.id(), saved.area(), saved.title(), saved.created(), saved.totalEntries());
    }
}
