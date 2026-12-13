package org.escoria.core;

/** An Operation is an ordinary Java object with an input and an output. */
public abstract class Operation<I, O> {
    public abstract O execute(I input);
}
