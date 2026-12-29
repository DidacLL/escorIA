package escoria.dashboard;

import escoria.protocol.Notification;
import escoria.protocol.SystemResources;
import escoria.protocol.TriggerDTO;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;

class DashboardUsabilityTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @TempDir Path tempDir;

    @BeforeAll
    static void startFx() throws Exception {
        try {
            var latch = new CountDownLatch(1);
            Platform.startup(latch::countDown);
            assertTrue(latch.await(10, TimeUnit.SECONDS));
        } catch (IllegalStateException alreadyStarted) {
            // Toolkit already running in this JVM.
        }
    }

    @Test
    void notificationsBarUpdatesMessageInPlaceWithoutClearingTypedReply() throws Exception {
        runOnFx(() -> {
            var bar = new NotificationsBar();
            UUID id = UUID.randomUUID();
            UUID runId = UUID.randomUUID();
            Instant created = Instant.now();

            bar.sync(List.of(new Notification(id, runId, "Step 1", true, created)));
            TextField reply = findFirst(bar, TextField.class);
            reply.setText("draft answer");

            bar.sync(List.of(new Notification(id, runId, "Step 2", true, created)));
            assertEquals("draft answer", reply.getText());
            assertTrue(hasLabelText(bar, "Step 2"));
        });
    }

    @Test
    void triggerLabelsSummarizesEventDirectoryAndGenericConfigs() {
        var eventTrigger = new TriggerDTO(
            UUID.randomUUID(), "escoria.core.EventTrigger", "Click",
            "escoria.operations.document.DocumentTextExtract", null,
            JSON.readTree("{\"eventName\":\"companion.click\"}"), true
        );
        assertEquals("companion.click", TriggerLabels.sourceSummary(eventTrigger));
        assertEquals("When companion.click → Extract", TriggerLabels.describeRule(eventTrigger, "Event", "Extract"));

        var dirTrigger = new TriggerDTO(
            UUID.randomUUID(), "escoria.core.DirectoryTrigger", "Inbox",
            "escoria.operations.document.DocumentTextExtract", null,
            JSON.readTree("{\"directory\":\"C:\\\\Users\\\\Owner\\\\Documents\\\\Incoming\\\\inbox\",\"extensions\":[\".pdf\",\".docx\"]}"), true
        );
        assertTrue(TriggerLabels.sourceSummary(dirTrigger).contains("directory="));
        assertTrue(TriggerLabels.sourceSummary(dirTrigger).contains("extensions=.pdf, .docx"));
        assertTrue(TriggerLabels.fullSummary(dirTrigger).contains("Incoming\\inbox"));

        var genericTrigger = new TriggerDTO(
            UUID.randomUUID(), "escoria.custom.CustomTrigger", "Custom",
            "escoria.operations.document.DocumentTextExtract", null,
            JSON.readTree("{\"interval\":\"5m\",\"scope\":\"notes\"}"), true
        );
        assertEquals("interval=5m, scope=notes", TriggerLabels.sourceSummary(genericTrigger));
    }

    @Test
    void dashboardOrganizationPersistsRenamesShortcutsAndFavoriteLists() {
        Path file = tempDir.resolve("dashboard-organization.properties");
        var org = new DashboardOrganization(file);

        org.setCustomName("escoria.operations.ocr.OcrRecognize", "Scan text from image");
        assertEquals("Scan text from image", org.displayName("escoria.operations.ocr.OcrRecognize", "OCR Recognize"));

        assertTrue(org.toggleShortcut("escoria.operations.ocr.OcrRecognize"));
        org.addToList("Documents", "escoria.operations.ocr.OcrRecognize");
        org.addToList("Documents", "escoria.operations.document.DocumentTextExtract");

        var reloaded = new DashboardOrganization(file);
        assertEquals("Scan text from image", reloaded.displayName("escoria.operations.ocr.OcrRecognize", "OCR Recognize"));
        assertTrue(reloaded.isShortcut("escoria.operations.ocr.OcrRecognize"));
        assertEquals(2, reloaded.favoriteLists().get("Documents").size());

        reloaded.setCustomName("escoria.operations.ocr.OcrRecognize", "");
        assertEquals("OCR Recognize", reloaded.displayName("escoria.operations.ocr.OcrRecognize", "OCR Recognize"));
        reloaded.removeFromList("Documents", "escoria.operations.ocr.OcrRecognize");
        assertEquals(1, new DashboardOrganization(file).favoriteLists().get("Documents").size());

        // Verify RunLabels honors owner renames consistently across Activity, RunDetails, and RunComparison
        reloaded.setCustomName("escoria.operations.ocr.OcrRecognize", "Quick OCR");
        var labels = new RunLabels(reloaded);
        assertEquals("Quick OCR", labels.title("escoria.operations.ocr.OcrRecognize"));
    }

    @Test
    void organizationFailedSaveDoesNotPublishOrNotify() throws Exception {
        Path parent = tempDir.resolve("not-a-directory");
        java.nio.file.Files.writeString(parent, "owner data");
        var org = new DashboardOrganization(parent.resolve("organization.properties"));
        var notifications = new java.util.concurrent.atomic.AtomicInteger();
        org.addListener(notifications::incrementAndGet);

        assertThrows(java.io.UncheckedIOException.class,
            () -> org.toggleShortcut("Example"));
        assertFalse(org.isShortcut("Example"));
        assertTrue(org.shortcuts().isEmpty());
        assertEquals(0, notifications.get());
        assertEquals("owner data", java.nio.file.Files.readString(parent));
    }

    @Test
    void organizationMergeRetainsOwnerEditsAndDoesNotOverwriteMalformedFile() throws Exception {
        Path file = tempDir.resolve("organization.properties");
        var org = new DashboardOrganization(file);
        org.addToList("Documents", "First");
        java.nio.file.Files.writeString(file,
            "# owner note\nlist.Documents=First,External\nowner.preference=preserved\n");

        org.addToList("Documents", "Second");
        assertEquals(List.of("First", "External", "Second"), org.favoriteLists().get("Documents"));
        assertEquals("preserved", ConfigFileStore.readProperties(file).get("owner.preference"));
        assertTrue(java.nio.file.Files.readString(file).contains("# owner note"));

        String malformed = "list.Documents=\\uINVALID\n";
        java.nio.file.Files.writeString(file, malformed);
        assertThrows(java.io.UncheckedIOException.class,
            () -> org.removeFromList("Documents", "First"));
        assertEquals(List.of("First", "External", "Second"), org.favoriteLists().get("Documents"));
        assertEquals(malformed, java.nio.file.Files.readString(file));
        assertFalse(new DashboardOrganization(file).loadNotice().isEmpty());
    }

    @Test
    void operationInputHumanizesFieldNamesAndPlaygroundExtractsConfigFiles() {
        assertEquals("File path", OperationInput.humanizeFieldName("filePath"));
        assertEquals("Source text", OperationInput.humanizeFieldName("sourceText"));
        assertEquals("Max results", OperationInput.humanizeFieldName("max_results"));

        assertEquals(
            "models.properties",
            PlaygroundView.extractConfigFileName("Configure qa.onnx.model in C:\\escorIA\\configuration\\models.properties")
        );
        assertNull(PlaygroundView.extractConfigFileName("NullPointerException: no file mentioned"));

        var resources = new SystemResources(
            new SystemResources.Installed(8, 16L * 1024 * 1024 * 1024),
            new SystemResources.Available(0.25, 9L * 1024 * 1024 * 1024, null),
            List.of()
        );
        String formatted = HomeView.formatResources(resources);
        assertTrue(formatted.contains("8 CPUs"));
        assertTrue(formatted.contains("9/16 GiB RAM free"));
        assertTrue(formatted.contains("CPU only"));
    }

    @Test
    void settingsSearchPreservesHiddenDraftsAndUneditedOwnerValues() throws Exception {
        Path file = tempDir.resolve("owner.properties");
        java.nio.file.Files.writeString(file, "model=original\nowner.note=original-note\nscore=0.123456\n");
        runOnFx(() -> {
            var view = new ConfigurationView(new KeyBindings(tempDir.resolve("dashboard.properties")),
                new DashboardOrganization(tempDir.resolve("organization.properties")));
            var editor = view.buildPropertiesEditor(file, "Owner");
            var tabPane = (javafx.scene.control.TabPane) editor.getCenter();
            var content = (Parent) ((ScrollPane) tabPane.getTabs().getFirst().getContent()).getContent();
            var filter = findFirst((Parent) editor.getTop(), TextField.class);
            var model = findMatching(content, TextField.class, field -> field.getText().equals("original"));
            model.setText("replacement");
            filter.setText("owner.note");
            var note = findMatching(content, TextField.class, field -> field.getText().equals("original-note"));
            note.setText("edited-note");
            filter.setText("model");
            assertEquals("replacement", model.getText());

            try {
                java.nio.file.Files.writeString(file, "model=original\nowner.note=original-note\nscore=0.654321\nadded=yes\n");
            } catch (java.io.IOException failure) {
                throw new AssertionError(failure);
            }
            var save = findMatching((Parent) editor.getTop(), javafx.scene.control.Button.class,
                button -> button.getText().equals("Save changes"));
            save.fire();
        });
        assertEquals(java.util.Map.of("model", "replacement", "owner.note", "edited-note",
            "score", "0.654321", "added", "yes"), ConfigFileStore.readProperties(file));
    }

    @Test
    void logTailReaderHandlesMidUtf8CodepointSeekWithoutCrashing() throws Exception {
        Path log = tempDir.resolve("utf8.log");
        // 3-byte UTF-8 characters ('…' = E2 80 A6) so seeking at an arbitrary byte offset lands mid-codepoint.
        String line = "INFO escorIA · càlcul → resultat…\n";
        var content = new StringBuilder();
        for (int i = 0; i < 64; i++) {
            content.append(line);
        }
        content.append("INFO final-line\n");
        java.nio.file.Files.writeString(log, content.toString(), java.nio.charset.StandardCharsets.UTF_8);
        long size = java.nio.file.Files.size(log);

        // Try 4 consecutive tail offsets to guarantee hitting a multi-byte UTF-8 continuation byte.
        for (long window = 200; window < 204; window++) {
            try (var reader = LogView.openTailReader(log, size, window)) {
                String last = null;
                String current;
                while ((current = reader.readLine()) != null) {
                    last = current;
                }
                assertEquals("INFO final-line", last);
            }
        }
    }

    private static <T extends Node> T findMatching(Parent root, Class<T> type,
                                                    java.util.function.Predicate<T> predicate) {
        for (Node node : root.getChildrenUnmodifiable()) {
            if (type.isInstance(node) && predicate.test(type.cast(node))) return type.cast(node);
            if (node instanceof Parent parent) {
                T result = findMatching(parent, type, predicate);
                if (result != null) return result;
            }
        }
        return null;
    }

    private static void runOnFx(Runnable action) throws Exception {
        var latch = new CountDownLatch(1);
        var error = new AtomicReference<Throwable>();
        Platform.runLater(() -> {
            try {
                action.run();
            } catch (Throwable t) {
                error.set(t);
            } finally {
                latch.countDown();
            }
        });
        assertTrue(latch.await(10, TimeUnit.SECONDS));
        if (error.get() != null) throw new AssertionError(error.get());
    }

    private static <T extends Node> T findFirst(Parent root, Class<T> type) {
        for (Node child : root.getChildrenUnmodifiable()) {
            if (type.isInstance(child)) return type.cast(child);
            if (child instanceof ScrollPane scroll && scroll.getContent() != null) {
                if (type.isInstance(scroll.getContent())) return type.cast(scroll.getContent());
                if (scroll.getContent() instanceof Parent content) {
                    T found = findFirst(content, type);
                    if (found != null) return found;
                }
            }
            if (child instanceof Parent parent) {
                T found = findFirst(parent, type);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static boolean hasLabelText(Parent root, String expected) {
        for (Node child : root.getChildrenUnmodifiable()) {
            if (child instanceof Label label && expected.equals(label.getText())) return true;
            if (child instanceof ScrollPane scroll && scroll.getContent() instanceof Parent content
                && hasLabelText(content, expected)) {
                return true;
            }
            if (child instanceof Parent parent && hasLabelText(parent, expected)) return true;
        }
        return false;
    }
}
