package org.escoria.core;

/** An Operation is an ordinary Java object with an input and an output. */
public abstract class Operation<I, O> {
    /** Enable continuation of an unfinished independent Run after a Core restart. */
    public boolean resumable;

    public abstract O execute(I input);
}
