package escoria.dashboard;

import escoria.protocol.ApplicationPaths;
import escoria.protocol.FrontendActivation;
import escoria.protocol.FrontendActivation.Command;
import escoria.protocol.FrontendActivation.Request;
import javafx.application.Application;
import javafx.application.Platform;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/** Plain entry point for launching Dashboard from an IDE or a packaged launcher. */
public final class Main {
    private static volatile Function<Request, CompletableFuture<Boolean>> activationHandler;
    private static volatile boolean stopped;
    private static final CompletableFuture<Function<Request, CompletableFuture<Boolean>>> startup = new CompletableFuture<>();
    private static boolean activationAvailable;

    private Main() {}

    static void setActivationHandler(Function<Request, CompletableFuture<Boolean>> handler) {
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

    static Request activationRequest(java.util.List<String> arguments) {
        if (arguments.contains(ApplicationPaths.EXIT_ARGUMENT)) return new Request(Command.EXIT, null);
        if (arguments.contains(ApplicationPaths.SETUP_ARGUMENT)) return new Request(Command.SETUP, null);
        int operation = arguments.indexOf(ApplicationPaths.OPERATION_ARGUMENT);
        if (operation < 0) return new Request(Command.OPEN, null);
        if (operation + 1 >= arguments.size()) throw new IllegalArgumentException("Missing Operation class name.");
        return new Request(Command.SHOW_OPERATION, arguments.get(operation + 1));
    }

    public static void main(String[] args) {
        Request command = activationRequest(java.util.Arrays.asList(args));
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
            if (command.command() != Command.EXIT) Application.launch(Dashboard.class, args);
        } catch (java.io.IOException failure) {
            System.err.println("Cannot close Dashboard activation: " + failure.getMessage());
        }
    }
}
