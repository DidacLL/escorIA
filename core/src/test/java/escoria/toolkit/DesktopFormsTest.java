package escoria.toolkit;

import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.EventQueue;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import javax.swing.AbstractButton;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JScrollPane;
import javax.swing.JSlider;
import javax.swing.JTextArea;
import javax.swing.JTextField;

import escoria.core.Core;
import escoria.protocol.ApplicationPaths;
import escoria.core.Operation;
import escoria.core.RoutineCompiler;
import escoria.core.Run;
import escoria.protocol.RoutineSource;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("local")
class DesktopFormsTest {

    private static final Color ERROR_COLOR = new Color(180, 35, 24);

    enum Mode { FAST, SAFE, THOROUGH }

    enum EmptyMode {}

    public record PromptResult(String name, int priority, Mode mode, boolean confirmed) {}

    @Test
    void builderRequiresEdtAndPromptEnforcesGuards() throws Exception {
        var builder = DesktopForms.builder();
        builder.text("Name");

        assertThrows(IllegalStateException.class, builder::build);
        assertThrows(IllegalStateException.class, () -> builder.build(v -> "mapped"));
        assertThrows(NullPointerException.class, () -> builder.build(null));

        assertThrows(NullPointerException.class, () -> new DesktopForms.Form<>(null, () -> "ok"));
        assertThrows(NullPointerException.class, () -> new DesktopForms.Form<>(new JPanel(), null));

        assertThrows(NullPointerException.class,
            () -> DesktopForms.prompt("Title", null, () -> new DesktopForms.Form<>(new JPanel(), () -> "ok")));
        assertThrows(NullPointerException.class,
            () -> DesktopForms.prompt("Title", Duration.ofSeconds(1), null));
        assertThrows(IllegalArgumentException.class,
            () -> DesktopForms.prompt("Title", Duration.ZERO, () -> new DesktopForms.Form<>(new JPanel(), () -> "ok")));
        assertThrows(IllegalArgumentException.class,
            () -> DesktopForms.prompt("Title", Duration.ofMillis(-10), () -> new DesktopForms.Form<>(new JPanel(), () -> "ok")));

        assertThrows(NullPointerException.class, () -> builder.prompt("Title", null));
        assertThrows(NullPointerException.class, () -> builder.prompt("Title", Duration.ofSeconds(1), null));
        assertThrows(IllegalArgumentException.class, () -> builder.prompt("Title", Duration.ZERO));

        if (GraphicsEnvironment.isHeadless()) {
            assertThrows(UnsupportedOperationException.class,
                () -> DesktopForms.prompt("Title", Duration.ofSeconds(1),
                    () -> new DesktopForms.Form<>(new JPanel(), () -> "ok")));
            assertThrows(UnsupportedOperationException.class,
                () -> builder.prompt("Title", Duration.ofSeconds(1)));
        }

        onEdt(() -> {
            assertThrows(IllegalStateException.class,
                () -> DesktopForms.prompt("Title", Duration.ofSeconds(1),
                    () -> new DesktopForms.Form<>(new JPanel(), () -> "ok")));
            assertThrows(IllegalStateException.class,
                () -> builder.prompt("Title", Duration.ofSeconds(1)));
        });
    }

    @Test
    void buildInstantiatesNoDialogsOrFileChoosersSupportsEmptyFormAndSnapshotsState() throws Exception {
        onEdt(() -> {
            var emptyBuilder = DesktopForms.builder()
                .note("Read-only instructions")
                .component(() -> new JLabel("Auxiliary"))
                .component("Status", () -> new JLabel("Ready"));

            Set<Window> before = new HashSet<>(Arrays.asList(Window.getWindows()));
            DesktopForms.Form<DesktopForms.Values> emptyForm = emptyBuilder.build();
            Set<Window> after = new HashSet<>(Arrays.asList(Window.getWindows()));
            assertEquals(before, after);
            assertNull(findFirst(emptyForm.content(), JFileChooser.class));
            assertNull(findFirst(emptyForm.content(), JDialog.class));

            DesktopForms.Values emptyValues = emptyForm.answer().get();
            assertEquals(0, emptyValues.size());

            var foreignField = DesktopForms.builder().text("Foreign");
            assertFalse(emptyValues.contains(foreignField));
            assertFalse(emptyValues.contains(null));
            assertThrows(IllegalArgumentException.class, () -> emptyValues.get(foreignField));
            assertThrows(IllegalArgumentException.class, () -> emptyValues.get(null));

            var noteArea = findFirst(emptyForm.content(), JTextArea.class);
            assertNotNull(noteArea);
            assertFalse(noteArea.isEditable());
            assertFalse(noteArea.isFocusable());

            var builder = DesktopForms.builder();
            var nameField = builder.text("Name", "initial");
            builder.path("Location");

            DesktopForms.Form<DesktopForms.Values> form1 = builder.build();
            assertNull(findFirst(form1.content(), JFileChooser.class));
            assertNull(findFirst(form1.content(), JDialog.class));

            // Mutate builder after form1 is built; form1 must stay isolated from subsequent changes.
            nameField.required();
            var extraField = builder.integer("Extra", 42);
            DesktopForms.Form<DesktopForms.Values> form2 = builder.build();

            var input1 = assertInstanceOf(JTextField.class, controlForLabel(form1.content(), "Name"));
            var input2 = assertInstanceOf(JTextField.class, controlForLabel(form2.content(), "Name"));
            input1.setText("   ");
            input2.setText("second");

            var pathInput1 = findFirst(controlForLabel(form1.content(), "Location"), JTextField.class);
            var pathInput2 = findFirst(controlForLabel(form2.content(), "Location"), JTextField.class);
            pathInput1.setText("a.txt");
            pathInput2.setText("b.txt");

            DesktopForms.Values values1 = assertDoesNotThrow(() -> form1.answer().get());
            assertEquals("   ", values1.get(nameField));
            assertFalse(values1.contains(extraField));

            DesktopForms.Values values2 = form2.answer().get();
            assertEquals("second", values2.get(nameField));
            assertEquals(42, values2.get(extraField));

            var nullMappedForm = emptyBuilder.build(v -> null);
            assertThrows(NullPointerException.class, () -> nullMappedForm.answer().get());
        });
    }

