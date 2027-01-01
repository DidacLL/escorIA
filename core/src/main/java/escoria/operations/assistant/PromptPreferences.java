package escoria.operations.assistant;

import escoria.toolkit.ComputationalStateStore;

import java.io.IOException;
import java.io.Serializable;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/** Owner-taught cue preferences used by the prompt assistance functionality. */
public final class PromptPreferences {
    public static final String ROUTE_RECALL = "RECALL";
    public static final String ROUTE_CAPTURE = "CAPTURE";
    public static final String ROUTE_RESPOND = "RESPOND";

    private static final String KIND = "prompt-preferences";
    private static final String NAME = "cues";
    private static final ComputationalStateStore.Metadata METADATA =
        new ComputationalStateStore.Metadata("prompt-preferences-v1", null, null);

    public record Preference(String cue, String route, String area, String responseTemplate)
        implements Serializable {}

    private record Preferences(Map<String, Preference> byCue) implements Serializable {}

    private PromptPreferences() {}

    static Preference save(Path root, String cue, String route, String area, String response) {
        var preference = new Preference(cue.strip(), route,
            area == null ? "" : area.strip(), response == null ? "" : response.strip());
        try {
            ComputationalStateStore.forApplicationRoot(root).update(KIND, NAME, METADATA, Preferences.class,
                previous -> {
                    var updated = new LinkedHashMap<String, Preference>();
                    previous.ifPresent(state -> updated.putAll(state.byCue()));
                    updated.put(key(preference.cue()), preference);
                    return new Preferences(Map.copyOf(updated));
                });
            return preference;
        } catch (IOException failure) {
            throw new UncheckedIOException("Cannot save prompt preferences.", failure);
        }
    }

    public static Optional<Preference> findMatchingPreference(Path root, String text) {
        String prompt = key(text);
        try {
            return ComputationalStateStore.forApplicationRoot(root)
                .find(KIND, NAME, METADATA, Preferences.class)
                .flatMap(state -> match(state.byCue(), prompt));
        } catch (IOException failure) {
            throw new UncheckedIOException("Cannot read prompt preferences.", failure);
        }
    }

    private static Optional<Preference> match(Map<String, Preference> preferences, String prompt) {
        Preference exact = preferences.get(prompt);
        if (exact != null) return Optional.of(exact);
        Preference best = null;
        int bestLength = 0;
        for (var entry : preferences.entrySet()) {
            String cue = entry.getKey();
            if (cue.length() > bestLength && prompt.length() > cue.length() && prompt.startsWith(cue)) {
                char separator = prompt.charAt(cue.length());
                if (separator == ':' || Character.isWhitespace(separator)) {
                    best = entry.getValue();
                    bestLength = cue.length();
                }
            }
        }
        return Optional.ofNullable(best);
    }

    private static String key(String text) {
        return text.strip().toLowerCase(Locale.ROOT);
    }
}
