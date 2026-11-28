package escoria.proofs.cp1;

import escoria.proofs.cp1.DiagnosticMapping.DiagnosticScope;
import escoria.proofs.cp1.DiagnosticMapping.GeneratedUnit;
import escoria.proofs.cp1.DiagnosticMapping.MappedDiagnostic;
import escoria.proofs.cp1.RoutineCompiler.CompilationResult;
import javafx.animation.PauseTransition;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.TitledPane;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.stage.Stage;
import javafx.util.Duration;
import jfx.incubator.scene.control.richtext.CodeArea;
import jfx.incubator.scene.control.richtext.SideDecorator;
import jfx.incubator.scene.control.richtext.SyntaxDecorator;
import jfx.incubator.scene.control.richtext.TextPos;
import jfx.incubator.scene.control.richtext.model.CodeTextModel;
import jfx.incubator.scene.control.richtext.model.RichParagraph;

import javax.tools.ToolProvider;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class Cp1CodeAreaProofApp extends Application {

    private static final Set<String> JAVA_KEYWORDS = Set.of(
            "var", "final", "if", "else", "for", "while", "return", "new",
            "try", "catch", "throw", "throws", "null", "true", "false",
            "int", "long", "double", "boolean", "void", "String", "List", "Optional"
    );

    private static final Pattern TOKEN_PATTERN = Pattern.compile(
            "(//.*$)|(\"(?:\\\\.|[^\"\\\\])*\")|(\\b\\d+\\b)|(\\b[A-Za-z_][A-Za-z0-9_]*\\b)"
    );

    public record HighlightRecord(int paragraphIndex, int localStart, int localLength, String snippet) {
    }

    private static final class JavaDiagnosticSyntaxDecorator implements SyntaxDecorator {
        private List<MappedDiagnostic> diagnostics = List.of();
        private final Map<Integer, List<HighlightRecord>> appliedHighlights = new HashMap<>();

        void setDiagnostics(List<MappedDiagnostic> diagnostics) {
            this.diagnostics = diagnostics != null ? diagnostics : List.of();
            this.appliedHighlights.clear();
        }

        Map<Integer, List<HighlightRecord>> getAppliedHighlights() {
            return appliedHighlights;
        }

        @Override
        public RichParagraph createRichParagraph(CodeTextModel model, int index) {
            String line = model.getPlainText(index);
            RichParagraph.Builder builder = RichParagraph.builder();
            if (line == null) {
                line = "";
            }

            if (line.isEmpty()) {
                builder.addSegment("");
            } else {
                int pos = 0;
                Matcher m = TOKEN_PATTERN.matcher(line);
                while (m.find()) {
                    if (m.start() > pos) {
                        builder.addSegment(line.substring(pos, m.start()));
                    }
                    String token = m.group();
                    if (m.group(1) != null) {
                        builder.addWithInlineStyle(token, "-fx-fill: #6a9955; -fx-font-style: italic;");
                    } else if (m.group(2) != null) {
                        builder.addWithInlineStyle(token, "-fx-fill: #a31515;");
                    } else if (m.group(3) != null) {
                        builder.addWithInlineStyle(token, "-fx-fill: #098658;");
                    } else if (JAVA_KEYWORDS.contains(token)) {
                        builder.addWithInlineStyle(token, "-fx-fill: #0000ff; -fx-font-weight: bold;");
                    } else {
                        builder.addSegment(token);
                    }
                    pos = m.end();
                }
                if (pos < line.length()) {
                    builder.addSegment(line.substring(pos));
                }
            }

            int paraStartGlobal = computeParagraphStartOffset(model, index);
            int paraEndGlobal = paraStartGlobal + line.length();
            int bodyLine1Based = index + 1;

            List<HighlightRecord> recorded = new ArrayList<>();
            for (MappedDiagnostic diag : diagnostics) {
                if (diag.scope() != DiagnosticScope.BODY) {
                    continue;
                }
                if (diag.bodyStartOffset() != null && diag.bodyEndOffset() != null) {
                    int ds = diag.bodyStartOffset();
                    int de = diag.bodyEndOffset();
                    if (de > paraStartGlobal && ds <= paraEndGlobal && !line.isEmpty()) {
                        int localStart = Math.max(0, Math.min(line.length() - 1, ds - paraStartGlobal));
                        int localEnd = Math.min(line.length(), Math.max(localStart + 1, de - paraStartGlobal));
                        int length = Math.max(1, localEnd - localStart);
                        builder.addHighlight(localStart, length, Color.rgb(255, 220, 220, 0.75));
                        builder.addWavyUnderline(localStart, length, Color.CRIMSON);
                        recorded.add(new HighlightRecord(index, localStart, length, line.substring(localStart, localStart + length)));
                    }
                } else if (diag.bodyLine() != null && diag.bodyLine() == bodyLine1Based && !line.isEmpty()) {
                    builder.addHighlight(0, line.length(), Color.rgb(255, 220, 220, 0.65));
                    builder.addWavyUnderline(0, line.length(), Color.CRIMSON);
                    recorded.add(new HighlightRecord(index, 0, line.length(), line));
                }
            }
            if (!recorded.isEmpty()) {
                appliedHighlights.put(index, recorded);
            }
            return builder.build();
        }

        @Override
        public void handleChange(CodeTextModel model, TextPos start, TextPos end, int top, int btm, int chars) {
            // No-op: stateless per-paragraph tokenization + diagnostic map lookup
        }

        private static int computeParagraphStartOffset(CodeTextModel model, int index) {
            int offset = 0;
            for (int i = 0; i < index; i++) {
                String text = model.getPlainText(i);
                offset += (text != null ? text.length() : 0) + 1;
            }
            return offset;
        }
    }

    private static final class DiagnosticGutterDecorator implements SideDecorator {
        private List<MappedDiagnostic> diagnostics = List.of();

        void setDiagnostics(List<MappedDiagnostic> diagnostics) {
            this.diagnostics = diagnostics != null ? diagnostics : List.of();
        }

        @Override
        public double getPrefWidth(double height) {
            return 28.0;
        }

        @Override
        public Node getMeasurementNode(int index) {
            Label lbl = new Label("!!");
            lbl.setMinWidth(26.0);
            lbl.setAlignment(Pos.CENTER);
            return lbl;
        }

        @Override
        public Node getNode(int index) {
            int bodyLine = index + 1;
            boolean hasBodyError = diagnostics.stream()
                    .anyMatch(d -> d.scope() == DiagnosticScope.BODY && d.bodyLine() != null && d.bodyLine() == bodyLine);
            Label lbl = new Label(hasBodyError ? "ERR" : "");
            lbl.setMinWidth(26.0);
            lbl.setAlignment(Pos.CENTER);
            if (hasBodyError) {
                lbl.setStyle("-fx-text-fill: #b00020; -fx-font-weight: bold; -fx-font-size: 10px;");
            }
            return lbl;
        }
    }

    @Override
    public void start(Stage stage) {
        AtomicReference<Throwable> uncaught = new AtomicReference<>();
        Thread.currentThread().setUncaughtExceptionHandler((t, e) -> uncaught.set(e));

        CodeTextModel model = new CodeTextModel();
        CodeArea codeArea = new CodeArea(model);
        codeArea.setLineNumbersEnabled(true);
        codeArea.setHighlightCurrentParagraph(true);
        codeArea.setFont(Font.font("Consolas", 13));

        JavaDiagnosticSyntaxDecorator decorator = new JavaDiagnosticSyntaxDecorator();
        DiagnosticGutterDecorator rightGutter = new DiagnosticGutterDecorator();
        codeArea.setSyntaxDecorator(decorator);
        codeArea.setRightDecorator(rightGutter);

        ListView<MappedDiagnostic> diagList = new ListView<>();
        diagList.setPrefHeight(130);
        diagList.setCellFactory(lv -> new ListCell<>() {
            @Override
            protected void updateItem(MappedDiagnostic item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                } else {
                    setText("[" + item.severity() + " | " + item.scope() + " | " + item.locationLabel() + "] " + item.message());
                }
            }
        });

        TextArea wrapperPreview = new TextArea();
        wrapperPreview.setEditable(false);
        wrapperPreview.setFont(Font.font("Consolas", 12));
        wrapperPreview.setPrefRowCount(8);
        TitledPane wrapperPane = new TitledPane("Generated Wrapper Preview", wrapperPreview);
        wrapperPane.setExpanded(false);

        Label statusLabel = new Label("Initializing CP-1...");
        HBox header = new HBox(12, new Label("CP-1: CodeArea + jdk.compiler Diagnostic Mapping"), statusLabel);
        header.setPadding(new Insets(8));

        VBox bottomBox = new VBox(6, new Label("Mapped Diagnostics"), diagList, wrapperPane);
        bottomBox.setPadding(new Insets(8));

        SplitPane split = new SplitPane(codeArea, bottomBox);
        split.setOrientation(javafx.geometry.Orientation.VERTICAL);
        split.setDividerPositions(0.62);

        BorderPane root = new BorderPane(split);
        root.setTop(header);

        Scene scene = new Scene(root, 960, 680);
        stage.setTitle("escorIA CP-1 Proof — CodeArea & Diagnostic Mapping");
        stage.setScene(scene);
        stage.show();

        boolean interactive = getParameters().getRaw().contains("--interactive");

        PauseTransition startDelay = new PauseTransition(Duration.millis(150));
        startDelay.setOnFinished(ev -> runAutomatedAssertions(
                stage, codeArea, model, decorator, rightGutter, diagList, wrapperPreview, wrapperPane, statusLabel, uncaught, interactive
        ));
        startDelay.play();
    }

    private void runAutomatedAssertions(
            Stage stage,
            CodeArea codeArea,
            CodeTextModel model,
            JavaDiagnosticSyntaxDecorator decorator,
            DiagnosticGutterDecorator rightGutter,
            ListView<MappedDiagnostic> diagList,
            TextArea wrapperPreview,
            TitledPane wrapperPane,
            Label statusLabel,
            AtomicReference<Throwable> uncaught,
            boolean interactive
    ) {
        RoutineCompiler compiler = new RoutineCompiler();
        List<Path> tempDirs = new ArrayList<>();
        try {
            boolean hasCompiler = ToolProvider.getSystemJavaCompiler() != null;
            System.out.println("CP1_JAVA_HOME=" + System.getProperty("java.home"));
            System.out.println("CP1_JDK_COMPILER_AVAILABLE=" + hasCompiler);
            if (!hasCompiler) {
                throw new AssertionError("System JavaCompiler is null");
            }

            // Build a 36-line execute body with a deliberate compile error on body line 32
            StringBuilder bodyBuilder = new StringBuilder();
            bodyBuilder.append("String normalized = input == null ? \"\" : input.trim();\n");
            for (int line = 2; line <= 30; line++) {
                bodyBuilder.append("int step").append(line).append(" = normalized.length() + ").append(line).append(";\n");
            }
            bodyBuilder.append("// Deliberate error on body line 32 below:\n");
            bodyBuilder.append("String broken = normalized.nonExistentMethod(42);\n"); // line 32
            bodyBuilder.append("var items = List.of(normalized, broken);\n");
            bodyBuilder.append("Optional<String> first = items.stream().findFirst();\n");
            bodyBuilder.append("return first.orElse(\"\") + \":\" + step30;"); // line 35 (no trailing newline -> 35 lines)

            String bodyWithError = bodyBuilder.toString();
            codeArea.setText(bodyWithError);

            GeneratedUnit unitA = compiler.generate("Routine_Proof01", "String", bodyWithError);
            CompilationResult resA = compiler.compile(unitA);
            tempDirs.add(resA.outputDir());

            assertTrue(!resA.success(), "Case (a) must fail compilation");
            MappedDiagnostic bodyDiag = resA.diagnostics().stream()
                    .filter(d -> d.scope() == DiagnosticScope.BODY)
                    .findFirst()
                    .orElseThrow(() -> new AssertionError("Expected BODY diagnostic in Case (a): " + resA.diagnostics()));

            assertTrue(unitA.bodyIndentWidth() == 0, "bodyIndentWidth must be 0");
            assertTrue(bodyDiag.bodyLine() != null && bodyDiag.bodyLine() == 32,
                    "Expected bodyLine=32, got " + bodyDiag.bodyLine() + " (generatedLine=" + bodyDiag.generatedLine() + ")");
            assertTrue(bodyDiag.bodyColumn() != null && bodyDiag.bodyColumn() > 1,
                    "Expected bodyColumn > 1, got " + bodyDiag.bodyColumn());
            assertTrue(bodyDiag.bodyStartOffset() != null && bodyDiag.bodyEndOffset() != null,
                    "Expected non-null body offsets");

            String spanText = unitA.executeBody().substring(bodyDiag.bodyStartOffset(), bodyDiag.bodyEndOffset());
            assertTrue(spanText.contains("nonExistentMethod") || spanText.contains("normalized"),
                    "Mapped offset span must match offending expression, got: '" + spanText + "'");

            decorator.setDiagnostics(resA.diagnostics());
            rightGutter.setDiagnostics(resA.diagnostics());
            diagList.setItems(FXCollections.observableArrayList(resA.diagnostics()));
            wrapperPreview.setText(unitA.fullSource());
            model.fireStyleChangeEvent(TextPos.ZERO, model.getDocumentEnd());

            // Force CodeArea to materialize paragraph 31 (line 32) and jump caret there
            int targetPara = bodyDiag.bodyLine() - 1;
            int targetCol = Math.max(0, bodyDiag.bodyColumn() - 1);
            TextPos jumpPos = TextPos.ofLeading(targetPara, targetCol);
            codeArea.requestFocus();
            codeArea.select(jumpPos);

            // Also explicitly request paragraph from model to verify SyntaxDecorator highlight record on paragraph 31
            RichParagraph builtPara = model.getParagraph(targetPara);
            assertTrue(builtPara != null, "Paragraph 31 must build");
            List<HighlightRecord> highlights = decorator.getAppliedHighlights().get(targetPara);
            assertTrue(highlights != null && !highlights.isEmpty(),
                    "Expected SyntaxDecorator highlight on paragraph " + targetPara);

            assertTrue(codeArea.getParagraphCount() == 35,
                    "Expected 35 paragraphs in CodeArea, got " + codeArea.getParagraphCount());
            assertTrue(codeArea.getCaretPosition().index() == targetPara,
                    "Caret must jump to paragraph " + targetPara + ", got " + codeArea.getCaretPosition());
            assertTrue(codeArea.getCaretPosition().offset() == targetCol,
                    "Caret must jump to col " + targetCol + ", got " + codeArea.getCaretPosition());

            System.out.println("CP1_CASE_A_PASS=true");
            System.out.println("CP1_CASE_A_GEOMETRY=bodyStartLine:" + unitA.bodyStartLine()
                    + ",bodyEndLine:" + unitA.bodyEndLine()
                    + ",bodyIndentWidth:" + unitA.bodyIndentWidth()
                    + ",bodyStartCharOffset:" + unitA.bodyStartCharOffset());
            System.out.println("CP1_CASE_A_MAPPED=scope:" + bodyDiag.scope()
                    + ",bodyLine:" + bodyDiag.bodyLine()
                    + ",bodyColumn:" + bodyDiag.bodyColumn()
                    + ",bodyStartOffset:" + bodyDiag.bodyStartOffset()
                    + ",bodyEndOffset:" + bodyDiag.bodyEndOffset()
                    + ",generatedLine:" + bodyDiag.generatedLine()
                    + ",spanSnippet:" + spanText);
            System.out.println("CP1_CASE_A_CODEAREA=caret:" + codeArea.getCaretPosition()
                    + ",paragraphCount:" + codeArea.getParagraphCount()
                    + ",highlight:" + highlights.getFirst());

            // Case (b1): unclosed brace in body -> javac reports error on generated closing '}' line (after bodyEndLine)
            String unclosedBraceBody = "if (input != null) {\n    return input;";
            GeneratedUnit unitB1 = compiler.generate("Routine_Proof01", "String", unclosedBraceBody);
            CompilationResult resB1 = compiler.compile(unitB1);
            tempDirs.add(resB1.outputDir());

            assertTrue(!resB1.success(), "Case (b1) unclosed brace must fail compilation");
            MappedDiagnostic wrapperDiagB1 = resB1.diagnostics().stream()
                    .filter(d -> d.scope() == DiagnosticScope.GENERATED_WRAPPER)
                    .findFirst()
                    .orElseThrow(() -> new AssertionError("Expected GENERATED_WRAPPER diagnostic for unclosed brace: " + resB1.diagnostics()));
            assertTrue(wrapperDiagB1.bodyLine() == null, "GENERATED_WRAPPER must have bodyLine=null");
            assertTrue(wrapperDiagB1.generatedLine() != null && wrapperDiagB1.generatedLine() > unitB1.bodyEndLine(),
                    "Expected generatedLine > bodyEndLine (" + unitB1.bodyEndLine() + "), got " + wrapperDiagB1.generatedLine());

            // Case (b2): header/signature error before bodyStartLine
            GeneratedUnit unitB2 = compiler.generate("Routine_Proof01", "MissingReturnType", "return null;");
            CompilationResult resB2 = compiler.compile(unitB2);
            tempDirs.add(resB2.outputDir());

            assertTrue(!resB2.success(), "Case (b2) signature error must fail compilation");
            MappedDiagnostic wrapperDiagB2 = resB2.diagnostics().stream()
                    .filter(d -> d.scope() == DiagnosticScope.GENERATED_WRAPPER)
                    .findFirst()
                    .orElseThrow(() -> new AssertionError("Expected GENERATED_WRAPPER diagnostic for signature error: " + resB2.diagnostics()));
            assertTrue(wrapperDiagB2.bodyLine() == null, "GENERATED_WRAPPER must have bodyLine=null");
            assertTrue(wrapperDiagB2.generatedLine() != null && wrapperDiagB2.generatedLine() < unitB2.bodyStartLine(),
                    "Expected generatedLine < bodyStartLine (" + unitB2.bodyStartLine() + "), got " + wrapperDiagB2.generatedLine());

            wrapperPane.setExpanded(true);
            System.out.println("CP1_CASE_B1_PASS=true|scope=" + wrapperDiagB1.scope()
                    + "|generatedLine=" + wrapperDiagB1.generatedLine()
                    + "|bodyEndLine=" + unitB1.bodyEndLine()
                    + "|message=" + wrapperDiagB1.message());
            System.out.println("CP1_CASE_B2_PASS=true|scope=" + wrapperDiagB2.scope()
                    + "|generatedLine=" + wrapperDiagB2.generatedLine()
                    + "|bodyStartLine=" + unitB2.bodyStartLine()
                    + "|message=" + wrapperDiagB2.message());

            // Case (c): valid compilation + child URLClassLoader execution
            String validBody = """
                    String normalized = input == null ? "" : input.trim().toUpperCase();
                    return "OK:" + normalized;""";
            GeneratedUnit unitC = compiler.generate("Routine_Proof01", "String", validBody);
            CompilationResult resC = compiler.compile(unitC);
            tempDirs.add(resC.outputDir());
            assertTrue(resC.success() && resC.diagnostics().isEmpty(),
                    "Case (c) valid body must compile with 0 diagnostics, got: " + resC.diagnostics());

            try (URLClassLoader loader = new URLClassLoader(new URL[]{resC.outputDir().toUri().toURL()},
                    Cp1CodeAreaProofApp.class.getClassLoader())) {
                Class<?> clazz = Class.forName(unitC.fqcn(), true, loader);
                Object instance = clazz.getConstructor(String.class).newInstance("routine-proof-01");
                Object result = clazz.getMethod("call", String.class).invoke(instance, "  escoria  ");
                assertTrue("OK:ESCORIA".equals(result), "Expected OK:ESCORIA, got " + result);
                System.out.println("CP1_CASE_C_PASS=true|result=" + result + "|classLoader=" + clazz.getClassLoader().getClass().getSimpleName());
            }

            assertTrue(uncaught.get() == null, "Unexpected uncaught exception: " + uncaught.get());
            statusLabel.setText("ALL CP-1 ASSERTIONS PASSED");
            System.out.println("CP1_ALL_PASSED=true");

            if (!interactive) {
                PauseTransition exitDelay = new PauseTransition(Duration.millis(250));
                exitDelay.setOnFinished(e -> {
                    stage.close();
                    Platform.exit();
                });
                exitDelay.play();
            }
        } catch (Throwable t) {
            t.printStackTrace();
            statusLabel.setText("FAILED: " + t.getMessage());
            System.err.println("CP1_FAILED=" + t);
            if (!interactive) {
                stage.close();
                Platform.exit();
                System.exit(1);
            }
        } finally {
            for (Path dir : tempDirs) {
                RoutineCompiler.cleanupTempDir(dir);
            }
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