    @Test
    void textTextAreaAndSecretValidationAndTrimOrdering() throws Exception {
        assertThrows(IllegalArgumentException.class, () -> DesktopForms.builder().textArea("Notes", 0));

        onEdt(() -> {
            var builder = DesktopForms.builder();
            var name = builder.text("Name").trimmed().required()
                .validate(s -> s.length() >= 3, "Name must be at least 3 chars.");
            var bio = builder.textArea("Bio", "  hello  ", 3).trimmed().required();
            var secret = builder.secret("Token").trimmed().required()
                .validate(s -> s.length() >= 12, "Token must be at least 12 characters.")
                .validate(s -> {
                    if (!s.startsWith("tok_")) {
                        throw new IllegalArgumentException("Token prefix is invalid.");
                    }
                });

            DesktopForms.Form<DesktopForms.Values> form = builder.build();
            var nameInput = assertInstanceOf(JTextField.class, controlForLabel(form.content(), "Name"));
            var bioScroll = assertInstanceOf(JScrollPane.class, controlForLabel(form.content(), "Bio"));
            var bioInput = assertInstanceOf(JTextArea.class, bioScroll.getViewport().getView());
            var secretInput = assertInstanceOf(JPasswordField.class, controlForLabel(form.content(), "Token"));

            // Trimming runs before required(), so spaces alone fail required().
            nameInput.setText("   ");
            secretInput.setText("tok_long_enough_value");
            var requiredErr = assertThrows(IllegalArgumentException.class, () -> form.answer().get());
            assertEquals("Name is required.", requiredErr.getMessage());

            // Secret validation error must never echo the entered secret text.
            nameInput.setText("  Ada  ");
            String sensitive = "s3cr3t-val";
            secretInput.setText(sensitive);
            var secretLengthErr = assertThrows(IllegalArgumentException.class, () -> form.answer().get());
            assertEquals("Token must be at least 12 characters.", secretLengthErr.getMessage());
            assertFalse(secretLengthErr.getMessage().contains(sensitive));

            String sensitiveWrongPrefix = "secret-without-prefix-999";
            secretInput.setText(sensitiveWrongPrefix);
            var secretPrefixErr = assertThrows(IllegalArgumentException.class, () -> form.answer().get());
            assertEquals("Token prefix is invalid.", secretPrefixErr.getMessage());
            assertFalse(secretPrefixErr.getMessage().contains(sensitiveWrongPrefix));

            secretInput.setText("  tok_valid_12345  ");
            DesktopForms.Values values = form.answer().get();
            assertEquals("Ada", values.get(name));
            assertEquals("hello", values.get(bio));
            assertEquals("tok_valid_12345", values.get(secret));
        });
    }

