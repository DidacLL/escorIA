package escoria.protocol;

import java.util.List;

/**
 * Reflection-derived structure of a Java type used in Operation input and output contracts.
 *
 * <p>Interpreted recursively by frontends without loading Operation classes or defining a schema
 * language:
 * <ul>
 *   <li>{@code fields != null}: Java {@code record} (ordered by declaration); submit as a JSON object.</li>
 *   <li>{@code elementType != null}: Java array or {@code Collection} field inside a record; submit as a JSON array.</li>
 *   <li>{@code enumValues != null}: Java {@code enum} constant names ({@link Enum#name()}); submit as a JSON string.</li>
 *   <li>All three {@code null}: leaf scalar or value type identified by {@code name}.</li>
 * </ul>
 *
 * @param name        canonical Java type name (or generic type name for parameterized record fields)
 * @param description human-readable explanation of this type, or {@code ""} when unspecified
 * @param elementType component/element type for arrays and {@code Collection} fields, otherwise {@code null}
 * @param fields      declared record components in order for Java {@code record}s, otherwise {@code null}
 * @param enumValues  declared enum constant names in order for Java {@code enum}s, otherwise {@code null}
 */
public record TypeDTO(
    String name,
    String description,
    TypeDTO elementType,
    List<FieldDTO> fields,
    List<String> enumValues
) {}
