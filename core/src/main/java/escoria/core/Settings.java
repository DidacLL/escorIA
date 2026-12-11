package escoria.core;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import static escoria.protocol.LocalProtocol.requireText;

public final class Settings {
    private static final String PREFERENCES = "familyPreferences";
    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY,
                    DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    /** An owning implementation assesses its saved fields and supplies the effective values. */
    public record Assessment(JsonNode effective, List<String> problems) {
        public Assessment {
            effective = effective.deepCopy();
            problems = List.copyOf(problems);
        }
    }

    private record State(JsonNode saved, Assessment assessment) {}

    private final Path applicationData;
    // Register the contributing groups while building the core, before the endpoint accepts traffic.
    private final Map<String, Group> groups = new LinkedHashMap<>();

    Settings(Path applicationData) {
        this.applicationData = applicationData;
        register(PREFERENCES, "family-preferences.json", JSON.createObjectNode(), false,
                Settings::assessPreferences);
    }

    public void register(String name, String file, JsonNode defaults, boolean startupLoaded,
                         Function<JsonNode, Assessment> assess) {
        if (groups.containsKey(name)) throw new IllegalArgumentException("Duplicate settings group: " + name);
        groups.put(name, new Group(applicationData.resolve(file), defaults, startupLoaded, assess));
    }

    public JsonNode effective(String group) {
        return group(group).effective().deepCopy();
    }

    /** Read current saved settings, or the effective startup settings of a startup-loaded group. */
    public Assessment assessment(String group) {
        return group(group).effectiveAssessment();
    }

    JsonNode preferencesForListing() {
        return group(PREFERENCES).effective();
    }

    String preferred(String familyName) {
        State preferences = group(PREFERENCES).read();
        if (!preferences.saved().isObject()) {
            throw new IllegalArgumentException("Cannot read family preferences: "
                    + String.join("; ", preferences.assessment().problems()));
        }
        JsonNode preferred = preferences.saved().path(familyName);
        if (preferred.isMissingNode() || preferred.isNull()) return null;
        if (!preferred.isTextual() || preferred.textValue().isBlank()) {
            throw new IllegalArgumentException("Expected a callable ID for the saved preference of " + familyName);
        }
        return preferred.textValue();
    }

    ObjectNode get(ObjectNode params) {
        String name = requireText(params, "group");
        var group = group(name);
        return group.describe(name, group.read());
    }

    ObjectNode save(ObjectNode params) throws IOException {
        String name = requireText(params, "group");
        if (!params.has("value")) throw new IllegalArgumentException("Expected a 'value' field");
        var group = group(name);
        return group.describe(name, group.replace(params.get("value")));
    }

    private Group group(String name) {
        var group = groups.get(name);
        if (group == null) throw new IllegalArgumentException("Unknown settings group: " + name);
        return group;
    }

    private static Assessment assessPreferences(JsonNode saved) {
        var effective = JSON.createObjectNode();
        var problems = new ArrayList<String>();
        if (saved.isObject()) {
            saved.properties().forEach(choice -> {
                if (choice.getKey().isBlank()) {
                    problems.add("A family preference requires a family name");
                } else if (choice.getValue().isTextual() && !choice.getValue().textValue().isBlank()) {
                    effective.set(choice.getKey(), choice.getValue());
                } else if (!choice.getValue().isNull()) {
                    problems.add("Expected a callable ID for the saved preference of " + choice.getKey());
                }
            });
        } else {
            problems.add("Family preferences must be an object keyed by family name");
        }
        return new Assessment(effective, problems);
    }

    private static final class Group {
        private final Path file;
        private final JsonNode defaults;
        private final Function<JsonNode, Assessment> assess;
        private final State startup;

        Group(Path file, JsonNode defaults, boolean startupLoaded, Function<JsonNode, Assessment> assess) {
            this.file = file;
            this.defaults = defaults.deepCopy();
            this.assess = assess;
            this.startup = startupLoaded ? read() : null;
        }

        State read() {
            try (var stream = Files.newInputStream(file)) {
                JsonNode saved = JSON.readTree(stream);
                if (saved == null || saved.isMissingNode()) {
                    return unreadable("Expected a JSON settings value");
                }
                return new State(saved, assess.apply(saved.deepCopy()));
            } catch (NoSuchFileException absent) {
                JsonNode saved = defaults.deepCopy();
                return new State(saved, assess.apply(saved.deepCopy()));
            } catch (IOException failure) {
                return unreadable(failure.getMessage());
            }
        }

        private State unreadable(String message) {
            return new State(JSON.nullNode(), new Assessment(JSON.nullNode(),
                    List.of("Cannot read " + file.getFileName() + ": " + message)));
        }

        synchronized State replace(JsonNode value) throws IOException {
            State saved = new State(value, assess.apply(value.deepCopy()));
            Path parent = file.toAbsolutePath().getParent();
            Files.createDirectories(parent);
            Path temporary = Files.createTempFile(parent, file.getFileName().toString(), ".tmp");
            try {
                Files.write(temporary, JSON.writerWithDefaultPrettyPrinter().writeValueAsBytes(value));
                try {
                    Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE,
                            StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException unavailable) {
                    Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
                }
            } finally {
                Files.deleteIfExists(temporary);
            }
            return saved;
        }

        JsonNode effective() {
            return (startup == null ? read() : startup).assessment().effective();
        }

        Assessment effectiveAssessment() {
            Assessment value = (startup == null ? read() : startup).assessment();
            return new Assessment(value.effective(), value.problems());
        }

        ObjectNode describe(String name, State current) {
            State effective = startup == null ? current : startup;
            ObjectNode result = JSON.createObjectNode().put("group", name);
            result.set("saved", current.saved());
            result.set("effective", effective.assessment().effective().deepCopy());
            result.put("restartRequired", startup != null && !startup.equals(current));
            var problems = result.putArray("problems");
            current.assessment().problems().forEach(problems::add);
            if (effective != current && !effective.assessment().problems().equals(current.assessment().problems())) {
                effective.assessment().problems().forEach(problem -> problems.add("At startup: " + problem));
            }
            return result;
        }
    }
}
