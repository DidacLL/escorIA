package escoria.dashboard;

import escoria.protocol.FieldDTO;
import escoria.protocol.TypeDTO;
import javafx.application.Platform;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OperationInputOptionalFieldsTest {

    private static final ObjectMapper JSON = JsonMapper.builder().build();

    @BeforeAll
    static void initJavaFx() {
        try {
            Platform.startup(() -> {});
        } catch (IllegalStateException alreadyStarted) {
            // Already started.
        } catch (UnsupportedOperationException noDisplay) {
            Assumptions.abort("JavaFX display unavailable: " + noDisplay.getMessage());
        }
    }

    private static <T> T onFxThread(Supplier<T> action) {
        if (Platform.isFxApplicationThread()) {
            return action.get();
        }
        var future = new CompletableFuture<T>();
        Platform.runLater(() -> {
            try {
                future.complete(action.get());
            } catch (Throwable t) {
                future.completeExceptionally(t);
            }
        });
        try {
            return future.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException(e);
        } catch (ExecutionException e) {
            throw new RuntimeException(e.getCause());
        }
    }

    private static TypeDTO scalar(String name) {
        return new TypeDTO(name, "", null, null, null);
    }

    private static TypeDTO enumType(String name, List<String> values) {
        return new TypeDTO(name, "", null, null, values);
    }

    private static TypeDTO recordType(String name, List<FieldDTO> fields) {
        return new TypeDTO(name, "", null, fields, null);
    }

    @Test
    void ocrInputRoundTripsBlankOptionalPageAndNullLanguageWithoutConfusingWithZeroOrEmpty() throws Exception {
        TypeDTO ocrInput = recordType("escoria.operations.ocr.OcrRecognize$Input", List.of(
            new FieldDTO("filePath", "", scalar("java.lang.String")),
            new FieldDTO("language", "", scalar("java.lang.String")),
            new FieldDTO("page", "", scalar("java.lang.Integer"))
        ));

        Object draft = OperationInput.recordedDraft(ocrInput, JSON.readTree("""
            {"filePath": "C:/docs/scan.pdf", "language": null, "page": null}
            """));

        @SuppressWarnings("unchecked")
        Map<String, Object> extracted = onFxThread(() -> {
            var form = new OperationInput();
            form.show(ocrInput);
            form.restoreDraft(draft);
            return (Map<String, Object>) form.getValue();
        });

        assertEquals("C:/docs/scan.pdf", extracted.get("filePath"));
        assertNull(extracted.get("language"));
        assertNull(extracted.get("page"));
    }

    @Test
    void optionalBoxedBooleanNumberEnumAndNestedRecordStayAbsentInsteadOfFalseOrZero() throws Exception {
        TypeDTO nested = recordType("Nested", List.of(
            new FieldDTO("label", "", scalar("java.lang.String"))
        ));
        TypeDTO formType = recordType("MixedOptional", List.of(
            new FieldDTO("flag", "", scalar("java.lang.Boolean")),
            new FieldDTO("count", "", scalar("java.lang.Long")),
            new FieldDTO("mode", "", enumType("Mode", List.of("FAST", "ACCURATE"))),
            new FieldDTO("nested", "", nested)
        ));

        Object draft = OperationInput.recordedDraft(formType, JSON.readTree("""
            {"flag": null, "count": null, "mode": null, "nested": null}
            """));

        @SuppressWarnings("unchecked")
        Map<String, Object> extracted = onFxThread(() -> {
            var form = new OperationInput();
            form.show(formType);
            form.restoreDraft(draft);
            return (Map<String, Object>) form.getValue();
        });

        assertNull(extracted.get("flag"));
        assertNull(extracted.get("count"));
        assertNull(extracted.get("mode"));
        assertNull(extracted.get("nested"));

        // Schema mismatch (missing field key) still throws IllegalArgumentException.
        assertThrows(IllegalArgumentException.class, () -> OperationInput.recordedDraft(
            formType, JSON.readTree("{\"flag\": null}")));
    }

    @Test
    void routineEditorSupportsCompoundInputFields() {
        String contractText = onFxThread(() -> {
            var editor = new RoutineEditor();
            editor.titleField().setText("Prompt Handler");
            editor.inputTypeCombo().getEditor().setText("");
            editor.inputFieldsArea().setText("String text\nLong windowHandle");
            editor.outputTypeCombo().getEditor().setText("String");
            return editor.contractArea().getText();
        });

        assertNotNull(contractText);
        assertTrue(contractText.contains("execute(Input input, Consumer<String> output)"));
        assertTrue(contractText.contains("public record Input(String text, Long windowHandle) {}"));
    }
}
