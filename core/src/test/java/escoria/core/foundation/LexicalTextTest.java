package escoria.core.foundation;

import escoria.core.semantic.LexicalText;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.SortedSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LexicalTextTest {
    @Test
    void rejectsNullInput() {
        assertThrows(NullPointerException.class, () -> LexicalText.normalize(null));
        assertThrows(NullPointerException.class, () -> LexicalText.tokenize(null));
        assertThrows(NullPointerException.class, () -> LexicalText.distinctTokens(null));
    }

    @Test
    void normalizesNfcLowerRootAndStripsWhitespaceWithoutStrippingAccents() {
        assertEquals("", LexicalText.normalize(""));
        assertEquals("", LexicalText.normalize(" \t\r\n "));
        assertEquals("caf\u00e9", LexicalText.normalize("  Caf\u00e9  "));
        assertEquals("caf\u00e9", LexicalText.normalize("  Cafe\u0301  "));
        assertEquals("firefox", LexicalText.normalize("FIREFOX"));
        assertEquals("i", LexicalText.normalize("I"));
        // U+0130 (Turkish capital I with dot above) lowercases in Locale.ROOT to "i\u0307" (NFC)
        assertEquals("i\u0307", LexicalText.normalize("\u0130"));
    }

    @Test
    void tokenizesLettersMarksDigitsAndSurrogatePairs() {
        assertEquals(List.of(), LexicalText.tokenize(""));
        assertEquals(List.of(), LexicalText.tokenize(" \t\n "));
        assertEquals(List.of(), LexicalText.tokenize(".,!?;:---()"));
        assertEquals(List.of("caf\u00e9", "caf\u00e9", "123"), LexicalText.tokenize("Caf\u00e9, cafe\u0301! 123"));
        assertEquals(List.of("i\u0307stanbul"), LexicalText.tokenize("\u0130stanbul"));
        // Non-BMP letter U+1D400 (Mathematical Bold Capital A)
        assertEquals(List.of("a\uD835\uDC00b"), LexicalText.tokenize("A\uD835\uDC00B"));
        // Non-BMP emoji separator U+1F600
        assertEquals(List.of("foo", "bar"), LexicalText.tokenize("foo\uD83D\uDE00bar"));
    }

    @Test
    void distinctTokensAreSortedAndUnmodifiable() {
        SortedSet<String> tokens = LexicalText.distinctTokens("zebra caf\u00e9 apple cafe\u0301 10");
        assertEquals(List.of("10", "apple", "caf\u00e9", "zebra"), List.copyOf(tokens));
        assertThrows(UnsupportedOperationException.class, () -> tokens.add("extra"));
    }

    @Test
    void validatesCanonicalTokens() {
        assertTrue(LexicalText.isCanonicalToken("caf\u00e9"));
        assertTrue(LexicalText.isCanonicalToken("abc123"));
        assertTrue(LexicalText.isCanonicalToken("q\u0301"));

        assertFalse(LexicalText.isCanonicalToken(null));
        assertFalse(LexicalText.isCanonicalToken(""));
        assertFalse(LexicalText.isCanonicalToken("Caf\u00e9"));
        assertFalse(LexicalText.isCanonicalToken("cafe\u0301"));
        assertFalse(LexicalText.isCanonicalToken("a b"));
        assertFalse(LexicalText.isCanonicalToken("a!"));
        assertFalse(LexicalText.isCanonicalToken(" token "));
    }
}
