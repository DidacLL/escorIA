package escoria.dashboard;

import escoria.protocol.ApplicationPaths;
import escoria.protocol.FrontendActivation;
import javafx.application.Application;
import javafx.application.Platform;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/** Plain entry point for launching Dashboard from an IDE or a packaged launcher. */
public final class Main {
    private static volatile Function<Boolean, CompletableFuture<Boolean>> activationHandler;
    private static final CompletableFuture<Function<Boolean, CompletableFuture<Boolean>>> startup = new CompletableFuture<>();
    private static boolean activationAvailable;

    private Main() {}

    static void setActivationHandler(Function<Boolean, CompletableFuture<Boolean>> handler) {
        activationHandler = handler;
        if (handler != null) startup.complete(handler);
    }

    static boolean activationAvailable() {
        return activationAvailable;
    }

    public static void main(String[] args) {
        boolean exit = java.util.Arrays.asList(args).contains(ApplicationPaths.EXIT_ARGUMENT);
        FrontendActivation activation;
        try {
            activation = FrontendActivation.open(ApplicationPaths.ROOT.resolve(ApplicationPaths.DASHBOARD_ACTIVATION_DIRECTORY), exit, command -> {
                var handler = activationHandler;
                if (handler != null) return handler.apply(command);
                return startup.copy().orTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
                    .thenCompose(ready -> ready.apply(command));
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
            if (!exit) Application.launch(Dashboard.class, args);
        } catch (java.io.IOException failure) {
            System.err.println("Cannot close Dashboard activation: " + failure.getMessage());
        }
    }
}
