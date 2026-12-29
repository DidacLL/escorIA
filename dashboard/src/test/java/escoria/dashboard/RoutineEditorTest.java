package escoria.dashboard;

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
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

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
        return newPopulatedEditor(ToolkitJavadocIndex.EMPTY);
    }

    private static RoutineEditor newPopulatedEditor(ToolkitJavadocIndex toolkitIndex) {
        var editor = new RoutineEditor(new KeyBindings(), toolkitIndex);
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

    private static ToolkitJavadocIndex syntheticToolkitIndex(Path dir) throws Exception {
        Files.writeString(dir.resolve("type-search-index.js"), """
            typeSearchIndex = [
              {"l":"All Classes and Interfaces","u":"allclasses-index.html","k":"18"},
              {"p":"escoria.toolkit","l":"SampleTool"},
              {"p":"escoria.toolkit","l":"SampleTool.Mode","k":"9"},
              {"p":"escoria.toolkit","l":"SampleTool.Config","k":"11"},
              {"p":"escoria.core","l":"Core"}
            ];updateSearchResults();
            """, StandardCharsets.UTF_8);
        Files.writeString(dir.resolve("member-search-index.js"), """
            memberSearchIndex = [
              {"p":"escoria.toolkit","c":"SampleTool","l":"SampleTool()","u":"%3Cinit%3E()","k":"3"},
              {"p":"escoria.toolkit","c":"SampleTool","l":"open(String)","u":"open(java.lang.String)","k":"6"},
              {"p":"escoria.toolkit","c":"SampleTool","l":"readValue(String)","u":"readValue(java.lang.String)"},
              {"p":"escoria.toolkit","c":"SampleTool","l":"close()"},
              {"p":"escoria.toolkit","c":"SampleTool.Mode","l":"FAST","k":"0"},
              {"p":"escoria.toolkit","c":"SampleTool.Mode","l":"EXACT","k":"0"},
              {"p":"escoria.toolkit","c":"SampleTool.Config","l":"Config(int)","u":"%3Cinit%3E(int)","k":"3"},
              {"p":"escoria.toolkit","c":"SampleTool.Config","l":"limit()"},
              {"p":"escoria.core","c":"Core","l":"run(Class, Object)"}
            ];updateSearchResults();
            """, StandardCharsets.UTF_8);
        return ToolkitJavadocIndex.load(dir);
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
    void suggestionsCoverHelpersSharedOpsRunOutputsEnumsAndDynamicallyDiscoveredToolkit(@TempDir Path tempDocs) throws Exception {
        ToolkitJavadocIndex index = syntheticToolkitIndex(tempDocs);
        assertFalse(index.isEmpty());
        assertEquals(1, index.topLevelTypes().size());
        assertEquals("escoria.toolkit.SampleTool", index.topLevelTypes().getFirst().qualifiedName());

        onFxThread(() -> {
            var editor = newPopulatedEditor(index);
            var body = editor.bodyArea();
            editor.sharedOperationsArea().setText("escoria.operations.Outer$SummarizeOp sharedOp");

            // 1. Top-level helpers and dynamically discovered Toolkit types with auto-imports.
            body.replaceText("");
            body.moveTo(0);
            var topLevel = suggestionsByText(editor);
            for (String expected : List.of("core.run(", "core.askOwner(", "core.notifyOwner(", "output.accept(")) {
                assertTrue(topLevel.containsKey(expected), () -> "Missing top-level helper: " + expected);
            }
            assertEquals("escoria.toolkit.SampleTool", topLevel.get("SampleTool"));
            assertEquals("escoria.toolkit.SampleTool", topLevel.get("SampleTool.Mode"));
            assertEquals("escoria.toolkit.SampleTool", topLevel.get("SampleTool.Config"));
            assertFalse(topLevel.containsKey("Core"), "Non-toolkit Javadoc types must not be indexed as Toolkit");

            // 2. sharedOperations inside core.run(
            body.replaceText("core.run(");
            body.moveTo(body.getLength());
            var runArgs = suggestionsByText(editor);
            assertTrue(runArgs.containsKey("sharedOp"), () -> "Missing sharedOp in core.run(: " + runArgs.keySet());
            assertTrue(runArgs.containsKey("Outer.SummarizeOp.class"));
            assertTrue(runArgs.containsKey("SummarizeFamily.class"));

            // 3. input.<field>() from DTO inputType
            editor.inputTypeCombo().getEditor().setText("escoria.models.Summarize$Request");
            body.replaceText("input.");
            body.moveTo(body.getLength());
            var inputMembers = suggestionsByText(editor);
            assertTrue(inputMembers.containsKey("items()"), () -> "Expected items() on input.: " + inputMembers.keySet());
            assertTrue(inputMembers.containsKey("query()"), () -> "Expected query() on input.: " + inputMembers.keySet());

            // 4. Dynamic Toolkit constructor suggestions after `new `
            body.replaceText("new ");
            body.moveTo(body.getLength());
            var newSuggestions = suggestionsByText(editor);
            assertEquals("escoria.toolkit.SampleTool", newSuggestions.get("SampleTool()"));
            assertEquals("escoria.toolkit.SampleTool", newSuggestions.get("SampleTool.Config("));

            // 5. Dynamic Toolkit static methods, nested types, and enum constants
            body.replaceText("SampleTool.");
            body.moveTo(body.getLength());
            var staticMembers = suggestionsByText(editor);
            assertEquals("escoria.toolkit.SampleTool", staticMembers.get("open("));
            assertEquals("escoria.toolkit.SampleTool", staticMembers.get("Mode"));
            assertEquals("escoria.toolkit.SampleTool", staticMembers.get("Config"));

            body.replaceText("SampleTool.Mode.");
            body.moveTo(body.getLength());
            var modeEnums = suggestionsByText(editor);
            assertEquals("escoria.toolkit.SampleTool", modeEnums.get("FAST"));
            assertEquals("escoria.toolkit.SampleTool", modeEnums.get("EXACT"));

            // 6. DTO enum qualifiers
            body.replaceText("Summarize.Mode.");
            body.moveTo(body.getLength());
            assertTrue(suggestionsByText(editor).keySet().containsAll(List.of("BRIEF", "DETAILED")));

            return null;
        });
    }

    @Test
    void toolkitTabUsesDiscoveredJavadocIndexAndHandlesMissingJavadocGracefully(@TempDir Path tempDocs) throws Exception {
        // Missing Javadoc directory gracefully returns empty index.
        ToolkitJavadocIndex missing = ToolkitJavadocIndex.load(tempDocs.resolve("does-not-exist"));
        assertTrue(missing.isEmpty());

        ToolkitJavadocIndex index = syntheticToolkitIndex(tempDocs);
        onFxThread(() -> {
            var emptyEditor = newPopulatedEditor(missing);
            List<String> tabTitles = emptyEditor.bottomTabs().getTabs().stream().map(Tab::getText).toList();
            assertTrue(tabTitles.contains("Toolkit"), () -> "Expected Toolkit tab in: " + tabTitles);
            assertTrue(emptyEditor.toolkitTypesForTest().isEmpty());

            var editor = newPopulatedEditor(index);
            assertEquals(1, editor.toolkitTypesForTest().size());
            assertEquals("SampleTool", editor.toolkitTypesForTest().getFirst().simpleName());

            editor.showSavedForTest(new RoutineSource(
                "ToolkitCheck", "Toolkit Check", "", null, "String", "String", false, List.of(), List.of(), ""
            ));
            editor.insertToolkitTypeForTest("escoria.toolkit.SampleTool");
            assertEquals("SampleTool", editor.bodyArea().getText());
            assertTrue(editor.importsText().lines().toList().contains("escoria.toolkit.SampleTool"));
            return null;
        });

        // When build Javadoc is present in the workspace, dynamic discovery finds escoria.toolkit types.
        if (Documentation.resolveDocumentationRoot().isPresent()) {
            ToolkitJavadocIndex live = ToolkitJavadocIndex.load();
            assertFalse(live.isEmpty(), "Expected live Javadoc index to discover escoria.toolkit types");
            assertFalse(live.topLevelTypes().isEmpty());
        }
    }

    @Test
    void reportsMalformedJavadocIndexesWithoutDiscardingValidTypes(@TempDir Path tempDocs) throws Exception {
        syntheticToolkitIndex(tempDocs);
        Files.writeString(tempDocs.resolve("member-search-index.js"), "memberSearchIndex=[broken];");
        ToolkitJavadocIndex partial = ToolkitJavadocIndex.load(tempDocs);
        assertFalse(partial.isEmpty());
        assertTrue(partial.warning().contains("member index could not be read"));
        assertTrue(partial.findType("SampleTool").isPresent());
        assertTrue(partial.findType("SampleTool").orElseThrow().members().isEmpty());

        Files.writeString(tempDocs.resolve("type-search-index.js"), "typeSearchIndex=broken;");
        ToolkitJavadocIndex invalid = ToolkitJavadocIndex.load(tempDocs);
        assertTrue(invalid.isEmpty());
        assertTrue(invalid.warning().contains("type index could not be read"));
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
    @Test
    void toolkitTemplatesInsertUsableCallsAndHandleCheckedExceptions() {
        onFxThread(() -> {
            for (String menuItem : List.of("Show desktop text notice (Toolkit)",
                "Read selected text under pointer (Toolkit)", "Save a note to Retained Information (Toolkit)")) {
                var editor = new RoutineEditor();
                editor.populateForTest(List.of(), List.of(), List.of());
                editor.bodyArea().replaceText("");
                editor.buildTemplateMenu().getItems().stream()
                    .filter(item -> item.getText().equals(menuItem)).findFirst().orElseThrow().fire();
                String body = editor.bodyArea().getText();
                if (menuItem.startsWith("Save")) {
                    assertTrue(body.contains("new RetainedInformation().writeText("));
                    assertTrue(editor.importsText().contains("escoria.toolkit.RetainedInformation"));
                } else {
                    assertTrue(body.contains("catch (IOException"));
                    assertTrue(body.contains("catch (InterruptedException"));
                    assertTrue(body.contains("Thread.currentThread().interrupt()"));
                    assertTrue(editor.importsText().contains("java.io.UncheckedIOException"));
                    assertFalse(body.contains("DesktopSelection::underPointer"));
                }
            }
            return null;
        });
    }

}
