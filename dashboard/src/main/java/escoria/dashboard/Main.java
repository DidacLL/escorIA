package escoria.dashboard;

import escoria.protocol.ApplicationPaths;
import escoria.protocol.FrontendActivation;
import escoria.protocol.FrontendActivation.Command;
import javafx.application.Application;
import javafx.application.Platform;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/** Plain entry point for launching Dashboard from an IDE or a packaged launcher. */
public final class Main {
    private static volatile Function<Command, CompletableFuture<Boolean>> activationHandler;
    private static volatile boolean stopped;
    private static final CompletableFuture<Function<Command, CompletableFuture<Boolean>>> startup = new CompletableFuture<>();
    private static boolean activationAvailable;

    private Main() {}

    static void setActivationHandler(Function<Command, CompletableFuture<Boolean>> handler) {
        activationHandler = handler;
        if (handler != null) {
            stopped = false;
            startup.complete(handler);
        } else {
            stopped = true;
        }
    }

    static boolean activationAvailable() {
        return activationAvailable;
    }

    public static void main(String[] args) {
        var arguments = java.util.Arrays.asList(args);
        Command command = arguments.contains(ApplicationPaths.EXIT_ARGUMENT) ? Command.EXIT
            : arguments.contains(ApplicationPaths.SETUP_ARGUMENT) ? Command.SETUP : Command.OPEN;
        FrontendActivation activation;
        try {
            activation = FrontendActivation.open(ApplicationPaths.ROOT.resolve(ApplicationPaths.DASHBOARD_ACTIVATION_DIRECTORY), command, requested -> {
                if (stopped) return CompletableFuture.completedFuture(false);
                var handler = activationHandler;
                if (handler != null) return handler.apply(requested);
                return startup.copy().orTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
                    .thenCompose(ready -> stopped ? CompletableFuture.completedFuture(false) : ready.apply(requested));
            }, () -> Platform.runLater(Platform::exit));
            if (activation == null) return;
            activationAvailable = true;
        } catch (UnsupportedOperationException failure) {
            activation = null;
        } catch (java.io.IOException | InterruptedException failure) {
            System.err.println("Cannot activate Dashboard: " + failure.getMessage());
            System.exit(1);
            return;
        }

        try (var endpoint = activation) {
            if (command != Command.EXIT) Application.launch(Dashboard.class, args);
        } catch (java.io.IOException failure) {
            System.err.println("Cannot close Dashboard activation: " + failure.getMessage());
        }
    }
}
