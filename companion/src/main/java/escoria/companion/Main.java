package escoria.companion;

import escoria.protocol.ApplicationPaths;
import escoria.protocol.FrontendActivation;
import javafx.application.Application;
import javafx.application.Platform;

import java.io.IOException;
import java.util.Arrays;
import java.util.concurrent.CompletableFuture;

/** Single-instance installed Companion entry point, independent of Dashboard and Core. */
public final class Main {
    private static volatile Runnable openAction;
    private static volatile boolean stopped;
    private static final CompletableFuture<Runnable> startup = new CompletableFuture<>();

    private Main() {}

    static void setOpenAction(Runnable open) {
        openAction = open;
        if (open != null) {
            stopped = false;
            startup.complete(open);
        } else {
            stopped = true;
        }
    }

    public static void main(String[] args) {
        boolean exit = Arrays.asList(args).contains(ApplicationPaths.EXIT_ARGUMENT);
        FrontendActivation activation;
        try {
            activation = FrontendActivation.open(ApplicationPaths.ROOT.resolve(ApplicationPaths.COMPANION_ACTIVATION_DIRECTORY), exit,
                requestExit -> {
                    if (stopped) return CompletableFuture.completedFuture(false);
                    Runnable current = openAction;
                    if (current != null) {
                        if (!requestExit) Platform.runLater(current);
                        return CompletableFuture.completedFuture(true);
                    }
                    return startup.copy().orTimeout(10, java.util.concurrent.TimeUnit.SECONDS).thenApply(open -> {
                        if (stopped) return false;
                        if (!requestExit) Platform.runLater(open);
                        return true;
                    });
                },
                () -> Platform.runLater(Platform::exit));
            if (activation == null) return;
        } catch (UnsupportedOperationException unsupported) {
            activation = null;
        } catch (IOException | InterruptedException failure) {
            System.err.println("Cannot activate Companion: " + failure.getMessage());
            System.exit(1);
            return;
        }
        try (var endpoint = activation) {
            if (!exit) Application.launch(Companion.class, args);
        } catch (IOException failure) {
            System.err.println("Cannot close Companion activation: " + failure.getMessage());
            System.exit(1);
        } finally {
            stopped = true;
            openAction = null;
            startup.completeExceptionally(new IllegalStateException("Companion closed before opening"));
        }
    }
}
