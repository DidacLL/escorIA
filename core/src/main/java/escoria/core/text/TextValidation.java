package escoria.core.text;

import escoria.callable.text.TextPart;

import java.util.HashSet;
import java.util.IllformedLocaleException;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Shared validation and UTF-16 boundary helpers for text transformation Operations. */
final class TextValidation {
    private TextValidation() {}

    static <T> T requireInput(T input, String name) {
        if (input == null) {
            throw new IllegalArgumentException(name + " must not be null");
        }
        return input;
    }

    static String requireWellFormedUnicode(String value, String fieldName) {
        if (value == null) {
            throw new IllegalArgumentException(fieldName + " must not be null");
        }
        int length = value.length();
        for (int i = 0; i < length; i++) {
            char c = value.charAt(i);
            if (Character.isHighSurrogate(c)) {
                if (i + 1 >= length || !Character.isLowSurrogate(value.charAt(i + 1))) {
                    throw new IllegalArgumentException(
                            fieldName + " contains an unpaired UTF-16 high surrogate at index " + i);
                }
                i++;
            } else if (Character.isLowSurrogate(c)) {
                throw new IllegalArgumentException(
                        fieldName + " contains an unpaired UTF-16 low surrogate at index " + i);
            }
        }
        return value;
    }

    static String requireNonBlankUnicode(String value, String fieldName) {
        requireWellFormedUnicode(value, fieldName);
        if (value.isBlank()) {
            throw new IllegalArgumentException(fieldName + " must not be blank");
        }
        return value;
    }

    static void validateSources(List<TextPart> sources) {
        if (sources == null) {
            throw new IllegalArgumentException("sources must not be null");
        }
        Set<String> seenIds = new HashSet<>();
        for (TextPart part : sources) {
            if (part == null) {
                throw new IllegalArgumentException("sources must not contain null");
            }
            String sourceId = requireNonBlankUnicode(part.sourceId(), "sourceId");
            if (!seenIds.add(sourceId)) {
                throw new IllegalArgumentException("Duplicate sourceId: " + sourceId);
            }
            requireWellFormedUnicode(part.text(), "sources[" + sourceId + "].text");
        }
    }

    static int requirePositive(int value, String fieldName) {
        if (value <= 0) {
            throw new IllegalArgumentException(fieldName + " must be positive, got: " + value);
        }
        return value;
    }

    static Locale requireLanguageLocale(String languageTag) {
        requireNonBlankUnicode(languageTag, "languageTag");
        final Locale locale;
        try {
            locale = new Locale.Builder().setLanguageTag(languageTag).build();
        } catch (IllformedLocaleException e) {
            throw new IllegalArgumentException("Invalid BCP 47 languageTag '" + languageTag + "': " + e.getMessage(), e);
        }
        if (locale.getLanguage().isEmpty() || "und".equalsIgnoreCase(languageTag)) {
            throw new IllegalArgumentException("Invalid or undetermined BCP 47 languageTag: " + languageTag);
        }
        return locale;
    }

    static boolean isSurrogateBoundary(String text, int index) {
        if (index < 0 || index > text.length()) {
            return false;
        }
        return !(index > 0 && index < text.length()
                && Character.isHighSurrogate(text.charAt(index - 1))
                && Character.isLowSurrogate(text.charAt(index)));
    }

    static int[] trimWhitespaceBounds(String text, int start, int end) {
        int s = start;
        while (s < end) {
            int cp = text.codePointAt(s);
            if (!Character.isWhitespace(cp)) {
                break;
            }
            s += Character.charCount(cp);
        }
        int e = end;
        while (e > s) {
            int cp = text.codePointBefore(e);
            if (!Character.isWhitespace(cp)) {
                break;
            }
            e -= Character.charCount(cp);
        }
        return new int[] {s, e};
    }

    static boolean isWellFormedUnicode(String value) {
        if (value == null) {
            return false;
        }
        int length = value.length();
        for (int i = 0; i < length; i++) {
            char c = value.charAt(i);
            if (Character.isHighSurrogate(c)) {
                if (i + 1 >= length || !Character.isLowSurrogate(value.charAt(i + 1))) {
                    return false;
                }
                i++;
            } else if (Character.isLowSurrogate(c)) {
                return false;
            }
        }
        return true;
    }
}
