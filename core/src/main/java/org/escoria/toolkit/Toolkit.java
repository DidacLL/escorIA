package org.escoria.toolkit;

import org.escoria.protocol.CoreClient;

import java.util.concurrent.CompletableFuture;

/** Optional reusable Java functions for Operation authors. */
public final class Toolkit {
    private Toolkit() {}

    /**
     * Request text asynchronously through the active local frontends.
     * Other interaction methods can use Java, OS facilities or libraries directly.
     */
    public static CompletableFuture<String> requestText(String text) {
        String port = System.getProperty("escoria.port");
        if (port == null) {
            return CompletableFuture.failedFuture(new IllegalStateException("Local communication port is not configured"));
        }
        return new CoreClient(Integer.parseInt(port)).request("text", text).thenApply(String.class::cast);
    }
}
