import com.fasterxml.jackson.databind.JsonNode;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.TextArea;
import javafx.scene.image.Image;
import javafx.stage.Stage;
import witness.protocol.Wire;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;

import static witness.protocol.Wire.*;

public final class InstalledDashboard {
    private static final Path DATA = Wire.data();
    private static final Path DESCRIPTOR = DATA.resolve("core.json");
    private static Throwable failure;

    public static void main(String[] args) {
        Application.launch(Window.class, args);
        if (failure != null) {
            failure.printStackTrace();
            System.exit(1);
        }
    }

    public static final class Window extends Application {
        @Override
        public void start(Stage stage) {
            var display = new TextArea("Installed packaging witness");
            stage.setScene(new Scene(display, 490, 180));
            stage.setTitle("escorIA installation witness");
            stage.show();
            System.out.println("JAVAFX WINDOW SHOWN version=" + System.getProperty("javafx.runtime.version"));
            Thread.ofPlatform().start(() -> {
                try {
                    exercise(getParameters().getRaw().getFirst(), display);
                } catch (Throwable problem) {
                    failure = problem;
                } finally {
                    Platform.runLater(Platform::exit);
                }
            });
        }
    }

    private static int connect(boolean launch) throws Exception {
        Path dashboard = Path.of(ProcessHandle.current().info().command().orElseThrow());
        check(Path.of(System.getProperty("java.home")).startsWith(dashboard.getParent()), "linked dashboard runtime");
        for (int attempt = 0; attempt < 120; attempt++) {
            try {
                int port = JSON.readTree(DESCRIPTOR.toFile()).required("port").asInt();
                result(request(port, "operation.list", Map.of()));
                return port;
            } catch (java.io.IOException unavailable) {
                if (attempt == 0 && launch) {
                    new ProcessBuilder(dashboard.resolveSibling("WitnessCore.exe").toString())
                            .redirectOutput(ProcessBuilder.Redirect.appendTo(DATA.resolve("core.out").toFile()))
                            .redirectError(ProcessBuilder.Redirect.appendTo(DATA.resolve("core.err").toFile()))
                            .start();
                }
                Thread.sleep(100);
            }
        }
        throw new AssertionError("installed core never became reachable");
    }

    private static void exercise(String phase, TextArea display) throws Exception {
        int port = connect(!phase.equals("reattach"));
        JsonNode status = result(request(port, "operation.list", Map.of()));
        var fixture = DATA.resolve("fixture.bin").toString();
        switch (phase) {
            case "first" -> {
                check(status.required("routineLoaded").asBoolean(), "Routine installed");
                String id = invoke(port, "routine", Map.of("path", fixture.replace('\\', '/'), "suffix", "!"));
                JSON.writeValue(DATA.resolve("first.json").toFile(),
                        Map.of("executionId", id, "pid", status.required("pid").asLong()));
                System.out.println("INVOKED " + id + " pid=" + status.required("pid"));
                return;
            }
            case "reattach" -> {
                var before = JSON.readTree(DATA.resolve("first.json").toFile());
                check(before.required("pid").asLong() == status.required("pid").asLong(), "same core PID");
                JsonNode rows = awaitResult(port, before.required("executionId").asText(), "routine");
                check(rows.size() == 4, "root and nested entry/exit");
                var start = rows.get(0);
                var nested = rows.get(1);
                var nestedResult = rows.get(2);
                var exit = rows.get(3);
                check(start.required("value").required("path").asText().equals(fixture), "actual Java Path logged");
                check(nested.required("value").asText().equals(fixture), "actual nested Path logged");
                check(nested.required("parentCallId").equals(start.required("callId")), "nested parent");
                check(nestedResult.required("value").asText().equals("aGk="), "actual nested bytes logged");
                check(exit.required("value").asText().equals("\"hi!\""), "actual Routine return");
                check(exit.required("elapsedNanos").asLong() > 0, "measured duration");

                var file = DATA.resolve("input.png");
                var id = invoke(port, "image-size", Map.of("imagePath", file.toString()));
                var imageRows = awaitResult(port, id, "image-size");
                var png = Path.of(imageRows.get(0).required("value").required("raster").required("image").asText());
                check(!file.equals(png) && png.startsWith(DATA), "actual value persisted separately");
                var rendered = new CompletableFuture<Boolean>();
                Platform.runLater(() -> {
                    var image = new Image(png.toUri().toString());
                    display.setText(rows.toPrettyString() + "\n" + imageRows.toPrettyString());
                    rendered.complete(!image.isError() && image.getWidth() == 3 && image.getHeight() == 2
                            && image.getPixelReader().getArgb(1, 0) == 0xff228844);
                });
                check(rendered.get(5, java.util.concurrent.TimeUnit.SECONDS), "JavaFX read the logged PNG pixel");
                check(imageRows.get(1).required("value").toString().equals("[3,2]"), "image dimensions result");
                var bad = request(port, "operation.invoke", Map.of("operationId", "image-size",
                        "arguments", Map.of("input", Map.of("imagePath", 9))));
                check(!bad.required("ok").asBoolean() && !bad.has("result"), "acquisition error before execution");
                System.out.println("REATTACHED SAME CORE; PATH, BYTES, STRING, PNG, TIMING VERIFIED");
            }
            case "invalid" -> {
                var before = JSON.readTree(DATA.resolve("first.json").toFile());
                check(before.required("pid").asLong() != status.required("pid").asLong(), "new core PID");
                check(!status.required("routineLoaded").asBoolean() && !status.required("diagnostics").isEmpty(),
                        "invalid saved edit gives diagnostics and no registration");
                check(JSON.readTree(DATA.resolve("routine.json").toFile()).required("body").asText()
                        .contains("missingMethod"), "invalid source preserved");
                check(awaitResult(port, before.required("executionId").asText(), "routine").size() == 4,
                        "old log still readable after restart");
                System.out.println("INVALID BODY REMAINED SAVED; DIAGNOSTICS AND EARLIER LOG READ");
            }
            case "edited" -> {
                check(status.required("routineLoaded").asBoolean(), "valid edit installed at startup");
                String id = invoke(port, "routine", Map.of("path", fixture, "suffix", "?"));
                var rows = awaitResult(port, id, "routine");
                check(rows.get(3).required("value").asText().equals("\"HI?\""), "valid edit changed result");
                System.out.println("EDITED ROUTINE RAN AFTER RESTART");
            }
            default -> throw new IllegalArgumentException(phase);
        }
        result(request(port, "core.stop", Map.of()));
    }

    private static String invoke(int port, String operation, Object input) throws Exception {
        return result(request(port, "operation.invoke", Map.of("operationId", operation,
                "arguments", Map.of("input", input)))).required("executionId").asText();
    }

    private static JsonNode awaitResult(int port, String execution, String operation) throws Exception {
        for (int attempt = 0; attempt < 50; attempt++) {
            var entries = result(request(port, "execution.inspect", Map.of("executionId", execution)));
            for (var entry : entries) {
                if (operation.equals(entry.path("operationId").asText())
                        && "result".equals(entry.path("event").asText())) return entries;
            }
            Thread.sleep(100);
        }
        throw new AssertionError("result unavailable: " + execution);
    }

    private static JsonNode result(JsonNode response) {
        check(response.required("ok").asBoolean(), response.toString());
        return response.required("result");
    }
}
