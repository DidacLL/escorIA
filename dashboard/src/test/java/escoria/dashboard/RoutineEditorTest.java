package escoria.dashboard;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.ast.expr.NameExpr;
import com.github.javaparser.ast.stmt.BlockStmt;
import com.github.javaparser.ast.stmt.TryStmt;
import com.github.javaparser.ast.type.ClassOrInterfaceType;
import escoria.protocol.FamilyDTO;
import escoria.protocol.FieldDTO;
import escoria.protocol.OperationDTO;
import escoria.protocol.RoutineSource;
import escoria.protocol.TypeDTO;
import javafx.application.Platform;
import javafx.scene.control.Tab;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RoutineEditorTest {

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

    private static TypeDTO enumType(String name, List<String> values) {
        return new TypeDTO(name, "", null, null, values);
    }

    private static TypeDTO recordType(String name, List<FieldDTO> fields) {
        return new TypeDTO(name, "", null, fields, null);
    }

    private static OperationDTO sampleSummarizeOp() {
        TypeDTO modeEnum = enumType("escoria.models.Summarize$Mode", List.of("BRIEF", "DETAILED"));
        TypeDTO itemDetail = recordType("escoria.models.Detail$Note", List.of(
            new FieldDTO("text", "", scalar("java.lang.String"))
        ));
        TypeDTO itemEntry = recordType("escoria.models.Entry$Item", List.of(
            new FieldDTO("detail", "", itemDetail),
            new FieldDTO("mode", "", modeEnum)
        ));
        TypeDTO inputType = recordType("escoria.models.Summarize$Request", List.of(
            new FieldDTO("items", "", listOf(itemEntry)),
            new FieldDTO("query", "", scalar("java.lang.String"))
        ));
        TypeDTO outputType = recordType("escoria.models.Summarize$Response", List.of(
            new FieldDTO("summary", "", scalar("java.lang.String")),
            new FieldDTO("score", "", scalar("double"))
        ));
        return new OperationDTO(
            "escoria.operations.Outer$SummarizeOp",
            "Summarize Op",
            "Summarizes input items",
            inputType,
            outputType,
            List.of("escoria.families.SummarizeFamily")
        );
    }

    private static FamilyDTO sampleFamily() {
        return new FamilyDTO(
            "escoria.families.SummarizeFamily",
            "java.lang.String",
            "java.lang.String"
        );
    }

    private static RoutineEditor newPopulatedEditor() {
        var editor = new RoutineEditor();
        editor.populateForTest(
            List.of(sampleFamily()),
            List.of(sampleSummarizeOp()),
            List.of(
                new RoutineSource(
                    "ExistingRoutine",
                    "Existing Routine",
                    "",
                    null,
                    "String",
                    "String",
                    false,
                    List.of(),
                    List.of(),
                    "return input;"
                ),
                new RoutineSource(
                    "AnotherRoutine",
                    "Another Routine",
                    "",
                    null,
                    "String",
                    "String",
                    false,
                    List.of(),
                    List.of(),
                    "return input;"
                )
            )
        );
        return editor;
    }

    @Test
    void uniqueVarNameAndRepeatedOperationCallSnippetAvoidWordBoundaryCollisions() {
        onFxThread(() -> {
            var editor = newPopulatedEditor();
            var op = editor.operationPicker().getItems().getFirst();

            assertEquals("summarizeOpResult", editor.uniqueVarName("Outer.SummarizeOp"));

            // Substring match inside another identifier must NOT trigger suffixing (\\b word boundary check).
            editor.bodyArea().replaceText("var mySummarizeOpResult = 1;\n");
            assertEquals("summarizeOpResult", editor.uniqueVarName("Outer.SummarizeOp"));

            String firstCall = editor.operationCallSnippet(op);
            assertTrue(firstCall.startsWith("var summarizeOpResult = core.run("), firstCall);
            editor.bodyArea().appendText(firstCall + "\n");

            String secondCall = editor.operationCallSnippet(op);
            assertTrue(secondCall.startsWith("var summarizeOpResult2 = core.run("), secondCall);
            editor.bodyArea().appendText(secondCall + "\n");

            assertEquals("summarizeOpResult3", editor.uniqueVarName("Outer.SummarizeOp"));
            return null;
        });
    }

    @Test
    void addEditorImportDeduplicatesNormalizedAndPreservesFormattingAndRecursesNestedTypes() {
        onFxThread(() -> {
            var editor = newPopulatedEditor();
            var source = new RoutineSource(
                "MyRoutine",
                "My Routine",
                "",
                null,
                "String",
                "String",
                false,
                List.of("import escoria.toolkit.Documents;", "escoria.toolkit.TextProcessing"),
                List.of(),
                "return input;"
            );
            editor.showSavedForTest(source);

            editor.addEditorImport("escoria.toolkit.Documents");
            editor.addEditorImport("import escoria.toolkit.Documents;");
            assertEquals(
                "import escoria.toolkit.Documents;\nescoria.toolkit.TextProcessing",
                editor.importsText()
            );

            // Inner class import resolves to top-level class.
            editor.addEditorImport("escoria.toolkit.DesktopForms$Builder");
            assertTrue(editor.importsText().lines().toList().contains("escoria.toolkit.DesktopForms"));

            // Selecting Operation imports op outer class, nested input/output records, List, elementType, nested fields.
            var op = editor.operationPicker().getItems().getFirst();
            editor.operationPicker().setValue(op);
            editor.addSelectedOperationImport();

            List<String> lines = editor.importsText().lines().toList();
            assertTrue(lines.contains("escoria.operations.Outer"), () -> "Missing Outer: " + lines);
            assertTrue(lines.contains("escoria.models.Summarize"), () -> "Missing Summarize: " + lines);
            assertTrue(lines.contains("java.util.List"), () -> "Missing List: " + lines);
            assertTrue(lines.contains("escoria.models.Entry"), () -> "Missing Entry: " + lines);
            assertTrue(lines.contains("escoria.models.Detail"), () -> "Missing Detail: " + lines);
            assertFalse(lines.stream().anyMatch(l -> l.contains("$")), () -> "Unexpected '$' in imports: " + lines);
            assertFalse(lines.contains("java.lang.String"), () -> "Unexpected java.lang.String in imports: " + lines);
            return null;
        });
    }

    @Test
    void showSavedPreservesBodyCaretAndUndoStateWhenBodyUnchanged() {
        onFxThread(() -> {
            var editor = newPopulatedEditor();
            var body = editor.bodyArea();
            body.replaceText("var x = input;\n");
            body.appendText("return x;");
            int savedCaret = 6;
            body.moveTo(savedCaret);
            assertTrue(body.getUndoManager().isUndoAvailable());

            var source = new RoutineSource(
                "PreservedRoutine",
                "Preserved Routine",
                "",
                null,
                "String",
                "String",
                false,
                List.of(),
                List.of(),
                body.getText()
            );
            editor.showSavedForTest(source);

            assertEquals(savedCaret, body.getCaretPosition());
            assertTrue(body.getUndoManager().isUndoAvailable());
            body.undo();
            assertNotEquals(source.body(), body.getText());
            return null;
        });
    }

    @Test
    void headerValidationRejectsInvalidIdentifiersTrailingDotsKeywordsAndCaseInsensitiveCollisions() {
        onFxThread(() -> {
            var editor = newPopulatedEditor();
            editor.inputTypeCombo().getEditor().setText("String");
            editor.outputTypeCombo().getEditor().setText("String");

            editor.classNameField().setText("");
            assertEquals("Enter a Title.", editor.headerValidationError());

            for (String invalid : List.of("123abc", "my routine", "Foo.", ".Foo", "class", "escoria.class.Foo")) {
                editor.classNameField().setText(invalid);
                String err = editor.headerValidationError();
                assertTrue(err.contains("not a valid Java class name"),
                    () -> "Expected invalid class name error for '" + invalid + "', got: " + err);
            }

            // Case-insensitive collision for a new routine.
            editor.classNameField().setText("existingroutine");
            assertTrue(editor.headerValidationError().contains("already exists"));

            // Editing an existing routine allows its own name (even differing in case), but rejects another existing name.
            var existing = new RoutineSource(
                "ExistingRoutine", "Existing", "", null, "String", "String", false, List.of(), List.of(), "return input;"
            );
            editor.showSavedForTest(existing);
            assertEquals("", editor.headerValidationError());

            editor.classNameField().setText("existingroutine");
            assertEquals("", editor.headerValidationError());

            editor.classNameField().setText("anotherroutine");
            assertTrue(editor.headerValidationError().contains("already exists"));

            // Valid name without I/O types is rejected.
            editor.classNameField().setText("BrandNewRoutine");
            editor.inputTypeCombo().getEditor().setText("");
            assertTrue(editor.headerValidationError().contains("Select a Family"));

            editor.inputTypeCombo().getEditor().setText("String");
            assertEquals("", editor.headerValidationError());
            return null;
        });
    }

    @Test
    void suggestionsCoverHelpersSharedOpsRunOutputsToolkitMembersEnumsAndVarInference() {
        onFxThread(() -> {
            var editor = newPopulatedEditor();
            var body = editor.bodyArea();
            editor.sharedOperationsArea().setText("escoria.operations.Outer$SummarizeOp sharedOp");

            // 1. Top-level helpers and Stage 1 & 2 Toolkit classes with auto-imports.
            body.replaceText("");
            body.moveTo(0);
            var topLevel = suggestionsByText(editor);
            for (String expected : List.of("core.run(", "core.askOwner(", "core.notifyOwner(", "output.accept(")) {
                assertTrue(topLevel.containsKey(expected), () -> "Missing top-level helper: " + expected);
            }
            for (String toolkitClass : List.of(
                "RetainedInformation", "DesktopForms", "DesktopForms.builder()",
                "ComputationalStateStore", "Documents", "DesktopText", "DesktopAccess",
                "DesktopSelection", "DesktopApplications", "ForegroundApplication",
                "MouseButtons", "AudioCapture", "AudioPlayback", "TextProcessing", "NumericStatistics"
            )) {
                String simple = toolkitClass.contains(".") ? toolkitClass.substring(0, toolkitClass.indexOf('.')) : toolkitClass;
                assertEquals("escoria.toolkit." + simple, topLevel.get(toolkitClass),
                    () -> "Missing/wrong import for " + toolkitClass);
            }

            // 2. sharedOperations inside core.run(
            body.replaceText("core.run(");
            body.moveTo(body.getLength());
            var runArgs = suggestionsByText(editor);
            assertTrue(runArgs.containsKey("sharedOp"), () -> "Missing sharedOp in core.run(: " + runArgs.keySet());
            assertTrue(runArgs.containsKey("Outer.SummarizeOp.class"));
            assertTrue(runArgs.containsKey("SummarizeFamily.class"));

            // 3. Inferred var res = core.run(Op.class, ...).await(); res.<field>()
            body.replaceText("var res = core.run(Outer.SummarizeOp.class, null).await();\nres.");
            body.moveTo(body.getLength());
            var resMembers = suggestionsByText(editor);
            assertTrue(resMembers.containsKey("summary()"), () -> "Expected summary() on res.: " + resMembers.keySet());
            assertTrue(resMembers.containsKey("score()"), () -> "Expected score() on res.: " + resMembers.keySet());

            // 4. var run = core.run(...); run.
            body.replaceText("var run = core.run(Outer.SummarizeOp.class, null);\nrun.");
            body.moveTo(body.getLength());
            var runMembers = suggestionsByText(editor);
            assertTrue(runMembers.containsKey("await()"));
            assertTrue(runMembers.containsKey("getId()"));

            // 5. Static Toolkit calls with escoria.toolkit.* auto-imports.
            body.replaceText("DesktopForms.");
            body.moveTo(body.getLength());
            assertEquals("escoria.toolkit.DesktopForms", suggestionsByText(editor).get("builder()"));

            body.replaceText("Documents.");
            body.moveTo(body.getLength());
            assertEquals("escoria.toolkit.Documents", suggestionsByText(editor).get("read("));

            body.replaceText("ComputationalStateStore.Metadata.");
            body.moveTo(body.getLength());
            var metaStatic = suggestionsByText(editor);
            assertEquals("escoria.toolkit.ComputationalStateStore", metaStatic.get("format("));
            assertEquals("escoria.toolkit.ComputationalStateStore", metaStatic.get("vectors("));

            // 6. Nested enum qualifiers.
            body.replaceText("RetainedInformation.Format.");
            body.moveTo(body.getLength());
            var formatEnums = suggestionsByText(editor);
            assertTrue(formatEnums.keySet().containsAll(List.of("TEXT", "JSON", "PROPERTIES")));
            assertEquals("escoria.toolkit.RetainedInformation", formatEnums.get("JSON"));

            body.replaceText("DesktopText.Position.");
            body.moveTo(body.getLength());
            assertTrue(suggestionsByText(editor).keySet().containsAll(List.of("TOP_LEFT", "CENTER", "BOTTOM_RIGHT")));

            body.replaceText("MouseButtons.Button.");
            body.moveTo(body.getLength());
            assertTrue(suggestionsByText(editor).keySet().containsAll(List.of("LEFT", "RIGHT", "MIDDLE")));

            body.replaceText("Summarize.Mode.");
            body.moveTo(body.getLength());
            assertTrue(suggestionsByText(editor).keySet().containsAll(List.of("BRIEF", "DETAILED")));

            // 7. Chained DesktopForms.builder(). and prompt(...).orElseThrow().
            body.replaceText("DesktopForms.builder().");
            body.moveTo(body.getLength());
            var builderChain = suggestionsByText(editor);
            assertTrue(builderChain.keySet().containsAll(List.of("text(", "flag(", "prompt(")));

            body.replaceText("DesktopForms.builder().prompt(\"Title\", Duration.ofMinutes(1)).orElseThrow().");
            body.moveTo(body.getLength());
            assertTrue(suggestionsByText(editor).keySet().containsAll(List.of("get(", "contains(", "size()")));

            // 8. var inference for RetainedInformation, ComputationalStateStore, DesktopForms.Builder, DesktopForms.Values.
            body.replaceText("var store = new RetainedInformation();\nstore.");
            body.moveTo(body.getLength());
            assertTrue(suggestionsByText(editor).keySet().containsAll(List.of("readText(", "writeText(", "readJson(")));

            body.replaceText("var cache = new ComputationalStateStore();\ncache.");
            body.moveTo(body.getLength());
            assertTrue(suggestionsByText(editor).keySet().containsAll(List.of("save(", "load(", "find(")));

            body.replaceText("var form = DesktopForms.builder();\nform.");
            body.moveTo(body.getLength());
            assertTrue(suggestionsByText(editor).keySet().containsAll(List.of("text(", "choice(", "prompt(")));

            body.replaceText("var form = DesktopForms.builder();\nvar values = form.prompt(\"T\", Duration.ofSeconds(30)).orElseThrow();\nvalues.");
            body.moveTo(body.getLength());
            assertTrue(suggestionsByText(editor).keySet().containsAll(List.of("get(", "contains(", "size()")));

            return null;
        });
    }

    @Test
    void toolkitTabIncludesStage2FacilitiesAndEverySnippetParsesWithImportsAndCheckedExceptionHandling() {
        var parser = new JavaParser(new ParserConfiguration().setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_25));

        Map<String, Set<String>> requiredCheckedCatches = Map.of(
            "escoria.toolkit.DesktopForms", Set.of("InterruptedException"),
            "escoria.toolkit.ComputationalStateStore", Set.of("IOException"),
            "escoria.toolkit.Documents", Set.of("IOException"),
            "escoria.toolkit.DesktopText", Set.of("IOException", "InterruptedException"),
            "escoria.toolkit.DesktopAccess", Set.of("AWTException"),
            "escoria.toolkit.DesktopSelection", Set.of("IOException", "InterruptedException"),
            "escoria.toolkit.DesktopApplications", Set.of("IOException", "InterruptedException"),
            "escoria.toolkit.AudioCapture", Set.of("LineUnavailableException", "IOException"),
            "escoria.toolkit.AudioPlayback", Set.of("IOException", "UnsupportedAudioFileException", "LineUnavailableException")
        );

        Set<String> javaLangTypes = Set.of("String", "Thread", "RuntimeException", "Exception", "InterruptedException");

        onFxThread(() -> {
            var editor = newPopulatedEditor();
            List<String> tabTitles = editor.bottomTabs().getTabs().stream().map(Tab::getText).toList();
            assertTrue(tabTitles.contains("Toolkit"), () -> "Expected Toolkit tab in: " + tabTitles);

            var entries = editor.toolkitEntriesForTest();
            Set<String> classes = entries.stream().map(RoutineEditor.ToolkitEntry::className).collect(Collectors.toSet());
            assertTrue(classes.containsAll(List.of(
                "escoria.toolkit.RetainedInformation",
                "escoria.toolkit.DesktopForms",
                "escoria.toolkit.ComputationalStateStore"
            )));

            for (var entry : entries) {
                editor.showSavedForTest(new RoutineSource(
                    "ToolkitCheck", "Toolkit Check", "", null, "String", "String", false, List.of(), List.of(), ""
                ));
                editor.insertToolkitSnippetForTest(entry.className());
                String bodyText = editor.bodyArea().getText();
                assertFalse(bodyText.isBlank(), () -> "Blank snippet for " + entry.className());

                // 1. Parse cleanly as a Java 25 method body block.
                var parsed = parser.parseBlock("{" + bodyText + "}");
                assertTrue(parsed.isSuccessful() && parsed.getProblems().isEmpty(),
                    () -> "Snippet failed to parse for " + entry.className() + ": " + parsed.getProblems());

                // 2. All declared imports (and all non-java.lang referenced types) are present in importsText().
                Set<String> importedFqns = editor.importsText().lines()
                    .map(RoutineEditor::normalizeImportEntry)
                    .filter(s -> !s.isBlank())
                    .collect(Collectors.toSet());
                for (String expectedImp : entry.imports()) {
                    assertTrue(importedFqns.contains(expectedImp),
                        () -> "Missing import " + expectedImp + " for " + entry.className() + "; actual=" + importedFqns);
                }

                Set<String> importedSimpleNames = importedFqns.stream()
                    .map(ClassNames::display)
                    .collect(Collectors.toSet());
                BlockStmt block = parsed.getResult().orElseThrow();
                Set<String> referencedTypes = new HashSet<>();
                for (var t : block.findAll(ClassOrInterfaceType.class)) {
                    referencedTypes.add(t.getNameAsString());
                }
                for (var name : block.findAll(NameExpr.class)) {
                    String id = name.getNameAsString();
                    if (!id.isEmpty() && Character.isUpperCase(id.charAt(0))) {
                        referencedTypes.add(id);
                    }
                }
                for (String typeName : referencedTypes) {
                    if (javaLangTypes.contains(typeName)) continue;
                    assertTrue(importedSimpleNames.contains(typeName),
                        () -> "Type '" + typeName + "' referenced in " + entry.className()
                            + " snippet is not imported: " + importedFqns);
                }

                // 3. Checked exceptions thrown by the Toolkit facility are caught inside the snippet.
                Set<String> expectedCatches = requiredCheckedCatches.getOrDefault(entry.className(), Set.of());
                if (!expectedCatches.isEmpty()) {
                    Set<String> caughtTypes = new HashSet<>();
                    for (var tryStmt : block.findAll(TryStmt.class)) {
                        for (var catchClause : tryStmt.getCatchClauses()) {
                            catchClause.getParameter().getType().findAll(ClassOrInterfaceType.class)
                                .forEach(t -> caughtTypes.add(t.getNameAsString()));
                        }
                    }
                    assertTrue(caughtTypes.containsAll(expectedCatches),
                        () -> "Snippet for " + entry.className() + " missing checked-exception catch for "
                            + expectedCatches + "; caught=" + caughtTypes);
                }
            }
            return null;
        });
    }

    private static Map<String, String> suggestionsByText(RoutineEditor editor) {
        var map = new HashMap<String, String>();
        for (var suggestion : editor.suggestionsForTest()) {
            map.putIfAbsent(suggestion.text(), suggestion.importName());
        }
        return map;
    }

    @Test
    void addSelectedOperationImportStripsWildcardBoundsAndIgnoresUnboundedWildcards() {
        onFxThread(() -> {
            TypeDTO wildcardInput = recordType("escoria.models.WildcardInput", List.of(
                new FieldDTO("extList", "", listOf(scalar("? extends escoria.models.Item"))),
                new FieldDTO("supList", "", listOf(scalar("? super escoria.models.BaseItem"))),
                new FieldDTO("anyList", "", listOf(scalar("?")))
            ));
            OperationDTO op = new OperationDTO(
                "escoria.operations.WildcardOp",
                "Wildcard Op",
                "",
                wildcardInput,
                scalar("java.lang.String"),
                List.of()
            );

            var editor = new RoutineEditor();
            editor.populateForTest(List.of(), List.of(op), List.of());
            editor.operationPicker().setValue(op);
            editor.addSelectedOperationImport();

            List<String> lines = editor.importsText().lines().toList();
            assertTrue(lines.contains("escoria.operations.WildcardOp"), () -> "Missing op import: " + lines);
            assertTrue(lines.contains("escoria.models.WildcardInput"), () -> "Missing input import: " + lines);
            assertTrue(lines.contains("java.util.List"), () -> "Missing List import: " + lines);
            assertTrue(lines.contains("escoria.models.Item"), () -> "Missing extends bound import: " + lines);
            assertTrue(lines.contains("escoria.models.BaseItem"), () -> "Missing super bound import: " + lines);
            assertFalse(lines.stream().anyMatch(l -> l.contains("?") || l.contains("extends") || l.contains("super")),
                () -> "Wildcard syntax leaked into imports: " + lines);
            return null;
        });
    }
}
