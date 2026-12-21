package escoria.core;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Human-readable metadata for {@link Operation} classes (including Routines), their concrete
 * input/output {@code record} types, and individual record fields.
 *
 * <p>Read via reflection during discovery without instantiating Operations, and surfaced directly
 * in the Dashboard so owners can understand what each Operation does and what each parameter expects.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.TYPE, ElementType.RECORD_COMPONENT})
public @interface Describe {

    /** Concise description of what the Operation does, or what an input/output type or field represents. */
    String value() default "";

    /** Short human-friendly label for an Operation or Routine (falls back to its simple class name). */
    String title() default "";
}
