package escoria.proofs.cp3;

import escoria.proofs.cp3.OcrOverlayPane.PixelBox;
import escoria.proofs.cp3.OcrOverlayPane.ViewportRect;
import escoria.proofs.cp3.OcrOverlayPane.ViewportTransform;
import escoria.proofs.cp3.SampleInputs.CriteriaSpec;
import escoria.proofs.cp3.SampleInputs.DocumentSpec;
import escoria.proofs.cp3.SampleInputs.SampleInvocationInput;
import escoria.proofs.cp3.SampleInputs.TagEntry;
import escoria.proofs.cp3.ValueEditors.SampleInvocationInputEditor;
import javafx.animation.PauseTransition;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Bounds;
import javafx.geometry.Insets;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.stage.Stage;
import javafx.util.Duration;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

public class Cp3ValueEditorOverlayProofApp extends Application {

    @Override
    public void start(Stage stage) {
        AtomicReference<Throwable> uncaught = new AtomicReference<>();
        Thread.currentThread().setUncaughtExceptionHandler((t, e) -> uncaught.set(e));

        SampleInvocationInput initial = new SampleInvocationInput(
                new DocumentSpec(Path.of("C:\\escoria\\samples\\invoice.png"), Optional.empty()),
                new CriteriaSpec(new BigDecimal("0.75"), Map.of("invoice", 10L, "total", 25L)),
                List.of(new TagEntry("header", 1), new TagEntry("amount", 2))
        );

        SampleInvocationInputEditor editor = new SampleInvocationInputEditor(initial);
        ScrollPane formScroll = new ScrollPane(editor.getNode());
        formScroll.setFitToWidth(true);

        List<PixelBox> ocrBoxes = List.of(
                new PixelBox("HEADER", 100, 80, 200, 60, Color.CRIMSON),
                new PixelBox("TOTAL", 450, 320, 250, 140, Color.ROYALBLUE)
        );
        WritableImage syntheticImage = OcrOverlayPane.createSyntheticOcrImage(800, 600, ocrBoxes);

        OcrOverlayPane overlayPane = new OcrOverlayPane();
        overlayPane.setImageAndBoxes(syntheticImage, ocrBoxes);
        overlayPane.setStyle("-fx-background-color: #20242a; -fx-border-color: #6c757d;");
        overlayPane.setMinSize(400, 300);
        overlayPane.setPrefSize(400, 300);
        overlayPane.setMaxSize(400, 300);

        StackPane overlayHost = new StackPane(overlayPane);
        overlayHost.setPadding(new Insets(10));

        Tab formTab = new Tab("ValueEditor Form", formScroll);
        formTab.setClosable(false);
        Tab overlayTab = new Tab("OCR Overlay Scaling", overlayHost);
        overlayTab.setClosable(false);
        TabPane tabs = new TabPane(formTab, overlayTab);

        Label statusLabel = new Label("Initializing CP-3...");
        HBox header = new HBox(12, new Label("CP-3: Complex ValueEditor + ImageView/Canvas OCR Overlay"), statusLabel);
        header.setPadding(new Insets(8));

        BorderPane root = new BorderPane(tabs);
        root.setTop(header);

        Scene scene = new Scene(root, 1020, 780);
        stage.setTitle("escorIA CP-3 Proof — ValueEditor & OCR Overlay");
        stage.setScene(scene);
        stage.show();

        boolean interactive = getParameters().getRaw().contains("--interactive");

        PauseTransition step1 = new PauseTransition(Duration.millis(150));
        step1.setOnFinished(ev -> {
            try {
                runValueEditorAssertions(editor);
                tabs.getSelectionModel().select(overlayTab);

                // Resize stage 1: 400x300
                resizeOverlayAndVerify(stage, root, overlayPane, ocrBoxes, 400, 300, () -> {
                    // Resize stage 2: 960x600
                    resizeOverlayAndVerify(stage, root, overlayPane, ocrBoxes, 960, 600, () -> {
                        // Resize stage 3: 500x700
                        resizeOverlayAndVerify(stage, root, overlayPane, ocrBoxes, 500, 700, () -> {
                            assertTrue(uncaught.get() == null, "Unexpected uncaught exception: " + uncaught.get());
                            statusLabel.setText("ALL CP-3 ASSERTIONS PASSED");
                            System.out.println("CP3_ALL_PASSED=true");
                            if (!interactive) {
                                PauseTransition exitDelay = new PauseTransition(Duration.millis(250));
                                exitDelay.setOnFinished(e -> {
                                    stage.close();
                                    Platform.exit();
                                });
                                exitDelay.play();
                            }
                        }, uncaught, interactive, stage);
                    }, uncaught, interactive, stage);
                }, uncaught, interactive, stage);
            } catch (Throwable t) {
                t.printStackTrace();
                System.err.println("CP3_FAILED=" + t);
                if (!interactive) {
                    stage.close();
                    Platform.exit();
                    System.exit(1);
                }
            }
        });
        step1.play();
    }