    @Test
    void integerAndOptionalIntegerParsingBoundsAndValidation() throws Exception {
        var b = DesktopForms.builder();
        assertThrows(IllegalArgumentException.class, () -> b.integer("X").range(10, 5));
        assertThrows(IllegalArgumentException.class, () -> b.integer("X").min(5).max(3));
        assertThrows(IllegalArgumentException.class, () -> b.integer("X").max(3).min(5));
        assertThrows(IllegalArgumentException.class, () -> b.optionalInteger("Y").range(4, 1));

        onEdt(() -> {
            var builder = DesktopForms.builder();
            var port = builder.integer("Port").range(1024, 65535)
                .validate(p -> p % 2 == 0, "Port must be even.");
            var retries = builder.optionalInteger("Retries").min(0).max(5)
                .validate(opt -> opt.isEmpty() || opt.get() != 3, "Retries cannot be 3.");

            DesktopForms.Form<DesktopForms.Values> form = builder.build();
            var portInput = assertInstanceOf(JTextField.class, controlForLabel(form.content(), "Port"));
            var retriesInput = assertInstanceOf(JTextField.class, controlForLabel(form.content(), "Retries"));

            portInput.setText("   ");
            assertEquals("Port is required.",
                assertThrows(IllegalArgumentException.class, () -> form.answer().get()).getMessage());

            portInput.setText("12.5");
            assertEquals("Port must be a whole number.",
                assertThrows(IllegalArgumentException.class, () -> form.answer().get()).getMessage());

            portInput.setText("80");
            assertEquals("Port must be at least 1024.",
                assertThrows(IllegalArgumentException.class, () -> form.answer().get()).getMessage());

            portInput.setText("70000");
            assertEquals("Port must be at most 65535.",
                assertThrows(IllegalArgumentException.class, () -> form.answer().get()).getMessage());

            portInput.setText("8081");
            assertEquals("Port must be even.",
                assertThrows(IllegalArgumentException.class, () -> form.answer().get()).getMessage());

            portInput.setText("  8080  ");
            retriesInput.setText("   ");
            DesktopForms.Values emptyOpt = form.answer().get();
            assertEquals(8080, emptyOpt.get(port));
            assertEquals(Optional.empty(), emptyOpt.get(retries));

            retriesInput.setText("3");
            assertEquals("Retries cannot be 3.",
                assertThrows(IllegalArgumentException.class, () -> form.answer().get()).getMessage());

            retriesInput.setText(" 4 ");
            DesktopForms.Values filledOpt = form.answer().get();
            assertEquals(Optional.of(4), filledOpt.get(retries));
        });
    }

