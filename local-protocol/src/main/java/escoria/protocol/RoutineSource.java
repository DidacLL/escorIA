package escoria.protocol;

import java.beans.ConstructorProperties;
import java.util.List;

/**
 * Editable source of an owner-authored Routine, shared by the editor, protocol, database and compiler.
 *
 * <p>Stored directly as entered (including comments and formatting) independently of compilation
 * success, so broken edits remain reopenable and fixable. Type names and imports are plain text
 * form entries rather than runtime reflection objects.
 *
 * @param className        fully qualified or simple class name of the Routine
 * @param title            optional short human-friendly display title
 * @param description      optional human-readable explanation of what the Routine does
 * @param family           optional {@code Family} interface name; when set, supplies the I/O types
 * @param inputType        concrete input class name (used when {@code family} and {@code inputFields} are empty)
 * @param outputType       concrete output class name (used when {@code family} is empty)
 * @param resumable        whether to generate a {@code ResumableRoutine} supporting top-level {@code checkpoint(...)}
 * @param imports          explicit Java class imports selected or entered by the author (e.g. Operations, records, JDK classes)
 * @param sharedOperations optional shared Operation declarations (one {@code <Type> <name>} per line)
 * @param body             raw Java statements for the {@code execute} method body
 * @param inputFields      optional compound input record fields (one {@code <Type> <name>} per line); when non-empty
 *                         and {@code family} is empty, the compiler generates an inner {@code public record Input(...)}
 */
public record RoutineSource(
    String className,
    String title,
    String description,
    String family,
    String inputType,
    String outputType,
    boolean resumable,
    List<String> imports,
    List<String> sharedOperations,
    String body,
    List<String> inputFields
) {
    @ConstructorProperties({
        "className", "title", "description", "family", "inputType", "outputType",
        "resumable", "imports", "sharedOperations", "body", "inputFields"
    })
    public RoutineSource {
        title = title == null ? "" : title;
        description = description == null ? "" : description;
        imports = imports == null ? List.of() : List.copyOf(imports);
        sharedOperations = sharedOperations == null ? List.of() : List.copyOf(sharedOperations);
        inputFields = inputFields == null ? List.of() : List.copyOf(inputFields);
    }

    /** Convenience constructor for single-type or Family-based Routines without generated compound input fields. */
    public RoutineSource(
        String className,
        String title,
        String description,
        String family,
        String inputType,
        String outputType,
        boolean resumable,
        List<String> imports,
        List<String> sharedOperations,
        String body
    ) {
        this(
            className, title, description, family, inputType, outputType,
            resumable, imports, sharedOperations, body, List.of()
        );
    }
}
