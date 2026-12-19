package escoria.core;

import java.util.function.Consumer;

/**
 * Contract interface for an Operation family — interchangeable Operation classes solving the same
 * task with the same concrete input and output classes (e.g. different algorithms or models).
 *
 * <p>Families can also expose static selection methods (such as {@code best()}, {@code fastest()},
 * {@code adaptive()}) returning an {@link Operation} instance.
 *
 * <p>Declaring {@link #execute} here does not override anything at runtime; because a Java interface
 * cannot extend {@link Operation}, this signature makes {@code javac} enforce at compile time that
 * every implementing Operation actually matches the family's {@code <I, O>} types.
 *
 * @param <I> concrete input class shared by the family
 * @param <O> concrete output class shared by the family
 */
public interface Family<I, O> {

    O execute(I input, Consumer<O> output);
}
