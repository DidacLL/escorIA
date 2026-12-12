package org.escoria.core;

/** Small example, replaceable by application Operations. */
public final class FooOperation extends Operation<String, String> {
    @Override public String execute(String input) { return "Foo: " + input; }
}
