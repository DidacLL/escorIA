package escoria.protocol;

/**
 * Single component of a Java {@code record} described by {@link TypeDTO}.
 *
 * @param name component name as declared on the record (matches its JSON object property name)
 * @param type recursive description of the component's Java type
 */
public record FieldDTO(
    String name,
    TypeDTO type
) {}
