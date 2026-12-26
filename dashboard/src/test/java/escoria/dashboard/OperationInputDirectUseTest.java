package escoria.dashboard;

import escoria.protocol.FieldDTO;
import escoria.protocol.OperationDTO;
import escoria.protocol.TypeDTO;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputControl;
import javafx.scene.image.ImageView;
import javafx.scene.image.PixelWriter;
import javafx.scene.image.WritableImage;
import javafx.scene.paint.Color;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import javax.imageio.ImageIO;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OperationInputDirectUseTest {

    private static final ObjectMapper JSON = JsonMapper.builder().build();

    @BeforeAll
    static void initJavaFx() {
        try {
            Platform.startup(() -> {});
        } catch (IllegalStateException alreadyStarted) {
            // Toolkit already initialized in this JVM.
        } catch (UnsupportedOperationException noDisplay) {
            Assumptions.abort("JavaFX display unavailable in headless environment: " + noDisplay.getMessage());
        }
        Platform.setImplicitExit(false);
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
            return future.get(15, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException(e);
        } catch (ExecutionException e) {
            throw new RuntimeException(e.getCause());
        } catch (TimeoutException e) {
            throw new RuntimeException("Timed out waiting for FX thread", e);
        }
    }

    private static TypeDTO scalar(String name) {
        return new TypeDTO(name, "", null, null, null);
    }

    private static TypeDTO listOf(TypeDTO element) {
        return new TypeDTO("java.util.List<" + element.name() + ">", "", element, null, null);
    }

    private static TypeDTO arrayOf(String arrayName, TypeDTO element) {
        return new TypeDTO(arrayName, "", element, null, null);
    }

    private static TypeDTO enumType(String name, List<String> values) {
        return new TypeDTO(name, "", null, null, values);
    }

    private static TypeDTO recordType(String name, List<FieldDTO> fields) {
        return new TypeDTO(name, "", null, fields, null);
    }

    private static <T extends Node> List<T> findAll(Parent root, Class<T> type) {
        var found = new ArrayList<T>();
        collect(root, type, found);
        return found;
    }

    private static <T extends Node> void collect(Parent parent, Class<T> type, List<T> found) {
        for (Node child : parent.getChildrenUnmodifiable()) {
            if (type.isInstance(child)) {
                found.add(type.cast(child));
            }
            if (child instanceof Parent nested) {
                collect(nested, type, found);
            }
        }
    }

    private static Button findButton(Parent root, String text) {
        return findAll(root, Button.class).stream()
            .filter(b -> text.equals(b.getText()))
            .findFirst()
            .orElseThrow(() -> new AssertionError("Button not found: " + text));
    }

    private static boolean hasButton(Parent root, String text) {
        return findAll(root, Button.class).stream().anyMatch(b -> text.equals(b.getText()));
    }

    // -------------------------------------------------------------------------
    // #155: Optional / absent input values
    // -------------------------------------------------------------------------

    @Test
    void boxedBooleanSupportsNullTrueAndFalse() {
        TypeDTO boxedBool = scalar("java.lang.Boolean");
        onFxThread(() -> {
            var input = new OperationInput();
            input.show(boxedBool);

            @SuppressWarnings("unchecked")
            ComboBox<String> combo = findAll(input, ComboBox.class).getFirst();
            assertEquals(OperationInput.BOOLEAN_UNSET, combo.getValue());
            assertNull(input.getValue());
            assertEquals(OperationInput.AbsentDraft.INSTANCE, input.captureDraft());

            combo.setValue(OperationInput.BOOLEAN_TRUE);
            assertEquals(Boolean.TRUE, input.getValue());
            assertEquals(Boolean.TRUE, input.captureDraft());

            combo.setValue(OperationInput.BOOLEAN_FALSE);
            assertEquals(Boolean.FALSE, input.getValue());
            assertEquals(Boolean.FALSE, input.captureDraft());

            input.restoreDraft(OperationInput.AbsentDraft.INSTANCE);
            assertNull(input.getValue());
            input.restoreDraft(Boolean.TRUE);
            assertEquals(Boolean.TRUE, input.getValue());
            input.restoreDraft(Boolean.FALSE);
            assertEquals(Boolean.FALSE, input.getValue());
            return null;
        });
    }

    @Test
    void bigIntegerBigDecimalAndCharacterNullableVsPrimitiveChar() {
        onFxThread(() -> {
            var input = new OperationInput();

            input.show(scalar("java.math.BigInteger"));
            assertNull(input.getValue());
            findAll(input, TextInputControl.class).getFirst().setText("900719925474099312345");
            assertEquals(new BigInteger("900719925474099312345"), input.getValue());
            findAll(input, TextInputControl.class).getFirst().setText("not-an-int");
            var intErr = assertThrows(IllegalArgumentException.class, input::getValue);
            assertTrue(intErr.getMessage().contains("integer"));

            input.show(scalar("java.math.BigDecimal"));
            assertNull(input.getValue());
            findAll(input, TextInputControl.class).getFirst().setText("123456.7890123456789");
            assertEquals(new BigDecimal("123456.7890123456789"), input.getValue());
            findAll(input, TextInputControl.class).getFirst().setText("abc");
            var decErr = assertThrows(IllegalArgumentException.class, input::getValue);
            assertTrue(decErr.getMessage().contains("number"));

            input.show(scalar("java.lang.Character"));
            assertNull(input.getValue());
            TextInputControl charField = findAll(input, TextInputControl.class).getFirst();
            charField.setText("Z");
            assertEquals("Z", input.getValue());
            charField.setText("ZZ");
            assertThrows(IllegalArgumentException.class, input::getValue);

            input.show(scalar("char"));
            TextInputControl primChar = findAll(input, TextInputControl.class).getFirst();
            assertThrows(IllegalArgumentException.class, input::getValue);
            primChar.setText("a");
            assertEquals("a", input.getValue());
            return null;
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"boolean", "byte", "short", "int", "long", "float", "double", "char"})
    void recordedDraftRejectsJsonNullForPrimitives(String primitiveType) {
        TypeDTO type = scalar(primitiveType);
        var error = assertThrows(IllegalArgumentException.class,
            () -> OperationInput.recordedDraft(type, JSON.nullNode()));
        assertTrue(error.getMessage().contains(primitiveType));
    }

    @Test
    void optionalNestedRecordOmitAndIncludeForEvidenceEvaluateClaim() {
        TypeDTO stringType = scalar("java.lang.String");
        TypeDTO extractionTarget = recordType("escoria.families.Extract.ExtractionTarget", List.of(
            new FieldDTO("fieldName", "", stringType),
            new FieldDTO("description", "", stringType),
            new FieldDTO("patternHint", "", stringType)
        ));
        TypeDTO typedValue = recordType("escoria.operations.evidence.StructuredPredicateEvaluate.TypedValue", List.of(
            new FieldDTO("kind", "", enumType("Kind", List.of("NUMBER", "TEXT", "BOOLEAN", "TEMPORAL"))),
            new FieldDTO("numberValue", "", scalar("java.lang.Double")),
            new FieldDTO("unit", "", stringType),
            new FieldDTO("textValue", "", stringType),
            new FieldDTO("booleanValue", "", scalar("java.lang.Boolean")),
            new FieldDTO("temporalValue", "", stringType)
        ));
        TypeDTO predicateSpec = recordType("escoria.operations.evidence.StructuredPredicateEvaluate.PredicateSpec", List.of(
            new FieldDTO("factKey", "", stringType),
            new FieldDTO("operator", "", enumType("Operator", List.of("EQ", "NE", "LT", "LE", "GT", "GE", "IN", "CONTAINS"))),
            new FieldDTO("target", "", typedValue),
            new FieldDTO("values", "", listOf(typedValue))
        ));
        TypeDTO claimType = recordType("escoria.families.EvidenceEvaluate.Claim", List.of(
            new FieldDTO("statement", "", stringType),
            new FieldDTO("structuredPredicate", "", predicateSpec),
            new FieldDTO("extractionTarget", "", extractionTarget)
        ));

        onFxThread(() -> {
            var input = new OperationInput();
            input.show(claimType);

            // Included by default -> missing required enum Operator fails validation.
            assertThrows(IllegalArgumentException.class, input::getValue);

            List<CheckBox> toggles = findAll(input, CheckBox.class).stream()
                .filter(cb -> "Omit (null)".equals(cb.getText()))
                .toList();
            // statement, structuredPredicate, extractionTarget (plus inner fields of nested records)
            assertTrue(toggles.size() >= 3);

            // Omit structuredPredicate and extractionTarget, populate statement only.
            for (CheckBox cb : toggles) {
                // Only omit the two nested records; keep statement included.
                if (cb != toggles.getFirst()) {
                    cb.setSelected(true);
                }
            }
            findAll(input, TextInputControl.class).getFirst().setText("Max load is 55 kg.");

            @SuppressWarnings("unchecked")
            var value = (Map<String, Object>) input.getValue();
            assertEquals("Max load is 55 kg.", value.get("statement"));
            assertNull(value.get("structuredPredicate"));
            assertNull(value.get("extractionTarget"));

            // Round-trip through captureDraft -> fresh form -> restoreDraft preserves omitted nested records.
            Object draft = input.captureDraft();
            var restored = new OperationInput();
            restored.show(claimType);
            restored.restoreDraft(draft);
            assertEquals(value, restored.getValue());

            // Calling restoreDraft(null) is a safe no-op and does not alter current form state.
            restored.restoreDraft(null);
            assertEquals(value, restored.getValue());
            return null;
        });
    }

    @Test
    void recordedDraftRoundTripsNullFieldsInOcrTypedValueAndPredicateSpec() {
        TypeDTO stringType = scalar("java.lang.String");

        // 1. OcrRecognize.Input with null language and null page
        TypeDTO ocrInput = recordType("escoria.operations.ocr.OcrRecognize.Input", List.of(
            new FieldDTO("filePath", "", stringType),
            new FieldDTO("language", "", stringType),
            new FieldDTO("page", "", scalar("java.lang.Integer"))
        ));
        var ocrJson = JSON.createObjectNode();
        ocrJson.put("filePath", "/tmp/invoice.png");
        ocrJson.putNull("language");
        ocrJson.putNull("page");

        // 2. TypedValue with NUMBER kind, null text/boolean/temporal
        TypeDTO typedValue = recordType("escoria.operations.evidence.StructuredPredicateEvaluate.TypedValue", List.of(
            new FieldDTO("kind", "", enumType("Kind", List.of("NUMBER", "TEXT", "BOOLEAN", "TEMPORAL"))),
            new FieldDTO("numberValue", "", scalar("java.lang.Double")),
            new FieldDTO("unit", "", stringType),
            new FieldDTO("textValue", "", stringType),
            new FieldDTO("booleanValue", "", scalar("java.lang.Boolean")),
            new FieldDTO("temporalValue", "", stringType)
        ));
        var tvJson = JSON.createObjectNode();
        tvJson.put("kind", "NUMBER");
        tvJson.put("numberValue", 42.5);
        tvJson.putNull("unit");
        tvJson.putNull("textValue");
        tvJson.putNull("booleanValue");
        tvJson.putNull("temporalValue");

        // 3. PredicateSpec with IN and target == null
        TypeDTO predicateSpec = recordType("escoria.operations.evidence.StructuredPredicateEvaluate.PredicateSpec", List.of(
            new FieldDTO("factKey", "", stringType),
            new FieldDTO("operator", "", enumType("Operator", List.of("EQ", "NE", "LT", "LE", "GT", "GE", "IN", "CONTAINS"))),
            new FieldDTO("target", "", typedValue),
            new FieldDTO("values", "", listOf(typedValue))
        ));
        var specJson = JSON.createObjectNode();
        specJson.put("factKey", "weight");
        specJson.put("operator", "IN");
        specJson.putNull("target");
        specJson.putArray("values").add(tvJson);

        onFxThread(() -> {
            var input = new OperationInput();

            input.show(ocrInput);
            input.restoreDraft(OperationInput.recordedDraft(ocrInput, ocrJson));
            assertEquals(ocrJson, JSON.valueToTree(input.getValue()));

            input.show(typedValue);
            input.restoreDraft(OperationInput.recordedDraft(typedValue, tvJson));
            assertEquals(tvJson, JSON.valueToTree(input.getValue()));

            input.show(predicateSpec);
            input.restoreDraft(OperationInput.recordedDraft(predicateSpec, specJson));
            assertEquals(specJson, JSON.valueToTree(input.getValue()));
            return null;
        });
    }

    @Test
    void stringNullVsEmptyAndControlCharsPreservedThroughCaptureAndRestore() {
        TypeDTO rec = recordType("StringPair", List.of(
            new FieldDTO("name", "", scalar("java.lang.String")),
            new FieldDTO("sourceText", "", scalar("java.lang.String"))
        ));

        onFxThread(() -> {
            var input = new OperationInput();
            input.show(rec);

            // Explicitly set name to AbsentDraft (null) and sourceText to "" (empty string)
            var draft = new LinkedHashMap<String, Object>();
            draft.put("name", OperationInput.AbsentDraft.INSTANCE);
            draft.put("sourceText", "");
            input.restoreDraft(draft);

            @SuppressWarnings("unchecked")
            var val = (Map<String, Object>) input.getValue();
            assertNull(val.get("name"));
            assertEquals("", val.get("sourceText"));

            // Round-trip captured draft preserves null vs "" distinction
            Object captured = input.captureDraft();
            var fresh = new OperationInput();
            fresh.show(rec);
            fresh.restoreDraft(captured);
            assertEquals(val, fresh.getValue());

            // Control characters preserved on both TextField (short id) and TextArea (long text)
            var controlDraft = Map.of(
                "name", "key\r\n\u0007id",
                "sourceText", "line1\r\n\r\nline2\u0000end"
            );
            fresh.restoreDraft(controlDraft);
            @SuppressWarnings("unchecked")
            var controlVal = (Map<String, Object>) fresh.getValue();
            assertEquals("key\r\n\u0007id", controlVal.get("name"));
            assertEquals("line1\r\n\r\nline2\u0000end", controlVal.get("sourceText"));
            return null;
        });
    }

    // -------------------------------------------------------------------------
    // #145–#147: Practical image, file, text, audio, and structured inputs
    // -------------------------------------------------------------------------

    @Test
    void affordanceDetectionCoversOcrDocumentsSpeechExtractAndPath() {
        TypeDTO stringType = scalar("java.lang.String");
        TypeDTO intType = scalar("java.lang.Integer");

        OperationDTO ocrOp = new OperationDTO(
            "escoria.operations.ocr.OcrRecognize",
            "OCR Recognize",
            "Recognize text from an image or scanned PDF.",
            recordType("OcrRecognize.Input", List.of(
                new FieldDTO("filePath", "Image or scanned PDF file", stringType),
                new FieldDTO("language", "OCR language code", stringType),
                new FieldDTO("page", "1-based page number", intType)
            )),
            stringType,
            List.of()
        );
        OperationDTO docExtractOp = new OperationDTO(
            "escoria.operations.document.DocumentTextExtract",
            "Document Text Extract",
            "Extract text from PDF or DOCX.",
            recordType("DocumentTextExtract.Input", List.of(
                new FieldDTO("filePath", "Path to PDF or DOCX file", stringType)
            )),
            stringType,
            List.of()
        );
        OperationDTO docRoutineOp = new OperationDTO(
            "escoria.routines.document.DocumentRecognizeRoutine",
            "Document Recognize",
            "Extract text and OCR scanned pages from PDF or DOCX.",
            recordType("DocumentRecognizeRoutine.Input", List.of(
                new FieldDTO("filePath", "Path to PDF or DOCX document", stringType),
                new FieldDTO("language", "OCR language", stringType)
            )),
            stringType,
            List.of()
        );
        OperationDTO speechOp = new OperationDTO(
            "escoria.operations.audio.SpeechRecognize",
            "Speech Recognize",
            "Transcribe a WAV audio file.",
            recordType("SpeechRecognize.Input", List.of(
                new FieldDTO("filePath", "Path to audio WAV file", stringType),
                new FieldDTO("modelPath", "Path to Vosk model directory", stringType)
            )),
            stringType,
            List.of()
        );
        OperationDTO extractOp = new OperationDTO(
            "escoria.routines.extraction.LocateAndExtractRoutine",
            "Locate and Extract",
            "Locate and extract a target span.",
            recordType("Extract.Input", List.of(
                new FieldDTO("sourceText", "Source text", stringType),
                new FieldDTO("target", "", recordType("ExtractionTarget", List.of(
                    new FieldDTO("fieldName", "Field name", stringType)
                )))
            )),
            stringType,
            List.of("escoria.families.Extract")
        );

        assertEquals(OperationInput.FieldAffordance.IMAGE_FILE_PATH,
            OperationInput.classifyField(stringType, ocrOp, ocrOp.inputType().fields().get(0)));
        assertEquals(OperationInput.FieldAffordance.LONG_TEXT,
            OperationInput.classifyField(stringType, ocrOp, ocrOp.inputType().fields().get(1)));
        assertEquals(OperationInput.FieldAffordance.DOCUMENT_FILE_PATH,
            OperationInput.classifyField(stringType, docExtractOp, docExtractOp.inputType().fields().get(0)));
        assertEquals(OperationInput.FieldAffordance.DOCUMENT_FILE_PATH,
            OperationInput.classifyField(stringType, docRoutineOp, docRoutineOp.inputType().fields().get(0)));
        assertEquals(OperationInput.FieldAffordance.AUDIO_FILE_PATH,
            OperationInput.classifyField(stringType, speechOp, speechOp.inputType().fields().get(0)));
        assertEquals(OperationInput.FieldAffordance.DIRECTORY_PATH,
            OperationInput.classifyField(stringType, speechOp, speechOp.inputType().fields().get(1)));
        assertEquals(OperationInput.FieldAffordance.LONG_TEXT,
            OperationInput.classifyField(stringType, extractOp, extractOp.inputType().fields().get(0)));
        assertEquals(OperationInput.FieldAffordance.FILE_PATH,
            OperationInput.classifyField(scalar("java.nio.file.Path"), null, new FieldDTO("inputFile", "", scalar("java.nio.file.Path"))));

        // Field name or Operation class name alone must NOT force directory/audio affordances without Path or @Describe.
        assertEquals(OperationInput.FieldAffordance.LONG_TEXT,
            OperationInput.classifyField(stringType, speechOp, new FieldDTO("modelPath", "Model identifier", stringType)));
        assertEquals(OperationInput.FieldAffordance.LONG_TEXT,
            OperationInput.classifyField(stringType, speechOp, new FieldDTO("filePath", "Notes", stringType)));

        onFxThread(() -> {
            var input = new OperationInput();

            input.show(ocrOp.inputType(), ocrOp);
            assertTrue(hasButton(input, "Choose file…"));
            assertTrue(hasButton(input, "Paste image"));
            assertFalse(findAll(input, ImageView.class).isEmpty());
            assertFalse(findAll(input, TextField.class).isEmpty());

            input.show(docExtractOp.inputType(), docExtractOp);
            assertTrue(hasButton(input, "Choose file…"));

            input.show(docRoutineOp.inputType(), docRoutineOp);
            assertTrue(hasButton(input, "Choose file…"));

            input.show(speechOp.inputType(), speechOp);
            assertTrue(hasButton(input, "Choose file…"));
            assertTrue(hasButton(input, "Record WAV"));
            assertTrue(hasButton(input, "Choose folder…"));

            input.show(extractOp.inputType(), extractOp);
            assertTrue(hasButton(input, "Load text…"));
            assertFalse(findAll(input, TextArea.class).isEmpty());

            // Generic java.nio.file.Path supports both file and folder browsing.
            input.show(scalar("java.nio.file.Path"));
            assertTrue(hasButton(input, "Choose file…"));
            assertTrue(hasButton(input, "Choose folder…"));
            return null;
        });
    }

    @Test
    void inputMediaSupportEncodesPngWritesWavReadsUtf8AndCleansUnsubmittedTempFiles() throws Exception {
        // 1. PNG encoding from JavaFX WritableImage
        Path pngPath = onFxThread(() -> {
            WritableImage img = new WritableImage(4, 3);
            PixelWriter pw = img.getPixelWriter();
            for (int y = 0; y < 3; y++) {
                for (int x = 0; x < 4; x++) {
                    pw.setColor(x, y, Color.rgb(30, 120, 210));
                }
            }
            try {
                return InputMediaSupport.encodeImageToTempPng(img);
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        });
        Path wavPath = Files.createTempFile("escoria-test-wav-", ".wav");
        Path utf8Path = Files.createTempFile("escoria-test-utf8-", ".txt");
        Path tempA = Files.createTempFile("escoria-media-a-", ".png");
        Path tempB = Files.createTempFile("escoria-media-b-", ".png");
        Path tempC = Files.createTempFile("escoria-media-c-", ".wav");
        try {
            assertTrue(Files.isRegularFile(pngPath));
            BufferedImage readBack = ImageIO.read(pngPath.toFile());
            assertNotNull(readBack);
            assertEquals(4, readBack.getWidth());
            assertEquals(3, readBack.getHeight());
            int argb = readBack.getRGB(0, 0);
            assertEquals(30, (argb >> 16) & 0xFF);
            assertEquals(120, (argb >> 8) & 0xFF);
            assertEquals(210, argb & 0xFF);

            assertThrows(IllegalArgumentException.class, () -> InputMediaSupport.encodeImageToTempPng(null));

            // 2. WAV writing and AudioSystem format validation
            byte[] silence = new byte[1600 * 2]; // 0.1s at 16 kHz 16-bit mono
            InputMediaSupport.writePcmToWav(silence, wavPath);
            try (AudioInputStream ais = AudioSystem.getAudioInputStream(wavPath.toFile())) {
                AudioFormat fmt = ais.getFormat();
                assertEquals(16_000f, fmt.getSampleRate(), 0.01f);
                assertEquals(16, fmt.getSampleSizeInBits());
                assertEquals(1, fmt.getChannels());
                assertEquals(1600L, ais.getFrameLength());
            }

            // 3. UTF-8 text reading
            String expected = "Invoice €42.50 — line1\nline2 αβγ";
            Files.writeString(utf8Path, expected, StandardCharsets.UTF_8);
            assertEquals(expected, InputMediaSupport.readUtf8Text(utf8Path));
            assertThrows(IOException.class, () -> InputMediaSupport.readUtf8Text(utf8Path.resolve("missing.txt")));

            // 4. Temp file lifecycle: supersede unsubmitted, preserve submitted across dispose
            var support = new InputMediaSupport();
            Object imageFieldKey = new Object();
            Object audioFieldKey = new Object();
            support.registerTempFile(imageFieldKey, tempA);
            support.registerTempFile(imageFieldKey, tempB);
            assertFalse(Files.exists(tempA));
            assertTrue(Files.exists(tempB));

            support.registerTempFile(audioFieldKey, tempC);
            support.markSubmittedValues(Map.of("filePath", tempB.toString()));
            assertFalse(support.unsubmittedTempFiles().contains(tempB.toAbsolutePath().normalize()));
            assertTrue(support.unsubmittedTempFiles().contains(tempC.toAbsolutePath().normalize()));

            support.dispose();
            assertTrue(Files.exists(tempB), "Submitted temp file must stay readable for Core");
            assertFalse(Files.exists(tempC), "Unsubmitted temp file must be cleaned up on dispose");
        } finally {
            Files.deleteIfExists(pngPath);
            Files.deleteIfExists(wavPath);
            Files.deleteIfExists(utf8Path);
            Files.deleteIfExists(tempA);
            Files.deleteIfExists(tempB);
            Files.deleteIfExists(tempC);
        }
    }

    @Test
    void collectionMoveDuplicateRemoveClearAndBulkParseForStringsDoublesAndFloatArray() {
        TypeDTO stringList = listOf(scalar("java.lang.String"));
        TypeDTO doubleList = listOf(scalar("java.lang.Double"));
        TypeDTO floatArray = arrayOf("float[]", scalar("float"));

        // Bulk parse checks
        assertEquals(List.of("alpha", "beta", "gamma"),
            OperationInput.parseBulkDrafts("alpha\nbeta\n\ngamma", stringList, scalar("java.lang.String")));
        assertEquals(List.of("one", "two"),
            OperationInput.parseBulkDrafts("[\"one\", \"two\"]", stringList, scalar("java.lang.String")));
        assertEquals(List.of("1.5", "2.25", "3.0", "4.5"),
            OperationInput.parseBulkDrafts("1.5, 2.25\n3.0 4.5", doubleList, scalar("java.lang.Double")));
        assertEquals(List.of("0.1", "0.2", "0.3"),
            OperationInput.parseBulkDrafts("[0.1, 0.2, 0.3]", floatArray, scalar("float")));
        assertThrows(IllegalArgumentException.class,
            () -> OperationInput.parseBulkDrafts("0.1, nope", floatArray, scalar("float")));

        onFxThread(() -> {
            var input = new OperationInput();
            input.show(stringList);

            findButton(input, "Add element").fire();
            findButton(input, "Add element").fire();
            List<TextInputControl> editors = findAll(input, TextInputControl.class).stream()
                .filter(c -> c.getPromptText() == null || !c.getPromptText().contains("Enter one item per line"))
                .toList();
            editors.get(0).setText("first");
            editors.get(1).setText("second");

            // Move second item up -> ["second", "first"]
            List<Button> upButtons = findAll(input, Button.class).stream()
                .filter(b -> "↑".equals(b.getText()))
                .toList();
            assertTrue(upButtons.get(0).isDisabled());
            assertFalse(upButtons.get(1).isDisabled());
            upButtons.get(1).fire();
            assertEquals(List.of("second", "first"), input.getValue());

            // Move first item down -> ["first", "second"]
            findAll(input, Button.class).stream()
                .filter(b -> "↓".equals(b.getText()))
                .findFirst().orElseThrow().fire();
            assertEquals(List.of("first", "second"), input.getValue());

            // Duplicate first item -> ["first", "first", "second"]
            findAll(input, Button.class).stream()
                .filter(b -> "Duplicate".equals(b.getText()))
                .findFirst().orElseThrow().fire();
            assertEquals(List.of("first", "first", "second"), input.getValue());

            // Remove second item -> ["first", "second"]
            findAll(input, Button.class).stream()
                .filter(b -> "Remove".equals(b.getText()))
                .toList().get(1).fire();
            assertEquals(List.of("first", "second"), input.getValue());

            // Use Add lines… -> Append
            findButton(input, "Add lines…").fire();
            TextArea bulkArea = findAll(input, TextArea.class).stream()
                .filter(TextArea::isVisible)
                .filter(ta -> ta.getPromptText() != null && ta.getPromptText().contains("Enter one item per line"))
                .findFirst().orElseThrow();
            bulkArea.setText("third\nfourth");
            findButton(input, "Append").fire();
            assertEquals(List.of("first", "second", "third", "fourth"), input.getValue());

            // Clear empties the collection
            findButton(input, "Clear").fire();
            assertEquals(List.of(), input.getValue());

            // VectorSimilarity float[] via Add lines… -> Replace
            TypeDTO vecInput = recordType("VectorSimilarity.Input", List.of(
                new FieldDTO("left", "", floatArray),
                new FieldDTO("right", "", floatArray)
            ));
            input.show(vecInput);
            List<Button> addLinesButtons = findAll(input, Button.class).stream()
                .filter(b -> "Add lines…".equals(b.getText()))
                .toList();
            assertEquals(2, addLinesButtons.size());
            addLinesButtons.get(0).fire();
            addLinesButtons.get(1).fire();
            List<TextArea> bulkAreas = findAll(input, TextArea.class).stream()
                .filter(ta -> ta.isVisible() && ta.getPromptText() != null && ta.getPromptText().contains("numbers"))
                .toList();
            bulkAreas.get(0).setText("[1.0, 2.5]");
            bulkAreas.get(1).setText("3.0 4.0");
            List<Button> replaceButtons = findAll(input, Button.class).stream()
                .filter(b -> "Replace".equals(b.getText()))
                .toList();
            replaceButtons.get(0).fire();
            replaceButtons.get(1).fire();

            @SuppressWarnings("unchecked")
            var vecMap = (Map<String, Object>) input.getValue();
            assertEquals(List.of(1.0f, 2.5f), vecMap.get("left"));
            assertEquals(List.of(3.0f, 4.0f), vecMap.get("right"));
            return null;
        });
    }

    @Test
    void structuredRecordCollectionEditingForLabeledTextAndPairWeightWithFriendlyNumericValidation() {
        TypeDTO stringType = scalar("java.lang.String");
        TypeDTO labeledTextList = listOf(recordType("LabeledText", List.of(
            new FieldDTO("text", "", stringType),
            new FieldDTO("label", "", stringType)
        )));
        TypeDTO pairWeightList = listOf(recordType("PairWeight", List.of(
            new FieldDTO("left", "", stringType),
            new FieldDTO("right", "", stringType),
            new FieldDTO("weight", "", scalar("double"))
        )));

        onFxThread(() -> {
            var input = new OperationInput();

            // LabeledText collection
            input.show(labeledTextList);
            findButton(input, "Add element").fire();
            assertTrue(findAll(input, Label.class).stream().anyMatch(l -> "#1".equals(l.getText())));
            List<TextInputControl> ltFields = findAll(input, TextInputControl.class);
            ltFields.get(0).setText("Invoice overdue");
            ltFields.get(1).setText("billing");
            assertEquals(List.of(Map.of("text", "Invoice overdue", "label", "billing")), input.getValue());

            // PairWeight collection + friendly numeric validation
            input.show(pairWeightList);
            findButton(input, "Add element").fire();
            List<TextInputControl> pwFields = findAll(input, TextInputControl.class);
            pwFields.get(0).setText("task-a");
            pwFields.get(1).setText("worker-1");
            pwFields.get(2).setText("not-a-number");

            var err = assertThrows(IllegalArgumentException.class, input::getValue);
            assertTrue(err.getMessage().contains("Element 1: weight: Enter a valid number."),
                () -> "Unexpected error message: " + err.getMessage());

            pwFields.get(2).setText("0.85");
            assertEquals(List.of(Map.of("left", "task-a", "right", "worker-1", "weight", 0.85)), input.getValue());
            return null;
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"clear", "show", "dispose"})
    void queuedAudioCompletionDiscardedAndTempWavCleanedOnInvalidation(String invalidationAction) throws Exception {
        TypeDTO stringType = scalar("java.lang.String");
        OperationDTO speechOp = new OperationDTO(
            "escoria.operations.audio.SpeechRecognize",
            "Speech Recognize",
            "Transcribe a WAV audio file.",
            recordType("SpeechRecognize.Input", List.of(
                new FieldDTO("filePath", "Path to audio WAV file", stringType),
                new FieldDTO("modelPath", "Path to Vosk model directory", stringType)
            )),
            stringType,
            List.of()
        );
        Path tempWav = Files.createTempFile("escoria-race-test-", ".wav");
        InputMediaSupport.writePcmToWav(new byte[320], tempWav);
        var callbackInvoked = new AtomicBoolean(false);

        try {
            var state = onFxThread(() -> {
                var input = new OperationInput();
                input.show(speechOp.inputType(), speechOp);
                TextInputControl oldField = findAll(input, TextInputControl.class).getFirst();

                InputMediaSupport media = input.mediaSupport();
                long epochBefore = media.invalidationEpoch();
                var session = media.createSession(new Object(), null);

                // Queue completion onto FX thread, then invalidate before the queued callback executes.
                media.queueCompletedRecording(session, tempWav, wav -> {
                    callbackInvoked.set(true);
                    oldField.setText(wav.toAbsolutePath().toString());
                });

                switch (invalidationAction) {
                    case "clear" -> input.clear();
                    case "show" -> input.show(speechOp.inputType(), speechOp);
                    case "dispose" -> media.dispose();
                    default -> throw new IllegalArgumentException(invalidationAction);
                }
                assertTrue(media.invalidationEpoch() > epochBefore);
                return new Object[] {input, oldField};
            });

            // Flush queued Platform.runLater callbacks on FX thread.
            onFxThread(() -> {
                OperationInput input = (OperationInput) state[0];
                TextInputControl oldField = (TextInputControl) state[1];
                assertFalse(callbackInvoked.get(),
                    "Stale completion callback must not execute after " + invalidationAction);
                assertEquals("", oldField.getText());
                for (TextInputControl currentField : findAll(input, TextInputControl.class)) {
                    assertEquals("", currentField.getText());
                }
                assertFalse(input.mediaSupport().unsubmittedTempFiles()
                    .contains(tempWav.toAbsolutePath().normalize()));
                return null;
            });

            assertFalse(Files.exists(tempWav), "Stale temp WAV file must be deleted after " + invalidationAction);
        } finally {
            Files.deleteIfExists(tempWav);
        }
    }
}
