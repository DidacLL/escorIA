package escoria.core.semantic;

import escoria.callable.OperationCall;
import escoria.callable.semantic.DenseText;
import escoria.callable.semantic.E5Role;
import escoria.callable.semantic.EncodeTextRequest;
import escoria.callable.semantic.Score;
import escoria.callable.semantic.SparseText;
import escoria.callable.semantic.TextInput;
import escoria.callable.semantic.TextPair;
import escoria.core.Operations;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** T2: Compare and represent deterministic offline contract tests. */
class CompareAndRepresentTest {
    @TempDir
    Path tempDir;

    @Test
    void comparesExactEditAndTokensPerSpecificationFixtures() throws Exception {
        Operations ops = SemanticTestSupport.newDefaultOperations(tempDir);
        OperationCall<TextPair, Score> exact = ops.require("compare.exact", TextPair.class, Score.class);
        OperationCall<TextPair, Score> edit = ops.require("compare.edit", TextPair.class, Score.class);
        OperationCall<TextPair, Score> tokens = ops.require("compare.tokens", TextPair.class, Score.class);

        assertEquals(new Score("unicode-exact", 0.0), exact.call(new TextPair("Firefox", "firefox")));
        assertEquals(new Score("unicode-exact", 1.0), exact.call(new TextPair("Firefox", "Firefox")));
        assertEquals(new Score("unicode-exact", 1.0), exact.call(new TextPair("", "")));
        assertEquals(new Score("unicode-exact", 0.0), exact.call(new TextPair("   ", "")));
        assertEquals(new Score("unicode-exact", 0.0), exact.call(new TextPair("Cafe\u0301", "Caf\u00e9")));

        assertEquals(new Score("normalized-codepoint-edit", 1.0), edit.call(new TextPair("Firefox", "firefox")));
        assertScore("normalized-codepoint-edit", 2.0 / 3.0, edit.call(new TextPair("cat", "cut")));
        assertEquals(new Score("normalized-codepoint-edit", 1.0), edit.call(new TextPair("Cafe\u0301", "Caf\u00e9")));
        assertEquals(new Score("normalized-codepoint-edit", 0.75), edit.call(new TextPair("caf\u00e8", "cafe")));
        assertEquals(new Score("normalized-codepoint-edit", 1.0), edit.call(new TextPair("", "")));
        assertEquals(new Score("normalized-codepoint-edit", 1.0), edit.call(new TextPair("   ", "")));
        assertEquals(new Score("normalized-codepoint-edit", 0.0), edit.call(new TextPair("   ", "...")));
        // Supplementary code points count as 1 code point each, not 2 UTF-16 chars.
        assertScore("normalized-codepoint-edit", 2.0 / 3.0,
                edit.call(new TextPair("a\uD83D\uDE00b", "a\uD83D\uDE03b")));

        assertEquals(new Score("lexical-set-jaccard", 1.0), tokens.call(new TextPair("Firefox", "firefox")));
        assertScore("lexical-set-jaccard", 1.0 / 3.0, tokens.call(new TextPair("a b", "b c")));
        assertEquals(new Score("lexical-set-jaccard", 1.0), tokens.call(new TextPair("Cafe\u0301", "Caf\u00e9")));
        assertEquals(new Score("lexical-set-jaccard", 0.0), tokens.call(new TextPair("caf\u00e8", "cafe")));
        assertEquals(new Score("lexical-set-jaccard", 1.0), tokens.call(new TextPair("", "")));
        assertEquals(new Score("lexical-set-jaccard", 1.0), tokens.call(new TextPair("   ", "...")));
        assertEquals(new Score("lexical-set-jaccard", 0.0), tokens.call(new TextPair("", "a")));
        assertEquals(new Score("lexical-set-jaccard", 0.0), tokens.call(new TextPair("...", "a")));
    }

    @Test
    void representsLexicalTokensAndRejectsUnavailableE5CompareAndEncode() throws Exception {
        Operations ops = SemanticTestSupport.newDefaultOperations(tempDir);
        OperationCall<TextInput, SparseText> representLexical =
                ops.require("represent.lexical", TextInput.class, SparseText.class);

        assertEquals(new SparseText(List.of("caf\u00e8")),
                representLexical.call(new TextInput("Caf\u00e8 caf\u00e8")));
        assertEquals(new SparseText(List.of("alpha", "beta")),
                representLexical.call(new TextInput("beta alpha beta")));
        assertEquals(new SparseText(List.of("caf\u00e9")),
                representLexical.call(new TextInput("Cafe\u0301 Caf\u00e9")));
        assertEquals(new SparseText(List.of()), representLexical.call(new TextInput("...")));
        assertEquals(new SparseText(List.of()), representLexical.call(new TextInput("")));

        assertThrows(IllegalArgumentException.class,
                () -> ops.require("compare.e5", TextPair.class, Score.class));
        assertThrows(IllegalArgumentException.class,
                () -> ops.require("represent.e5", EncodeTextRequest.class, DenseText.class));

        // Direct Java invocation when E5 is disabled fails with IllegalStateException (or IllegalArgumentException for blank).
        var bindings = new SemanticTestSupport.TestRuntimeBindings();
        var settings = escoria.core.FoundationAccess.newSettings(tempDir);
        escoria.core.PlanDSettings.register(settings);
        var disabledE5 = new E5Encoder(settings, tempDir.resolve("native-direct"));
        var compareE5 = new TextComparisons.E5(bindings, disabledE5);
        var representE5 = new TextRepresentations.E5(bindings, disabledE5);

        assertThrows(IllegalArgumentException.class, () -> compareE5.call(new TextPair("   ", "valid")));
        assertThrows(IllegalStateException.class, () -> compareE5.call(new TextPair("left", "right")));
        assertThrows(IllegalArgumentException.class, () -> representE5.call(new EncodeTextRequest(" ", E5Role.QUERY)));
        assertThrows(IllegalStateException.class, () -> representE5.call(new EncodeTextRequest("hello", E5Role.QUERY)));
    }

    private static void assertScore(String expectedMeasure, double expectedValue, Score actual) {
        assertEquals(expectedMeasure, actual.measure());
        assertEquals(expectedValue, actual.value(), 1e-12);
    }
}