    @Test
    void decimalAndOptionalDecimalParsingBoundsAndNonFiniteRejection() throws Exception {
        var b = DesktopForms.builder();
        assertThrows(IllegalArgumentException.class, () -> b.decimal("Bad", Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> b.decimal("Bad", Double.POSITIVE_INFINITY));
        assertThrows(IllegalArgumentException.class, () -> b.decimal("Bad").min(Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> b.decimal("Bad").max(Double.NEGATIVE_INFINITY));
        assertThrows(IllegalArgumentException.class, () -> b.decimal("Bad").range(2.0, 1.0));
        assertThrows(IllegalArgumentException.class, () -> b.optionalDecimal("BadOpt").min(Double.POSITIVE_INFINITY));

        onEdt(() -> {
            var builder = DesktopForms.builder();
            var weight = builder.decimal("Weight").range(0.5, 10.0)
                .validate(w -> {
                    if (w == 5.0) throw new IllegalArgumentException("Weight cannot be 5.0.");
                });
            var threshold = builder.optionalDecimal("Threshold").min(0.0).max(1.0)
                .validate(opt -> opt.isEmpty() || opt.get() > 0.1, "Threshold must exceed 0.1.");

            DesktopForms.Form<DesktopForms.Values> form = builder.build();
            var weightInput = assertInstanceOf(JTextField.class, controlForLabel(form.content(), "Weight"));
            var thresholdInput = assertInstanceOf(JTextField.class, controlForLabel(form.content(), "Threshold"));

            weightInput.setText("NaN");
            assertEquals("Weight must be a finite number.",
                assertThrows(IllegalArgumentException.class, () -> form.answer().get()).getMessage());

            weightInput.setText("Infinity");
            assertEquals("Weight must be a finite number.",
                assertThrows(IllegalArgumentException.class, () -> form.answer().get()).getMessage());

            weightInput.setText("0.1");
            assertEquals("Weight must be at least 0.5.",
                assertThrows(IllegalArgumentException.class, () -> form.answer().get()).getMessage());

            weightInput.setText("5.0");
            assertEquals("Weight cannot be 5.0.",
                assertThrows(IllegalArgumentException.class, () -> form.answer().get()).getMessage());

            weightInput.setText("  2.5 ");
            thresholdInput.setText("");
            DesktopForms.Values withoutThreshold = form.answer().get();
            assertEquals(2.5, withoutThreshold.get(weight));
            assertEquals(Optional.empty(), withoutThreshold.get(threshold));

            thresholdInput.setText("0.05");
            assertEquals("Threshold must exceed 0.1.",
                assertThrows(IllegalArgumentException.class, () -> form.answer().get()).getMessage());

            thresholdInput.setText(" 0.75 ");
            assertEquals(Optional.of(0.75), form.answer().get().get(threshold));
        });
    }

    @Test
    void flagChoiceAndMultiChoiceValidationAndOrdering() throws Exception {
        var b = DesktopForms.builder();
        assertThrows(NullPointerException.class, () -> b.choice("C", (List<String>) null));
        assertThrows(IllegalArgumentException.class, () -> b.choice("C", List.<String>of()));
        assertThrows(IllegalArgumentException.class, () -> b.choice("C", List.of("A", "B"), "Z"));
        assertThrows(IllegalArgumentException.class, () -> b.choice("E", EmptyMode.class));
        assertThrows(IllegalArgumentException.class, () -> b.multiChoice("M", List.<String>of()));
        assertThrows(IllegalArgumentException.class, () -> b.multiChoice("M", List.of("A", "B"), List.of("C")));
        assertThrows(IllegalArgumentException.class, () -> b.multiChoice("M", List.of("A", "B")).minSelected(-1));
        assertThrows(IllegalArgumentException.class, () -> b.multiChoice("M", List.of("A", "B")).minSelected(3));

        onEdt(() -> {
            var builder = DesktopForms.builder();
            var enabled = builder.flag("Enable feature", false)
                .validate(flag -> flag, "Feature must be enabled.");
            var mode = builder.choice("Mode", Mode.class, Mode.SAFE)
                .display(m -> "Mode:" + m.name())
                .validate(m -> m != Mode.FAST, "FAST mode is disallowed.");
            var tags = builder.multiChoice("Tags", List.of("alpha", "beta", "gamma"))
                .minSelected(2)
                .display(String::toUpperCase);
            var many = builder.multiChoice("Many", List.of("1", "2", "3", "4", "5", "6", "7"), List.of("7", "1"));

            DesktopForms.Form<DesktopForms.Values> form = builder.build();
            var flagBox = findCheckBox(form.content(), "Enable feature");
            var modeCombo = assertInstanceOf(JComboBox.class, controlForLabel(form.content(), "Mode"));
            var tagsPanel = assertInstanceOf(JPanel.class, controlForLabel(form.content(), "Tags"));
            assertInstanceOf(JScrollPane.class, controlForLabel(form.content(), "Many"));

            assertEquals("Feature must be enabled.",
                assertThrows(IllegalArgumentException.class, () -> form.answer().get()).getMessage());

            flagBox.setSelected(true);
            modeCombo.setSelectedItem(Mode.FAST);
            assertEquals("FAST mode is disallowed.",
                assertThrows(IllegalArgumentException.class, () -> form.answer().get()).getMessage());

            modeCombo.setSelectedItem(Mode.THOROUGH);
            assertEquals("Tags requires at least 2 selections.",
                assertThrows(IllegalArgumentException.class, () -> form.answer().get()).getMessage());

            // Select in reverse order; returned list must preserve option declaration order.
            findCheckBox(tagsPanel, "GAMMA").setSelected(true);
            findCheckBox(tagsPanel, "ALPHA").setSelected(true);

            DesktopForms.Values values = form.answer().get();
            assertTrue(values.get(enabled));
            assertEquals(Mode.THOROUGH, values.get(mode));
            assertEquals(List.of("alpha", "gamma"), values.get(tags));
            assertEquals(List.of("1", "7"), values.get(many));
        });
    }

    @Test
    void pathAndOptionalPathValidationModes(@TempDir Path tempDir) throws Exception {
        Path existingFile = Files.writeString(tempDir.resolve("sample.txt"), "data");
        Path existingDir = Files.createDirectory(tempDir.resolve("subdir"));
        Path missingPath = tempDir.resolve("missing.txt");

        onEdt(() -> {
            var builder = DesktopForms.builder();
            var requiredFile = builder.path("Input File").filesOnly().existing();
            var outputDir = builder.path("Output Dir", existingDir).directoriesOnly().existing();
            var optionalAny = builder.optionalPath("Optional File").filesOnly()
                .validate(opt -> opt.isEmpty() || opt.get().getFileName().toString().endsWith(".txt"),
                    "Optional File must end with .txt.");

            DesktopForms.Form<DesktopForms.Values> form = builder.build();
            var reqFileInput = findFirst(controlForLabel(form.content(), "Input File"), JTextField.class);
            var outDirInput = findFirst(controlForLabel(form.content(), "Output Dir"), JTextField.class);
            var optInput = findFirst(controlForLabel(form.content(), "Optional File"), JTextField.class);

            reqFileInput.setText("   ");
            assertEquals("Input File is required.",
                assertThrows(IllegalArgumentException.class, () -> form.answer().get()).getMessage());

            reqFileInput.setText("bad\0path");
            assertEquals("Input File must be a valid path.",
                assertThrows(IllegalArgumentException.class, () -> form.answer().get()).getMessage());

            reqFileInput.setText(missingPath.toString());
            assertEquals("Input File must be an existing file.",
                assertThrows(IllegalArgumentException.class, () -> form.answer().get()).getMessage());

            reqFileInput.setText(existingDir.toString());
            assertEquals("Input File must be an existing file.",
                assertThrows(IllegalArgumentException.class, () -> form.answer().get()).getMessage());

            reqFileInput.setText(existingFile.toString());
            outDirInput.setText(existingFile.toString());
            assertEquals("Output Dir must be an existing directory.",
                assertThrows(IllegalArgumentException.class, () -> form.answer().get()).getMessage());

            outDirInput.setText(existingDir.toString());
            optInput.setText("   ");
            DesktopForms.Values values = form.answer().get();
            assertEquals(existingFile, values.get(requiredFile));
            assertEquals(existingDir, values.get(outputDir));
            assertEquals(Optional.empty(), values.get(optionalAny));

            optInput.setText(existingDir.toString());
            assertEquals("Optional File must be a file path, not a directory.",
                assertThrows(IllegalArgumentException.class, () -> form.answer().get()).getMessage());

            optInput.setText(tempDir.resolve("report.csv").toString());
            assertEquals("Optional File must end with .txt.",
                assertThrows(IllegalArgumentException.class, () -> form.answer().get()).getMessage());

            Path futureTxt = tempDir.resolve("report.txt");
            optInput.setText(futureTxt.toString());
            assertEquals(Optional.of(futureTxt), form.answer().get().get(optionalAny));
        });
    }

    @Test
    void customFieldAndCrossFieldValidation() throws Exception {
        onEdt(() -> {
            var returnNull = new AtomicBoolean(true);
            var builder = DesktopForms.builder();
            var slider = builder.custom("Level", () -> new JSlider(0, 10, 4),
                    s -> returnNull.get() ? null : s.getValue())
                .validate(v -> v >= 2, "Level must be at least 2.");
            var cap = builder.integer("Cap", 5);
            builder.validate(values -> {
                if (values.get(slider) > values.get(cap)) {
                    throw new IllegalArgumentException("Level cannot exceed Cap.");
                }
            });

            DesktopForms.Form<DesktopForms.Values> form = builder.build();
            assertEquals("Level is required.",
                assertThrows(IllegalArgumentException.class, () -> form.answer().get()).getMessage());

            returnNull.set(false);
            var sliderComp = assertInstanceOf(JSlider.class, controlForLabel(form.content(), "Level"));
            sliderComp.setValue(8);
            assertEquals("Level cannot exceed Cap.",
                assertThrows(IllegalArgumentException.class, () -> form.answer().get()).getMessage());

            sliderComp.setValue(4);
            DesktopForms.Values values = form.answer().get();
            assertEquals(4, values.get(slider));
            assertEquals(5, values.get(cap));

            var brokenBuilder = DesktopForms.builder();
            brokenBuilder.custom("Broken", () -> null, c -> "x");
            assertThrows(NullPointerException.class, brokenBuilder::build);
        });
    }

    @Test
    void clampSizeEnforcesMinimumWidthAndBounds() {
        assertThrows(NullPointerException.class, () -> DesktopForms.clampSize(null, new Rectangle(0, 0, 1000, 800)));
        assertThrows(NullPointerException.class, () -> DesktopForms.clampSize(new Dimension(400, 300), null));

        var desktop = new Rectangle(100, 50, 1600, 1000);
        assertEquals(new Dimension(360, 120), DesktopForms.clampSize(new Dimension(180, 120), desktop));
        assertEquals(new Dimension(1360, 850), DesktopForms.clampSize(new Dimension(2400, 1800), desktop));

        var narrow = new Rectangle(0, 0, 300, 200);
        assertEquals(new Dimension(255, 170), DesktopForms.clampSize(new Dimension(400, 300), narrow));
    }

    @Test
    void interactiveDialogValidationRetentionAndRecovery() throws Exception {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(), "Requires desktop display");

        String title = "escoria-forms-validation-" + UUID.randomUUID();
        var builder = DesktopForms.builder();
        var name = builder.text("Name").trimmed().required();
        var port = builder.integer("Port", 80).range(1024, 65535);
        var backup = builder.integer("Backup Port", 8080).range(1024, 65535);
        builder.validate(v -> {
            if (v.get(port).equals(v.get(backup))) {
                throw new IllegalArgumentException(
                    "Backup Port must differ from Port; please pick two distinct ports so failover remains possible.");
            }
        });

        CompletableFuture<Optional<DesktopForms.Values>> future = CompletableFuture.supplyAsync(() -> {
            try {
                return builder.prompt(title, Duration.ofSeconds(15));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new RuntimeException(e);
            }
        });

        JDialog dialog = awaitDialog(title, Duration.ofSeconds(8));
        try {
            onEdt(() -> {
                assertTrue(dialog.isAlwaysOnTop());
                assertInstanceOf(JTextField.class, controlForLabel(dialog, "Name")).setText("   ");
                clickButton(dialog, "Submit");
            });

            onEdt(() -> {
                assertTrue(dialog.isDisplayable());
                assertTrue(dialog.isVisible());
                JTextArea banner = findErrorBanner(dialog);
                assertNotNull(banner);
                assertTrue(banner.isVisible());
                assertEquals("Name is required.", banner.getText());

                assertInstanceOf(JTextField.class, controlForLabel(dialog, "Name")).setText("  service-a  ");
                assertInstanceOf(JTextField.class, controlForLabel(dialog, "Port")).setText("8080");
                clickButton(dialog, "Submit");
            });

            onEdt(() -> {
                assertTrue(dialog.isDisplayable());
                assertTrue(dialog.isVisible());
                JTextArea banner = findErrorBanner(dialog);
                assertNotNull(banner);
                assertTrue(banner.isVisible());
                assertTrue(banner.getText().contains("Backup Port must differ from Port; please pick two distinct ports"));

                assertInstanceOf(JTextField.class, controlForLabel(dialog, "Backup Port")).setText("8081");
                clickButton(dialog, "Submit");
            });

            Optional<DesktopForms.Values> result = future.get(8, TimeUnit.SECONDS);
            assertTrue(result.isPresent());
            assertEquals("service-a", result.get().get(name));
            assertEquals(8080, result.get().get(port));
            assertEquals(8081, result.get().get(backup));
            awaitDisposed(dialog, Duration.ofSeconds(5));
        } finally {
            disposeQuietly(dialog);
        }
    }

    @Test
    void interactiveDialogCancellationAndTimeoutModes() throws Exception {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(), "Requires desktop display");

        assertCancelAction(dialog -> clickButton(dialog, "Cancel"));
        assertCancelAction(dialog -> {
            Component target = findFirst(dialog.getContentPane(), JTextField.class);
            if (target == null) target = dialog.getRootPane();
            target.dispatchEvent(new KeyEvent(
                target, KeyEvent.KEY_PRESSED, System.currentTimeMillis(), 0, KeyEvent.VK_ESCAPE, KeyEvent.CHAR_UNDEFINED));
        });
        assertCancelAction(dialog -> dialog.dispatchEvent(new WindowEvent(dialog, WindowEvent.WINDOW_CLOSING)));

        String timeoutTitle = "escoria-forms-timeout-" + UUID.randomUUID();
        var builder = DesktopForms.builder();
        builder.text("Waiting");
        CompletableFuture<Optional<DesktopForms.Values>> timedOut = CompletableFuture.supplyAsync(() -> {
            try {
                return builder.prompt(timeoutTitle, Duration.ofMillis(120));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new RuntimeException(e);
            }
        });
        assertEquals(Optional.empty(), timedOut.get(8, TimeUnit.SECONDS));
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (System.nanoTime() < deadline) {
            var remaining = new AtomicBoolean(false);
            onEdt(() -> {
                for (Window w : Window.getWindows()) {
                    if (w instanceof JDialog d && timeoutTitle.equals(d.getTitle()) && d.isDisplayable()) {
                        remaining.set(true);
                    }
                }
            });
            if (!remaining.get()) break;
            Thread.sleep(25);
        }
    }

