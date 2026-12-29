package escoria.dashboard;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Dynamically discovers public {@code escoria.toolkit} types and members from the build's
 * standard Java 25 Javadoc search index ({@code type-search-index.js} and
 * {@code member-search-index.js}).
 */
final class ToolkitJavadocIndex {

    static final String TOOLKIT_PACKAGE = "escoria.toolkit";
    static final ToolkitJavadocIndex EMPTY = new ToolkitJavadocIndex(Map.of(), "");
    private static final Logger LOG = Logger.getLogger(ToolkitJavadocIndex.class.getName());

    private static final JsonMapper JSON = JsonMapper.builder().build();

    enum MemberKind {
        CONSTRUCTOR,
        STATIC_METHOD,
        INSTANCE_METHOD,
        FIELD_OR_CONSTANT
    }

    record ToolkitMember(String label, String completionText, MemberKind kind) {}

    record ToolkitType(
        String simpleName,
        String qualifiedName,
        String topLevelImport,
        String kind,
        List<ToolkitMember> members,
        List<String> nestedSimpleNames
    ) {
        boolean isTopLevel() {
            return !simpleName.contains(".");
        }
    }

    private final Map<String, ToolkitType> bySimpleName;
    private final String warning;
    private final List<ToolkitType> allTypes;
    private final List<ToolkitType> topLevelTypes;

    private ToolkitJavadocIndex(Map<String, ToolkitType> bySimpleName, String warning) {
        this.bySimpleName = Map.copyOf(bySimpleName);
        this.warning = warning;
        this.allTypes = bySimpleName.values().stream()
            .sorted(Comparator.comparing(ToolkitType::simpleName))
            .toList();
        this.topLevelTypes = allTypes.stream()
            .filter(ToolkitType::isTopLevel)
            .toList();
    }

    static ToolkitJavadocIndex load() {
        return Documentation.resolveDocumentationRoot()
            .map(ToolkitJavadocIndex::load)
            .orElse(EMPTY);
    }

    static ToolkitJavadocIndex load(Path docsRoot) {
        if (docsRoot == null) {
            return EMPTY;
        }
        Path typesFile = docsRoot.resolve("type-search-index.js");
        if (!Files.isRegularFile(typesFile)) {
            return EMPTY;
        }
        try {
            JsonNode typeArray = parseSearchIndex(typesFile);
            Map<String, String> typeKinds = new LinkedHashMap<>();
            for (JsonNode entry : typeArray) {
                if (!TOOLKIT_PACKAGE.equals(entry.path("p").asString(""))) {
                    continue;
                }
                String simple = entry.path("l").asString("").strip();
                if (!simple.isEmpty()) {
                    typeKinds.put(simple, decodeTypeKind(entry.path("k").asString("")));
                }
            }
            if (typeKinds.isEmpty()) {
                return new ToolkitJavadocIndex(Map.of(), "No Toolkit entries found in " + typesFile.getFileName());
            }

            Map<String, Set<String>> nestedByParent = new LinkedHashMap<>();
            for (String simple : typeKinds.keySet()) {
                int lastDot = simple.lastIndexOf('.');
                if (lastDot > 0) {
                    String parent = simple.substring(0, lastDot);
                    String child = simple.substring(lastDot + 1);
                    nestedByParent.computeIfAbsent(parent, k -> new LinkedHashSet<>()).add(child);
                }
            }

            Map<String, List<ToolkitMember>> membersByType = new LinkedHashMap<>();
            Path membersFile = docsRoot.resolve("member-search-index.js");
            String warning = "";
            if (Files.isRegularFile(membersFile)) {
                try {
                    JsonNode memberArray = parseSearchIndex(membersFile);
                    for (JsonNode entry : memberArray) {
                        if (!TOOLKIT_PACKAGE.equals(entry.path("p").asString(""))) {
                            continue;
                        }
                        String owner = entry.path("c").asString("").strip();
                        String label = entry.path("l").asString("").strip();
                        if (owner.isEmpty() || label.isEmpty() || !typeKinds.containsKey(owner)) {
                            continue;
                        }
                        String kindCode = entry.path("k").asString("");
                        String url = entry.path("u").asString("");
                        ToolkitMember member = parseMember(label, kindCode, url);
                        membersByType.computeIfAbsent(owner, k -> new ArrayList<>()).add(member);
                    }
                } catch (IOException | JacksonException failure) {
                    LOG.log(Level.WARNING, "Could not read Toolkit Javadoc members from " + membersFile, failure);
                    warning = "Toolkit member index could not be read. Type imports are still available.";
                }
            } else {
                warning = "Toolkit member index not found. Type imports are still available.";
            }

            Map<String, ToolkitType> types = new LinkedHashMap<>();
            for (var entry : typeKinds.entrySet()) {
                String simple = entry.getKey();
                String kind = entry.getValue();
                String qualified = TOOLKIT_PACKAGE + "." + simple;
                int firstDot = simple.indexOf('.');
                String topLevel = firstDot < 0 ? simple : simple.substring(0, firstDot);
                String topLevelImport = TOOLKIT_PACKAGE + "." + topLevel;

                List<ToolkitMember> members = membersByType.getOrDefault(simple, List.of()).stream()
                    .sorted(Comparator.comparing(ToolkitMember::kind).thenComparing(ToolkitMember::label))
                    .toList();
                List<String> nested = nestedByParent.getOrDefault(simple, Set.of()).stream()
                    .sorted()
                    .toList();

                types.put(simple, new ToolkitType(simple, qualified, topLevelImport, kind, members, nested));
            }
            return new ToolkitJavadocIndex(types, warning);
        } catch (IOException | JacksonException failure) {
            LOG.log(Level.WARNING, "Could not read Toolkit Javadoc types from " + typesFile, failure);
            return new ToolkitJavadocIndex(Map.of(), "Toolkit type index could not be read. Open the installed Javadoc to inspect the available Toolkit API.");
        }
    }

