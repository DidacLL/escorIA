package escoria.core;

import java.util.function.Consumer;

/**
 * Base class for every executable unit of functionality in escorIA.
 *
 * <p>Atomic Operations extend {@code Operation<I, O>} directly; composed Operations extend
 * {@link Routine} (or {@link ResumableRoutine} when opting into checkpoint continuation).
 * Every Operation receives {@link Core} so it can access Core facilities such as
 * {@link Core#getDatabase()}.
 *
 * <p>An Operation holds only its computation and any computational resources it keeps loaded
 * (such as a model or index). Per-execution data (input, outputs, timestamps, thread) belongs
 * to {@link Run}, never to the Operation instance.
 *
 * <p>Contract rules:
 * <ul>
 *   <li>{@code I} and {@code O} must be concrete Java classes (primitive wrappers, {@code String},
 *       arrays, {@code Void}, or plain {@code record}s grouping simple values) — never top-level
 *       parameterized types like {@code List<String>}.</li>
 *   <li>Concrete subclasses intended for class-based invocation or recovery must provide a public
 *       constructor accepting {@link Core}.</li>
 * </ul>
 *
 * @param <I> concrete input class
 * @param <O> concrete output class (used for both intermediate outputs and the final return value)
 */
public abstract class Operation<I, O> {

    /** Resident Core instance, used to invoke constituent Operations or access application data. */
    protected final Core core;

    protected Operation(Core core) {
        this.core = core;
    }

    /** Short human-readable title from {@link Describe}, falling back to the simple class name. */
    public String getTitle() {
        return titleOf(getClass());
    }

    /** Human-readable description from {@link Describe}, or {@code ""} when unspecified. */
    public String getDescription() {
        return descriptionOf(getClass());
    }

    /** Resolves the display title of an Operation class without instantiating it. */
    public static String titleOf(Class<?> type) {
        Describe meta = type.getAnnotation(Describe.class);
        if (meta != null && !meta.title().isBlank()) {
            return meta.title().strip();
        }
        return type.getSimpleName();
    }

    /** Resolves the description of an Operation, record type, or record component without instantiating it. */
    public static String descriptionOf(java.lang.reflect.AnnotatedElement element) {
        Describe meta = element.getAnnotation(Describe.class);
        return meta == null ? "" : meta.value().strip();
    }

    /** Resolves the optional UI category of an Operation class without instantiating it. */
    public static String categoryOf(Class<?> type) {
        Describe meta = type.getAnnotation(Describe.class);
        return meta == null ? "" : meta.category().strip();
    }

    /** Returns {@code true} when an Operation is marked as an advanced/internal building block. */
    public static boolean isAdvanced(Class<?> type) {
        Describe meta = type.getAnnotation(Describe.class);
        return meta != null && meta.advanced();
    }

    /**
     * Runs this Operation on {@code input}. Invoked exclusively by {@link Run} inside
     * {@code escoria.core}; Operations and Routines invoke other Operations via {@link Core#run}.
     *
     * @param input  ordinary Java input value (may be {@code null}, e.g. for {@code Void})
     * @param output callback for publishing intermediate outputs during execution; ignore if unused
     * @return the final output value
     */
    protected abstract O execute(I input, Consumer<O> output);
}
