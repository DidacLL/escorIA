package org.escoria.core;

/** Interaction available to code executing in the Core. */
public final class Owner {
    private Owner() {}
    static final ThreadLocal<Interaction> CURRENT = new ThreadLocal<>();
    interface Interaction { String ask(String prompt); }
    public static String ask(String prompt) {
        Interaction interaction = CURRENT.get();
        if (interaction == null) throw new IllegalStateException("No Core execution on this thread");
        return interaction.ask(prompt);
    }
}
