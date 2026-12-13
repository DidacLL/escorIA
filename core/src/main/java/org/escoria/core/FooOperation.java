package org.escoria.core;

import java.util.logging.Logger;

/** A small example used to exercise the application. */
public final class FooOperation extends Operation<String, String> {
    private static final Logger LOG = Logger.getLogger(FooOperation.class.getName());

    @Override public String execute(String input) {
        LOG.info("Foo executed");
        return "Hello " + input;
    }
}
