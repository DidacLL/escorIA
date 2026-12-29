package escoria.dashboard;

import escoria.protocol.SystemResources;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.Pane;
import javafx.stage.Stage;
import javafx.stage.Window;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.*;

class ResourceSetupWindowTest {
    @TempDir Path temp;

    @BeforeAll
    static void startFx() throws Exception {
        try {
            var ready = new CompletableFuture<Void>();
            Platform.startup(() -> ready.complete(null));
            ready.get(10, TimeUnit.SECONDS);
        } catch (IllegalStateException started) {
            // The toolkit can already be running in this test JVM.
        }
        Platform.setImplicitExit(false);
    }

    @Test
    void remembersDecisionOnlyForItsRootAndPreservesDashboardPreferences() throws Exception {
        Path first = temp.resolve("first");
        Path second = temp.resolve("second");
        Path settings = first.resolve("configuration/dashboard.properties");
        Files.createDirectories(settings.getParent());
        Files.writeString(settings, "# Owner preferences\nroutineEditor.insertByTitle=Alt+Insert\nowner.note=keep\n");

        assertFalse(ResourceSetupWindow.completed(first));
        ResourceSetupWindow.rememberDecision(first);

        assertTrue(ResourceSetupWindow.completed(first));
        assertFalse(ResourceSetupWindow.completed(second));
        assertEquals(Map.of(ResourceSetupWindow.COMPLETED_KEY, "true",
            "routineEditor.insertByTitle", "Alt+Insert", "owner.note", "keep"),
            ConfigFileStore.readProperties(settings));
        assertTrue(Files.readString(settings).contains("# Owner preferences"));
    }

    @Test
    void setupWindowAppliesOnlySelectedLocalResourcesAndSupportsRetryAfterFailure() throws Exception {
        Path root = temp.resolve("app");
        Path settings = root.resolve("configuration/escoria.properties");
        Files.createDirectories(settings.getParent());
        Files.writeString(settings, "# owner's configuration\nowner.note=retain\n");
        Path model = temp.resolve("embedding.onnx");
        Path tokenizer = temp.resolve("tokenizer.json");
        Files.write(model, new byte[]{1, 2, 3});
        Files.writeString(tokenizer, "{\"model\":{}}");
        var owner = onFx(() -> {
            Stage stage = new Stage();
            stage.setScene(new Scene(new Pane(), 400, 300));
            stage.show();
            return stage;
        });
        var updates = new AtomicInteger();
        var setup = onFx(() -> {
            var result = new ResourceSetupWindow(owner, root, updates::incrementAndGet);
            result.show(resources(root));
            return result;
        });
        try {
            await(() -> onFxUnchecked(() -> {
                Stage window = setupStage();
                return window != null && window.getScene().lookup("#resource-setup-start") instanceof Button button
                    && !button.isDisabled() && !setup.busy();
            }));
            assertFalse(ResourceSetupWindow.completed(root));
            assertEquals(Map.of("owner.note", "retain"), ConfigFileStore.readProperties(settings));

            onFx(() -> {
                Stage window = setupStage();
                for (var capability : ResourceSetupBackend.Capability.values()) {
                    var action = action(window, capability);
                    action.setValue(ResourceSetupBackend.Action.SKIP);
                }
                action(window, ResourceSetupBackend.Capability.EMBEDDING)
                    .setValue(ResourceSetupBackend.Action.USE_LOCAL);
                pathField(window, "embedding.onnx.model").setText(temp.resolve("missing.onnx").toString());
                pathField(window, "embedding.onnx.tokenizer").setText(tokenizer.toString());
                ((Button) window.getScene().lookup("#resource-setup-start")).fire();
                return null;
            });
            await(() -> onFxUnchecked(() -> !setup.busy() && status().contains("need attention")));
            assertFalse(ResourceSetupWindow.completed(root));
            assertFalse(ConfigFileStore.readProperties(settings).containsKey("embedding.onnx.model"));

            onFx(() -> {
                Stage window = setupStage();
                assertEquals(ResourceSetupBackend.Action.USE_LOCAL,
                    action(window, ResourceSetupBackend.Capability.EMBEDDING).getValue());
                pathField(window, "embedding.onnx.model").setText(model.toString());
                ((Button) window.getScene().lookup("#resource-setup-start")).fire();
                return null;
            });
            await(() -> ResourceSetupWindow.completed(root)
                && onFxUnchecked(() -> !setup.busy() && status().contains("Selected resources are ready")));

            Map<String, String> saved = ConfigFileStore.readProperties(settings);
            assertEquals("retain", saved.get("owner.note"));
            assertEquals(model.toAbsolutePath().normalize().toString(), saved.get("embedding.onnx.model"));
            assertEquals(tokenizer.toAbsolutePath().normalize().toString(), saved.get("embedding.onnx.tokenizer"));
            assertFalse(saved.containsKey("qa.onnx.model"));
            assertFalse(saved.containsKey("nli.onnx.model"));
            assertTrue(updates.get() >= 2);
            assertTrue(onFx(owner::isShowing), "Setup must leave the Dashboard visible");
        } finally {
            onFx(() -> {
                setup.closeWhenIdle(null);
                setup.dispose();
                owner.hide();
                return null;
            });
        }
    }