    private static void runValueEditorAssertions(SampleInvocationInputEditor editor) {
        assertTrue(editor.validProperty().get(), "Initial ValueEditor state must be valid");
        assertTrue(editor.getValue().document().encodingHint().isEmpty(), "Initial Optional must be empty");
        assertTrue("0.75".equals(editor.getValue().criteria().threshold().toPlainString()), "Initial BigDecimal must be 0.75");

        // 1. Optional<String>: distinct absent (empty) vs present empty string ""
        editor.getEncodingEditor().getPresentCheck().setSelected(true);
        Optional<String> presentEmpty = editor.getValue().document().encodingHint();
        assertTrue(presentEmpty.isPresent() && "".equals(presentEmpty.get()),
                "Checked Optional with empty text must be Optional.of(\"\"), got " + presentEmpty);
        editor.getEncodingEditor().getPresentCheck().setSelected(false);
        assertTrue(editor.getValue().document().encodingHint().isEmpty(),
                "Unchecked Optional must be Optional.empty()");
        editor.getEncodingEditor().getPresentCheck().setSelected(true);
        ((ValueEditors.StringEditor) editor.getEncodingEditor().getInnerEditor()).getTextField().setText("UTF-8");
        assertTrue(Optional.of("UTF-8").equals(editor.getValue().document().encodingHint()),
                "Optional must reflect UTF-8");
        System.out.println("CP3_OPTIONAL_ASSERT=PASS (absent=Optional.empty vs presentEmpty=Optional[\"\"] vs present=Optional[UTF-8])");

        // 2. BigDecimal TextFormatter: intermediate "12." vs committed "12.50"
        editor.getThresholdEditor().getTextField().setText("12.");
        assertTrue("12.".equals(editor.getThresholdEditor().getTextField().getText()),
                "Intermediate '12.' must be allowed in text buffer");
        assertTrue(!editor.getThresholdEditor().validProperty().get(),
                "Intermediate '12.' must mark valid=false");
        assertTrue("0.75".equals(editor.getThresholdEditor().getValue().toPlainString()),
                "Intermediate '12.' must NOT corrupt committed BigDecimal (expected 0.75, got "
                        + editor.getThresholdEditor().getValue().toPlainString() + ")");

        editor.getThresholdEditor().getTextField().setText("12.50");
        editor.getThresholdEditor().getTextField().commitValue();
        assertTrue(editor.getThresholdEditor().validProperty().get(), "Committed '12.50' must be valid");
        assertTrue("12.50".equals(editor.getThresholdEditor().getValue().toPlainString()),
                "Committed BigDecimal must preserve exact scale '12.50', got "
                        + editor.getThresholdEditor().getValue().toPlainString());
        System.out.println("CP3_BIGDECIMAL_ASSERT=PASS (intermediate='12.' preserved committed='0.75', committed='12.50' exact)");

        // 3. List<TagEntry> Add/Remove
        editor.getEntriesEditor().addRow(new TagEntry("footer", 3));
        assertTrue(editor.getValue().entries().size() == 3, "List Add must yield 3 items");
        editor.getEntriesEditor().removeRowAt(1);
        assertTrue(editor.getValue().entries().size() == 2, "List Remove must yield 2 items");
        assertTrue("footer".equals(editor.getValue().entries().get(1).tag()), "Remaining item 1 must be 'footer'");
        System.out.println("CP3_LIST_ASSERT=PASS (add->3, remove->2, items=" + editor.getValue().entries() + ")");

        // 4. Map<String, Long> duplicate key validation
        editor.getWeightsEditor().addEntry("invoice", 99L);
        assertTrue(!editor.getWeightsEditor().validProperty().get(), "Duplicate key must invalidate Map editor");
        assertTrue(!editor.validProperty().get(), "Duplicate key must propagate invalid state to root ValueEditor");
        assertTrue(editor.getWeightsEditor().errorProperty().get().contains("Duplicate key"),
                "Expected duplicate key message, got: " + editor.getWeightsEditor().errorProperty().get());

        editor.getWeightsEditor().getRows().getLast().keyField.setText("subtotal");
        assertTrue(editor.getWeightsEditor().validProperty().get(), "Renaming duplicate key must restore Map valid=true");
        assertTrue(editor.validProperty().get(), "Root ValueEditor must become valid=true");
        assertTrue(Long.valueOf(99L).equals(editor.getValue().criteria().termWeights().get("subtotal")),
                "Map must contain subtotal=99");
        System.out.println("CP3_MAP_ASSERT=PASS (duplicate key rejected, renamed key restored valid=true, map="
                + editor.getValue().criteria().termWeights() + ")");

        // 5. Path field
        Path nextPath = Path.of("C:\\escoria\\samples\\page2.png");
        editor.getPathEditor().getTextField().setText(nextPath.toString());
        assertTrue(nextPath.equals(editor.getValue().document().sourcePath()), "Path must update to " + nextPath);
        assertTrue(editor.validProperty().get(), "Root ValueEditor must remain valid after Path update");
        System.out.println("CP3_PATH_ASSERT=PASS (path=" + editor.getValue().document().sourcePath() + ")");
    }

