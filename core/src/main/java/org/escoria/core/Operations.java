package org.escoria.core;

import java.util.*;

/** Application construction point. Register additional built-in objects here. */
public final class Operations {
    private Operations() {}
    public static List<Operation<?, ?>> create() { return List.of(new FooOperation()); }
}
