package escoria.core.semantic;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.regex.Pattern;

/** Shared Unicode normalization and tokenization policy for lexical operations. */
public final class LexicalText {
    private static final Pattern TOKEN = Pattern.compile("[\\p{L}\\p{M}\\p{N}]+");

    private LexicalText() {}

    public static String normalize(String text) {
        Objects.requireNonNull(text, "text");
        String nfc = Normalizer.normalize(text, Normalizer.Form.NFC);
        String lower = nfc.toLowerCase(Locale.ROOT);
        return Normalizer.normalize(lower, Normalizer.Form.NFC).strip();
    }

    public static List<String> tokenize(String text) {
        String normalized = normalize(text);
        if (normalized.isEmpty()) {
            return List.of();
        }
        var tokens = new ArrayList<String>();
        var matcher = TOKEN.matcher(normalized);
        while (matcher.find()) {
            tokens.add(matcher.group());
        }
        return List.copyOf(tokens);
    }

    public static SortedSet<String> distinctTokens(String text) {
        return Collections.unmodifiableSortedSet(new TreeSet<>(tokenize(text)));
    }

    public static boolean isCanonicalToken(String token) {
        return token != null
                && !token.isEmpty()
                && token.equals(normalize(token))
                && TOKEN.matcher(token).matches();
    }
}
