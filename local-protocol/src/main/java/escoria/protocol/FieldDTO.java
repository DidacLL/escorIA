package escoria.protocol;

/**
 * Single component of a Java {@code record} described by {@link TypeDTO}.
 *
 * @param name        component name as declared on the record (matches its JSON object property name)
 * @param description human-readable explanation of what this parameter or output field represents
 * @param type        recursive description of the component's Java type
 * @param inputHint   optional semantic information supplied by the actual declaration
 */
public record FieldDTO(
    String name,
    String description,
    TypeDTO type,
    InputHint inputHint
) {
    public FieldDTO {
        inputHint = inputHint == null ? InputHint.NONE : inputHint;
    }

    public FieldDTO(String name, String description, TypeDTO type) {
        this(name, description, type, InputHint.NONE);
    }
}
