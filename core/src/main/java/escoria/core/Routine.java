package escoria.core;

/**
 * An {@link Operation} composed of other {@link Operation}s (including other Routines).
 *
 * <p>A Routine can be shipped directly in Java or generated and compiled from owner-authored source
 * by {@link RoutineCompiler}. It inherits {@link #core} from {@link Operation} and invokes
 * constituent Operations through {@code core.run(...)}. Routines are not resumable by default;
 * Routines that opt into checkpoint continuation extend {@link ResumableRoutine}.
 *
 * @param <I> concrete input class
 * @param <O> concrete output class
 */
public abstract class Routine<I, O> extends Operation<I, O> {

    protected Routine(Core core) {
        super(core);
    }
}
