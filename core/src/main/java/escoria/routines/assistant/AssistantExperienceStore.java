package escoria.routines.assistant;

import escoria.toolkit.ToolkitDatabase;

import org.jdbi.v3.core.Jdbi;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/**
 * Package-private SQLite store owned exclusively by {@code escoria.routines.assistant} for
 * retaining owner-taught prompt preferences and practical interaction feedback under
 * {@code <root>/information/assistant/experience.db}.
 */
final class AssistantExperienceStore {

    static final String NAMESPACE = "assistant";
    static final String DATABASE_NAME = "experience";

    static final String ROUTE_RECALL = "RECALL";
    static final String ROUTE_CAPTURE = "CAPTURE";
    static final String ROUTE_RESPOND = "RESPOND";

    record Preference(
        long id,
        String cue,
        String route,
        String area,
        String responseTemplate,
        String updatedAt
    ) {}

    private AssistantExperienceStore() {}

    static Jdbi open(Path root) {
        try {
            Jdbi jdbi = ToolkitDatabase.openForApplicationRoot(root, NAMESPACE, DATABASE_NAME);
            ensureSchema(jdbi);
            return jdbi;
        } catch (IOException failure) {
            throw new UncheckedIOException("Cannot open assistant experience database.", failure);
        }
    }

    private static void ensureSchema(Jdbi jdbi) {
        jdbi.useHandle(handle -> {
            handle.execute("""
                CREATE TABLE IF NOT EXISTS preferences (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    cue TEXT NOT NULL UNIQUE COLLATE NOCASE,
                    route TEXT NOT NULL,
                    area TEXT NOT NULL DEFAULT '',
                    response_template TEXT NOT NULL DEFAULT '',
                    updated_at TEXT NOT NULL
                )
                """);
            handle.execute("""
                CREATE TABLE IF NOT EXISTS interactions (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    prompt_text TEXT NOT NULL,
                    route TEXT NOT NULL,
                    area TEXT NOT NULL DEFAULT '',
                    summary TEXT NOT NULL DEFAULT '',
                    feedback TEXT NOT NULL DEFAULT '',
                    created_at TEXT NOT NULL
                )
                """);
        });
    }

    static Preference upsertPreference(
        Path root,
        String rawCue,
        String rawRoute,
        String rawArea,
        String rawTemplate
    ) {
        Objects.requireNonNull(root, "root");
        if (rawCue == null || rawCue.isBlank()) {
            throw new IllegalArgumentException("Preference cue must not be blank.");
        }
        String cue = rawCue.strip();
        String route = normalizeRoute(rawRoute, rawArea, rawTemplate);
        String area = rawArea == null ? "" : rawArea.strip();
        String template = rawTemplate == null ? "" : rawTemplate.strip();
        if (ROUTE_RESPOND.equals(route) && template.isEmpty()) {
            throw new IllegalArgumentException("RESPOND preference requires a non-blank responseTemplate.");
        }
        String now = Instant.now().toString();

        Jdbi jdbi = open(root);
        return jdbi.inTransaction(handle -> {
            Long existingId = handle.createQuery("SELECT id FROM preferences WHERE cue = :cue COLLATE NOCASE")
                .bind("cue", cue)
                .mapTo(Long.class)
                .findOne()
                .orElse(null);

            long id;
            if (existingId != null) {
                handle.createUpdate("""
                    UPDATE preferences
                    SET route = :route, area = :area, response_template = :template, updated_at = :updatedAt
                    WHERE id = :id
                    """)
                    .bind("route", route)
                    .bind("area", area)
                    .bind("template", template)
                    .bind("updatedAt", now)
                    .bind("id", existingId)
                    .execute();
                id = existingId;
            } else {
                id = handle.createUpdate("""
                    INSERT INTO preferences (cue, route, area, response_template, updated_at)
                    VALUES (:cue, :route, :area, :template, :updatedAt)
                    """)
                    .bind("cue", cue)
                    .bind("route", route)
                    .bind("area", area)
                    .bind("template", template)
                    .bind("updatedAt", now)
                    .executeAndReturnGeneratedKeys("id")
                    .mapTo(Long.class)
                    .one();
            }
            return new Preference(id, cue, route, area, template, now);
        });
    }

    static Optional<Preference> findMatchingPreference(Path root, String promptText) {
        if (promptText == null || promptText.isBlank()) {
            return Optional.empty();
        }
        String normalizedPrompt = promptText.strip().toLowerCase(Locale.ROOT);
        Jdbi jdbi = open(root);
        List<Preference> all = jdbi.withHandle(handle -> handle.createQuery("""
            SELECT id, cue, route, area, response_template, updated_at
            FROM preferences
            ORDER BY LENGTH(cue) DESC, id DESC
            """)
            .map((rs, ctx) -> new Preference(
                rs.getLong("id"),
                rs.getString("cue"),
                rs.getString("route"),
                rs.getString("area"),
                rs.getString("response_template"),
                rs.getString("updated_at")
            ))
            .list());

        // Exact cue match first, then longest word/prefix boundary match.
        for (Preference pref : all) {
            if (normalizedPrompt.equals(pref.cue().toLowerCase(Locale.ROOT))) {
                return Optional.of(pref);
            }
        }
        for (Preference pref : all) {
            String cueLower = pref.cue().toLowerCase(Locale.ROOT);
            if (normalizedPrompt.startsWith(cueLower + " ")
                || normalizedPrompt.startsWith(cueLower + ":")
                || normalizedPrompt.contains(" " + cueLower + " ")
                || normalizedPrompt.endsWith(" " + cueLower)) {
                return Optional.of(pref);
            }
        }
        return Optional.empty();
    }

    static long recordInteraction(Path root, String promptText, String route, String area, String summary) {
        Jdbi jdbi = open(root);
        return jdbi.withHandle(handle -> handle.createUpdate("""
            INSERT INTO interactions (prompt_text, route, area, summary, feedback, created_at)
            VALUES (:prompt, :route, :area, :summary, '', :createdAt)
            """)
            .bind("prompt", promptText)
            .bind("route", route)
            .bind("area", area == null ? "" : area)
            .bind("summary", summary == null ? "" : summary)
            .bind("createdAt", Instant.now().toString())
            .executeAndReturnGeneratedKeys("id")
            .mapTo(Long.class)
            .one());
    }

    static boolean attachFeedback(Path root, long interactionId, String feedback) {
        if (interactionId <= 0) {
            return false;
        }
        Jdbi jdbi = open(root);
        int updated = jdbi.withHandle(handle -> handle.createUpdate("""
            UPDATE interactions SET feedback = :feedback WHERE id = :id
            """)
            .bind("feedback", feedback == null ? "" : feedback.strip())
            .bind("id", interactionId)
            .execute());
        return updated > 0;
    }

    static String normalizeRoute(String rawRoute, String rawArea, String rawTemplate) {
        if (rawRoute == null || rawRoute.isBlank()) {
            if (rawTemplate != null && !rawTemplate.isBlank()) {
                return ROUTE_RESPOND;
            }
            return ROUTE_RECALL;
        }
        String normalized = rawRoute.strip().toUpperCase(Locale.ROOT);
        return switch (normalized) {
            case ROUTE_RECALL, ROUTE_CAPTURE, ROUTE_RESPOND -> normalized;
            default -> throw new IllegalArgumentException(
                "Unsupported preferredRoute '" + rawRoute + "'. Use RECALL, CAPTURE, or RESPOND.");
        };
    }
}