    @Test
    void legacyFormRecordSubmitValidateAndCancel() throws Exception {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(), "Requires desktop display");

        String submitTitle = "escoria-legacy-submit-" + UUID.randomUUID();
        CompletableFuture<Optional<String>> submitFuture = CompletableFuture.supplyAsync(() -> {
            try {
                return DesktopForms.prompt(submitTitle, Duration.ofSeconds(15), () -> {
                    var panel = new JPanel();
                    var input = new JTextField("blank-err", 18);
                    panel.add(input);
                    return new DesktopForms.Form<>(panel, () -> {
                        String val = input.getText();
                        if ("blank-err".equals(val)) throw new IllegalArgumentException("   ");
                        if ("bad".equals(val)) throw new IllegalArgumentException("Custom failure");
                        return "ok:" + val;
                    });
                });
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new RuntimeException(e);
            }
        });

        JDialog dialog = awaitDialog(submitTitle, Duration.ofSeconds(8));
        try {
            onEdt(() -> {
                clickButton(dialog, "Submit");
                JTextArea banner = findErrorBanner(dialog);
                assertNotNull(banner);
                assertEquals("Check the form values.", banner.getText());

                findFirst(dialog, JTextField.class).setText("bad");
                clickButton(dialog, "Submit");
                assertEquals("Custom failure", banner.getText());

                findFirst(dialog, JTextField.class).setText("legacy");
                clickButton(dialog, "Submit");
            });
            assertEquals(Optional.of("ok:legacy"), submitFuture.get(8, TimeUnit.SECONDS));
            awaitDisposed(dialog, Duration.ofSeconds(5));
        } finally {
            disposeQuietly(dialog);
        }