    @Test
    void malformedRecommendationCatalogLeavesOptionalLanguageSetupAndSkipAvailable() throws Exception {
        Path root = temp.resolve("damaged");
        Path catalog = root.resolve("configuration").resolve(ResourceSetupBackend.CATALOG_FILE);
        Files.createDirectories(catalog.getParent());
        Files.writeString(catalog, "{broken");
        Path settings = root.resolve("configuration/escoria.properties");
        Files.writeString(settings, "owner.note=keep\n");

        var owner = onFx(() -> {
            Stage stage = new Stage();
            stage.setScene(new Scene(new Pane(), 400, 300));
            stage.show();
            return stage;
        });
        var setup = onFx(() -> {
            var window = new ResourceSetupWindow(owner, root, () -> {});
            window.show(resources(root));
            return window;
        });
        try {
            await(() -> onFxUnchecked(() -> setupStage() != null
                && status().contains("Could not read resource recommendations") && !setup.busy()));
            onFx(() -> {
                Stage window = setupStage();
                var optional = (Pane) window.getScene().lookup("#resource-setup-optional");
                assertTrue(optional.getChildren().stream().anyMatch(LlamaCppSetupPane.class::isInstance));
                var start = (Button) window.getScene().lookup("#resource-setup-start");
                var skip = (Button) window.getScene().lookup("#resource-setup-skip");
                assertTrue(start.isDisabled());
                assertFalse(skip.isDisabled());
                skip.fire();
                return null;
            });
            await(() -> ResourceSetupWindow.completed(root) && onFxUnchecked(() -> setupStage() == null));
            assertEquals("{broken", Files.readString(catalog));
            assertEquals(Map.of("owner.note", "keep"), ConfigFileStore.readProperties(settings));
        } finally {
            onFx(() -> {
                setup.closeWhenIdle(null);
                setup.dispose();
                owner.hide();
                return null;
            });
        }
    }

    @Test
    void configurationOffersSetupWithoutChangingCoreOrOpeningFiles() throws Exception {
        var opened = new AtomicInteger();
        onFx(() -> {
            var config = new ConfigurationView(new KeyBindings(temp.resolve("dashboard.properties")),
                new DashboardOrganization(temp.resolve("organization.properties")), opened::incrementAndGet);
            var toolbar = (Pane) config.getTop();
            Button button = toolbar.getChildren().stream().filter(Button.class::isInstance)
                .map(Button.class::cast).filter(item -> item.getText().equals("Resource setup…"))
                .findFirst().orElseThrow();
            button.fire();
            config.dispose();
            return null;
        });
        assertEquals(1, opened.get());
    }

    private static SystemResources resources(Path root) {
        long gib = 1024L * 1024 * 1024;
        return new SystemResources(new SystemResources.Installed(8, 16 * gib),
            new SystemResources.Available(0.1, 12 * gib,
                new SystemResources.Disk(root.toString(), 100 * gib)), List.of());
    }

    private static Stage setupStage() {
        return Window.getWindows().stream().filter(Stage.class::isInstance).map(Stage.class::cast)
            .filter(stage -> stage.getTitle() != null && stage.getTitle().contains("Local resource setup"))
            .findFirst().orElse(null);
    }

    @SuppressWarnings("unchecked")
    private static ComboBox<ResourceSetupBackend.Action> action(Stage stage, ResourceSetupBackend.Capability capability) {
        String id = "#setup-action-" + capability.name().toLowerCase(java.util.Locale.ROOT);
        return (ComboBox<ResourceSetupBackend.Action>) stage.getScene().lookup(id);
    }

    private static TextField pathField(Stage stage, String key) {
        return stage.getScene().getRoot().lookupAll(".text-field").stream()
            .filter(TextField.class::isInstance).map(TextField.class::cast)
            .filter(field -> key.equals(field.getUserData())).findFirst().orElseThrow();
    }

    private static String status() {
        return ((Label) setupStage().getScene().lookup("#resource-setup-status")).getText();
    }

    private static void await(BooleanSupplier condition) throws InterruptedException {
        for (int attempt = 0; attempt < 120; attempt++) {
            if (condition.getAsBoolean()) return;
            Thread.sleep(100);
        }
        fail("Setup did not reach the expected state");
    }

    private static <T> T onFx(Callable<T> action) throws Exception {
        var future = new CompletableFuture<T>();
        Platform.runLater(() -> {
            try { future.complete(action.call()); }
            catch (Throwable problem) { future.completeExceptionally(problem); }
        });
        return future.get(10, TimeUnit.SECONDS);
    }

    private static <T> T onFxUnchecked(Callable<T> action) {
        try { return onFx(action); }
        catch (Exception problem) { throw new AssertionError(problem); }
    }
}
