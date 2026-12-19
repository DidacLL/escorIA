package escoria.protocol;

import java.util.List;

/**
 * Editable source of an owner-authored Routine, shared by the editor, protocol, database and compiler.
 *
 * <p>Stored directly as entered (including comments and formatting) independently of compilation
 * success, so broken edits remain reopenable and fixable. Type names and imports are plain text
 * form entries rather than runtime reflection objects.
 *
 * @param className  fully qualified or simple class name of the Routine
 * @param family     optional {@code Family} interface name; when set, supplies the I/O types
 * @param inputType  concrete input class name (used when {@code family} is empty)
 * @param outputType concrete output class name (used when {@code family} is empty)
 * @param resumable  whether to generate a {@code ResumableOperation} supporting top-level {@code checkpoint(...)}
 * @param imports    explicit Java class imports selected or entered by the author (e.g. Operations, records, JDK classes)
 * @param body       raw Java statements for the {@code execute} method body
 */
public record RoutineSource(
    String className,
    String family,
    String inputType,
    String outputType,
    boolean resumable,
    List<String> imports,
    String body
) {}