        String cancelTitle = "escoria-legacy-cancel-" + UUID.randomUUID();
        CompletableFuture<Optional<String>> cancelFuture = CompletableFuture.supplyAsync(() -> {
            try {
                return DesktopForms.prompt(cancelTitle, Duration.ofSeconds(15), () -> {
                    var panel = new JPanel();
                    panel.add(new JTextField("unused", 12));
                    return new DesktopForms.Form<>(panel, () -> "never");
                });
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new RuntimeException(e);
            }
        });

        JDialog cancelDialog = awaitDialog(cancelTitle, Duration.ofSeconds(8));
        try {
            onEdt(() -> clickButton(cancelDialog, "Cancel"));
            assertEquals(Optional.empty(), cancelFuture.get(8, TimeUnit.SECONDS));
            awaitDisposed(cancelDialog, Duration.ofSeconds(5));
        } finally {
            disposeQuietly(cancelDialog);
        }
    }

    @Test
    @Tag("core")
    void coreOperationAndCompiledRoutineIntegration(@TempDir Path tempRoot) throws Exception {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(), "Requires desktop display");

        String javaExe = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        var command = List.of(
            javaExe,
            "-cp", System.getProperty("java.class.path"),
            "-Descoria.root=" + tempRoot.toAbsolutePath().normalize(),
            Probe.class.getName()
        );
        Process process = new ProcessBuilder(command)
            .redirectErrorStream(true)
            .start();

        CompletableFuture<String> outputFuture = CompletableFuture.supplyAsync(() -> {
            try {
                return new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            } catch (IOException failure) {
                return "Failed to read subprocess output: " + failure.getMessage();
            }
        });

        try {
            boolean finished = process.waitFor(30, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                process.waitFor(5, TimeUnit.SECONDS);
                throw new AssertionError("Core integration probe timed out.\nOutput:\n" + outputFuture.getNow("<pending>"));
            }
            String output = outputFuture.get(5, TimeUnit.SECONDS);
            assertEquals(0, process.exitValue(),
                "Core integration probe failed with exit code " + process.exitValue() + "\nOutput:\n" + output);
        } finally {
            if (process.isAlive()) {
                process.destroyForcibly();
            }
        }
    }

    public static final class PromptOperation extends Operation<String, PromptResult> {
        private final String dialogTitle;

        public PromptOperation(Core core, String dialogTitle) {
            super(core);
            this.dialogTitle = dialogTitle;
        }

        @Override
        protected PromptResult execute(String input, Consumer<PromptResult> output) {
            var builder = DesktopForms.builder();
            var name = builder.text("Name", input).trimmed().required();
            var priority = builder.integer("Priority", 1).range(1, 10);
            var mode = builder.choice("Mode", Mode.class, Mode.FAST);
            var confirmed = builder.flag("Confirmed", false);
            try {
                return builder.prompt(dialogTitle, Duration.ofSeconds(15), values ->
                    new PromptResult(values.get(name), values.get(priority), values.get(mode), values.get(confirmed)))
                    .orElseThrow(() -> new IllegalStateException("Operation form cancelled unexpectedly."));
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new RuntimeException(interrupted);
            }
        }
    }

    public static final class Probe {
        public static void main(String[] args) {
            int exitCode = 1;
            Core core = new Core(ApplicationPaths.ROOT);
            try {
                core.start();

                // 1. Run Operation subclass invoking DesktopForms.builder().prompt(..., mapper)
                String opTitle = "core-op-form-" + UUID.randomUUID();
                Run opRun = core.run(new PromptOperation(core, opTitle), "  initial-op  ");
                JDialog opDialog = awaitDialog(opTitle, Duration.ofSeconds(10));
                onEdt(() -> {
                    assertInstanceOf(JTextField.class, controlForLabel(opDialog, "Name")).setText("  updated-op  ");
                    assertInstanceOf(JTextField.class, controlForLabel(opDialog, "Priority")).setText("7");
                    assertInstanceOf(JComboBox.class, controlForLabel(opDialog, "Mode")).setSelectedItem(Mode.THOROUGH);
                    findCheckBox(opDialog, "Confirmed").setSelected(true);
                    clickButton(opDialog, "Submit");
                });
                PromptResult opResult = opRun.await();
                requireEqual(new PromptResult("updated-op", 7, Mode.THOROUGH, true), opResult, "PromptOperation result");
                awaitDisposed(opDialog, Duration.ofSeconds(5));

                // 2. Compile and run RoutineSource importing escoria.toolkit.DesktopForms
                Path compiledClasses = Path.of(System.getProperty("escoria.root")).resolve("isolated-classes");
                String routineName = "escoria.custom.InteractiveFormRoutine_" + UUID.randomUUID().toString().replace("-", "");
                String routineTitle = "core-routine-form-" + UUID.randomUUID();
                var compiler = new RoutineCompiler(core, compiledClasses);
                var source = new RoutineSource(
                    routineName,
                    "Interactive Form Routine",
                    "Collects typed form inputs",
                    null,
                    String.class.getName(),
                    String.class.getName(),
                    false,
                    List.of(
                        "escoria.toolkit.DesktopForms",
                        "java.time.Duration",
                        "java.util.List"
                    ),
                    List.of(),
                    """
                    var form = DesktopForms.builder();
                    var project = form.text("Project", input).trimmed().required();
                    var count = form.integer("Count", 1).range(1, 50);
                    var mode = form.choice("Mode", List.of("FAST", "SAFE"));
                    var publish = form.flag("Publish", false);
                    try {
                        var answer = form.prompt("%s", Duration.ofSeconds(15));
                        if (answer.isEmpty()) {
                            return "cancelled";
                        }
                        var values = answer.get();
                        return values.get(project) + ":" + (values.get(count) * 3)
                            + ":" + values.get(mode) + ":" + values.get(publish);
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        throw new RuntimeException(interrupted);
                    }
                    """.formatted(routineTitle)
                );
                var compilation = compiler.compile(source);
                if (!compilation.successful()) {
                    throw new AssertionError("Routine compilation failed: " + compilation.diagnostics());
                }

                try (var loader = new URLClassLoader(
                    new URL[] { compiledClasses.toUri().toURL() },
                    Probe.class.getClassLoader())) {
                    @SuppressWarnings("unchecked")
                    Class<? extends Operation<String, String>> routineType =
                        (Class<? extends Operation<String, String>>) Class.forName(routineName, true, loader);
                    Run routineRun = core.run(routineType, "seed");
                    JDialog routineDialog = awaitDialog(routineTitle, Duration.ofSeconds(10));
                    onEdt(() -> {
                        assertInstanceOf(JTextField.class, controlForLabel(routineDialog, "Project")).setText("  escoria  ");
                        assertInstanceOf(JTextField.class, controlForLabel(routineDialog, "Count")).setText("4");
                        assertInstanceOf(JComboBox.class, controlForLabel(routineDialog, "Mode")).setSelectedItem("SAFE");
                        findCheckBox(routineDialog, "Publish").setSelected(true);
                        clickButton(routineDialog, "Submit");
                    });
                    String routineResult = routineRun.await();
                    requireEqual("escoria:12:SAFE:true", routineResult, "Compiled Routine result");
                    awaitDisposed(routineDialog, Duration.ofSeconds(5));
                }

                exitCode = 0;
            } catch (Throwable failure) {
                failure.printStackTrace(System.err);
                exitCode = 1;
            } finally {
                core.stop();
            }
            System.exit(exitCode);
        }

        private static void requireEqual(Object expected, Object actual, String label) {
            if (!Objects.equals(expected, actual)) {
                throw new AssertionError(label + ": expected " + expected + " but got " + actual);
            }
        }
    }

    private static void assertCancelAction(Consumer<JDialog> triggerCancel) throws Exception {
        String title = "escoria-forms-cancel-" + UUID.randomUUID();
        var builder = DesktopForms.builder();
        builder.text("Item", "value");

        CompletableFuture<Optional<DesktopForms.Values>> future = CompletableFuture.supplyAsync(() -> {
            try {
                return builder.prompt(title, Duration.ofSeconds(15));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new RuntimeException(e);
            }
        });

        JDialog dialog = awaitDialog(title, Duration.ofSeconds(8));
        try {
            onEdt(() -> triggerCancel.accept(dialog));
            assertEquals(Optional.empty(), future.get(8, TimeUnit.SECONDS));
            awaitDisposed(dialog, Duration.ofSeconds(5));
        } finally {
            disposeQuietly(dialog);
        }
    }

    private static void onEdt(Runnable action) throws InterruptedException, InvocationTargetException {
        if (EventQueue.isDispatchThread()) {
            action.run();
        } else {
            EventQueue.invokeAndWait(action);
        }
    }

    private static JDialog awaitDialog(String title, Duration timeout) throws Exception {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (System.nanoTime() < deadline) {
            var found = new AtomicReference<JDialog>();
            onEdt(() -> {
                for (Window window : Window.getWindows()) {
                    if (window instanceof JDialog dialog && dialog.isShowing() && title.equals(dialog.getTitle())) {
                        found.set(dialog);
                        break;
                    }
                }
            });
            if (found.get() != null) {
                return found.get();
            }
            Thread.sleep(20);
        }
        throw new AssertionError("Timed out waiting for dialog: " + title);
    }

    private static void awaitDisposed(JDialog dialog, Duration timeout) throws Exception {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (System.nanoTime() < deadline) {
            var displayable = new AtomicBoolean(true);
            onEdt(() -> displayable.set(dialog.isDisplayable()));
            if (!displayable.get()) {
                return;
            }
            Thread.sleep(20);
        }
        throw new AssertionError("Dialog remained displayable after completion: " + dialog.getTitle());
    }

    private static void disposeQuietly(JDialog dialog) {
        if (dialog == null) return;
        try {
            onEdt(dialog::dispose);
        } catch (Exception ignored) {
            // Best-effort test cleanup.
        }
    }

    private static Component controlForLabel(Container root, String labelText) {
        for (JLabel label : findAll(root, JLabel.class)) {
            if (labelText.equals(label.getText()) && label.getLabelFor() != null) {
                return label.getLabelFor();
            }
        }
        throw new AssertionError("No labeled control found for: " + labelText);
    }

    private static JCheckBox findCheckBox(Container root, String text) {
        for (JCheckBox box : findAll(root, JCheckBox.class)) {
            if (text.equals(box.getText())) {
                return box;
            }
        }
        throw new AssertionError("No checkbox found with text: " + text);
    }

    private static void clickButton(Container root, String text) {
        for (JButton button : findAll(root, JButton.class)) {
            if (text.equals(button.getText())) {
                button.doClick();
                return;
            }
        }
        throw new AssertionError("No button found with text: " + text);
    }

    private static JTextArea findErrorBanner(JDialog dialog) {
        for (JTextArea area : findAll(dialog.getContentPane(), JTextArea.class)) {
            if (!area.isEditable() && !area.isFocusable() && ERROR_COLOR.equals(area.getForeground())) {
                return area;
            }
        }
        return null;
    }

    private static <T extends Component> T findFirst(Component root, Class<T> type) {
        List<T> all = findAll(root, type);
        return all.isEmpty() ? null : all.getFirst();
    }

    private static <T extends Component> List<T> findAll(Component root, Class<T> type) {
        var matches = new ArrayList<T>();
        collect(root, type, matches);
        return matches;
    }

    private static <T extends Component> void collect(Component node, Class<T> type, List<T> matches) {
        if (type.isInstance(node)) {
            matches.add(type.cast(node));
        }
        if (node instanceof Container container) {
            for (Component child : container.getComponents()) {
                collect(child, type, matches);
            }
        }
    }
}