    String warning() {
        return warning;
    }

    boolean isEmpty() {
        return bySimpleName.isEmpty();
    }

    List<ToolkitType> topLevelTypes() {
        return topLevelTypes;
    }

    List<ToolkitType> allTypes() {
        return allTypes;
    }

    Optional<ToolkitType> findType(String nameOrQualified) {
        if (nameOrQualified == null || nameOrQualified.isBlank()) {
            return Optional.empty();
        }
        String normalized = nameOrQualified.strip().replace('$', '.');
        if (normalized.startsWith(TOOLKIT_PACKAGE + ".")) {
            normalized = normalized.substring(TOOLKIT_PACKAGE.length() + 1);
        }
        return Optional.ofNullable(bySimpleName.get(normalized));
    }

    Optional<String> qualify(String simpleOrQualified) {
        return findType(simpleOrQualified).map(ToolkitType::qualifiedName);
    }

    private static JsonNode parseSearchIndex(Path file) throws IOException, JacksonException {
        String content = Files.readString(file, StandardCharsets.UTF_8);
        int start = content.indexOf('[');
        int end = content.lastIndexOf(']');
        if (start < 0 || end <= start) {
            throw new IOException("Missing search index array in " + file);
        }
        JsonNode index = JSON.readTree(content.substring(start, end + 1));
        if (index == null || !index.isArray()) {
            throw new IOException("Invalid search index array in " + file);
        }
        return index;
    }

    private static String decodeTypeKind(String kindCode) {
        return switch (kindCode) {
            case "8" -> "Annotation";
            case "9" -> "Enum";
            case "10" -> "Interface";
            case "11" -> "Record";
            default -> "Class";
        };
    }

    private static ToolkitMember parseMember(String label, String kindCode, String url) {
        int paren = label.indexOf('(');
        if ("3".equals(kindCode) || url.startsWith("%3Cinit%3E") || url.startsWith("<init>")) {
            String name = paren < 0 ? label : label.substring(0, paren);
            boolean noArgs = label.endsWith("()");
            return new ToolkitMember(label, noArgs ? name + "()" : name + "(", MemberKind.CONSTRUCTOR);
        }
        if (paren >= 0) {
            String name = label.substring(0, paren);
            boolean noArgs = label.endsWith("()");
            MemberKind kind = "6".equals(kindCode) ? MemberKind.STATIC_METHOD : MemberKind.INSTANCE_METHOD;
            return new ToolkitMember(label, noArgs ? name + "()" : name + "(", kind);
        }
        return new ToolkitMember(label, label, MemberKind.FIELD_OR_CONSTANT);
    }
}
