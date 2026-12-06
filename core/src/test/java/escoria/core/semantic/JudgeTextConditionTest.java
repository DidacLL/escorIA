package escoria.core.semantic;

import escoria.callable.OperationCall;
import escoria.callable.semantic.JudgeRequest;
import escoria.callable.semantic.Judgment;
import escoria.callable.semantic.TextCriterion;
import escoria.callable.semantic.TextCriterionMode;
import escoria.callable.semantic.TextRange;
import escoria.core.Operations;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** T6: judge.text-condition literal, regex, UTF-16 index, and error tests. */
class JudgeTextConditionTest {
    @TempDir
    Path tempDir;

    @Test
    void evaluatesLiteralRegexWholeStringUtf16RangesAndCaseFolding() throws Exception {
        Operations ops = SemanticTestSupport.newDefaultOperations(tempDir);
        OperationCall<JudgeRequest, Judgment> judge =
                ops.require("judge.text-condition", JudgeRequest.class, Judgment.class);

        // Literal containment does not interpret regex metacharacters.
        assertEquals(new Judgment(false, Optional.empty()),
                judge.call(new JudgeRequest("axb", new TextCriterion(TextCriterionMode.CONTAINS_LITERAL, "a.b", false))));
        assertEquals(new Judgment(true, Optional.of(new TextRange(2, 5))),
                judge.call(new JudgeRequest("x a.b y", new TextCriterion(TextCriterionMode.CONTAINS_LITERAL, "a.b", false))));
        assertEquals(new Judgment(true, Optional.of(new TextRange(1, 2))),
                judge.call(new JudgeRequest("a b", new TextCriterion(TextCriterionMode.CONTAINS_LITERAL, " ", false))));

        // CONTAINS_REGEX vs MATCHES_REGEX
        assertEquals(new Judgment(true, Optional.of(new TextRange(0, 7))),
                judge.call(new JudgeRequest("ABC-123", new TextCriterion(TextCriterionMode.MATCHES_REGEX, "[A-Z]{3}-[0-9]{3}", false))));
        assertEquals(new Judgment(false, Optional.empty()),
                judge.call(new JudgeRequest("ABC-1234", new TextCriterion(TextCriterionMode.MATCHES_REGEX, "[A-Z]{3}-[0-9]{3}", false))));
        assertEquals(new Judgment(true, Optional.of(new TextRange(0, 7))),
                judge.call(new JudgeRequest("ABC-1234", new TextCriterion(TextCriterionMode.CONTAINS_REGEX, "[A-Z]{3}-[0-9]{3}", false))));

        // Surrogate pair UTF-16 unit offsets ("A😀B" -> '😀' is at [1, 3), 'B' at [3, 4))
        assertEquals(new Judgment(true, Optional.of(new TextRange(1, 3))),
                judge.call(new JudgeRequest("A\uD83D\uDE00B", new TextCriterion(TextCriterionMode.CONTAINS_LITERAL, "\uD83D\uDE00", false))));
        assertEquals(new Judgment(true, Optional.of(new TextRange(3, 4))),
                judge.call(new JudgeRequest("A\uD83D\uDE00B", new TextCriterion(TextCriterionMode.CONTAINS_LITERAL, "B", false))));

        // Unicode case folding preserves accents (no diacritic stripping)
        assertEquals(new Judgment(true, Optional.of(new TextRange(0, 4))),
                judge.call(new JudgeRequest("caf\u00c9", new TextCriterion(TextCriterionMode.CONTAINS_LITERAL, "CAF\u00e9", true))));
        assertEquals(new Judgment(false, Optional.empty()),
                judge.call(new JudgeRequest("caf\u00c9", new TextCriterion(TextCriterionMode.CONTAINS_LITERAL, "CAFE", true))));
        assertEquals(new Judgment(false, Optional.empty()),
                judge.call(new JudgeRequest("caf\u00c9", new TextCriterion(TextCriterionMode.CONTAINS_LITERAL, "CAF\u00e9", false))));

        // Empty regex and empty evidence allowed
        assertEquals(new Judgment(true, Optional.of(new TextRange(0, 0))),
                judge.call(new JudgeRequest("abc", new TextCriterion(TextCriterionMode.CONTAINS_REGEX, "", false))));
        assertEquals(new Judgment(true, Optional.of(new TextRange(0, 0))),
                judge.call(new JudgeRequest("", new TextCriterion(TextCriterionMode.MATCHES_REGEX, "", false))));
        assertEquals(new Judgment(false, Optional.empty()),
                judge.call(new JudgeRequest("", new TextCriterion(TextCriterionMode.CONTAINS_LITERAL, "x", false))));

        // Reject empty literal and invalid regex
        assertThrows(IllegalArgumentException.class, () ->
                judge.call(new JudgeRequest("abc", new TextCriterion(TextCriterionMode.CONTAINS_LITERAL, "", false))));
        assertThrows(IllegalArgumentException.class, () ->
                judge.call(new JudgeRequest("abc", new TextCriterion(TextCriterionMode.CONTAINS_REGEX, "[", false))));
        assertThrows(IllegalArgumentException.class, () ->
                judge.call(new JudgeRequest("abc", new TextCriterion(TextCriterionMode.MATCHES_REGEX, "(unclosed", false))));
    }
}