    private static void resizeOverlayAndVerify(
            Stage stage,
            BorderPane root,
            OcrOverlayPane overlayPane,
            List<PixelBox> boxes,
            double targetW,
            double targetH,
            Runnable nextStep,
            AtomicReference<Throwable> uncaught,
            boolean interactive,
            Stage ownerStage
    ) {
        overlayPane.setMinSize(targetW, targetH);
        overlayPane.setPrefSize(targetW, targetH);
        overlayPane.setMaxSize(targetW, targetH);

        PauseTransition waitPulse = new PauseTransition(Duration.millis(120));
        waitPulse.setOnFinished(e -> {
            try {
                root.applyCss();
                root.layout();
                overlayPane.redraw();

                assertClose(targetW, overlayPane.getWidth(), 0.5, "Container width");
                assertClose(targetH, overlayPane.getHeight(), 0.5, "Container height");

                ViewportTransform tx = overlayPane.computeViewportTransform();
                Bounds ivBounds = overlayPane.getImageBoundsInParent();

                assertClose(tx.offsetX(), ivBounds.getMinX(), 1e-6, "ImageView minX vs offsetX at " + targetW + "x" + targetH);
                assertClose(tx.offsetY(), ivBounds.getMinY(), 1e-6, "ImageView minY vs offsetY at " + targetW + "x" + targetH);
                assertClose(tx.renderedWidth(), ivBounds.getWidth(), 1e-6, "ImageView width vs renderedWidth at " + targetW + "x" + targetH);
                assertClose(tx.renderedHeight(), ivBounds.getHeight(), 1e-6, "ImageView height vs renderedHeight at " + targetW + "x" + targetH);

                // Cross-check against analytical preserveRatio fit (within 1 px layout pixel-snapping)
                double expectedScale = Math.min(targetW / 800.0, targetH / 600.0);
                assertClose(expectedScale, tx.scale(), 1e-3, "Scale vs analytical preserveRatio");
                assertClose((targetW - 800.0 * expectedScale) / 2.0, tx.offsetX(), 0.51, "Analytical offsetX snap bound");
                assertClose((targetH - 600.0 * expectedScale) / 2.0, tx.offsetY(), 0.51, "Analytical offsetY snap bound");

                PixelBox box1 = boxes.get(0);
                PixelBox box2 = boxes.get(1);
                ViewportRect vp1 = tx.imageToViewport(box1);
                ViewportRect vp2 = tx.imageToViewport(box2);
                ViewportRect inv1 = tx.viewportToImage(vp1);
                ViewportRect inv2 = tx.viewportToImage(vp2);

                assertClose(box1.x(), inv1.x(), 1e-6, "Inverse round-trip box1.x");
                assertClose(box1.y(), inv1.y(), 1e-6, "Inverse round-trip box1.y");
                assertClose(box2.width(), inv2.width(), 1e-6, "Inverse round-trip box2.w");
                assertClose(box2.height(), inv2.height(), 1e-6, "Inverse round-trip box2.h");

                System.out.printf(Locale.ROOT,
                        "CP3_OVERLAY_%dx%d=PASS|scale=%.4f|offset=(%.2f,%.2f)|rendered=(%.2f,%.2f)|ivBounds=(%.2f,%.2f,%.2f,%.2f)|box1_vp=(%.2f,%.2f,%.2f,%.2f)|box2_vp=(%.2f,%.2f,%.2f,%.2f)%n",
                        (int) targetW, (int) targetH,
                        tx.scale(), tx.offsetX(), tx.offsetY(), tx.renderedWidth(), tx.renderedHeight(),
                        ivBounds.getMinX(), ivBounds.getMinY(), ivBounds.getWidth(), ivBounds.getHeight(),
                        vp1.x(), vp1.y(), vp1.width(), vp1.height(),
                        vp2.x(), vp2.y(), vp2.width(), vp2.height()
                );

                nextStep.run();
            } catch (Throwable t) {
                t.printStackTrace();
                System.err.println("CP3_FAILED=" + t);
                if (!interactive) {
                    ownerStage.close();
                    Platform.exit();
                    System.exit(1);
                }
            }
        });
        waitPulse.play();
    }

    private static void assertClose(double expected, double actual, double tol, String label) {
        if (Math.abs(expected - actual) > tol) {
            throw new AssertionError(label + ": expected=" + expected + ", actual=" + actual + ", tol=" + tol);
        }
    }

    private static void assertTrue(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    public static void main(String[] args) {
        launch(args);
    }
}
