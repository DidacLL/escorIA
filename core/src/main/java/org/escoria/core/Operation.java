package org.escoria.core;

/** An ordinary Java object that can also be called directly from other Operations. */
public abstract class Operation<I, O> {
    public abstract O execute(I input);
}
