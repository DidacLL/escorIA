package org.escoria.toolkit;

import java.util.concurrent.CompletableFuture;
import java.util.function.BiFunction;
import java.util.concurrent.atomic.AtomicReference;

/** Optional reusable Java functions for Operation authors. */
public final class Toolkit {
    private static final AtomicReference<BiFunction<String, Object, CompletableFuture<Object>>> interaction = new AtomicReference<>();
    private Toolkit() {}

    /** Connect the resident application's interaction facility using an ordinary Java call. */
    public static void configureInteraction(BiFunction<String, Object, CompletableFuture<Object>> handler) {
        interaction.set(handler);
    }

    /** Disconnect the same Core without disturbing a later one. */
    public static void clearInteraction(BiFunction<String, Object, CompletableFuture<Object>> handler) {
        interaction.compareAndSet(handler, null);
    }

    /** Request text asynchronously through active frontends. */
    public static CompletableFuture<String> requestText(String text) {
        var handler = interaction.get();
        if (handler == null) return CompletableFuture.failedFuture(new IllegalStateException("Core interaction is not configured"));
        return handler.apply("text", text).thenApply(String.class::cast);
    }
}
