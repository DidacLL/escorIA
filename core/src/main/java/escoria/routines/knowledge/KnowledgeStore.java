package escoria.routines.knowledge;

import escoria.toolkit.ToolkitDatabase;

import org.jdbi.v3.core.Jdbi;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * SQLite + FTS5 storage shared by the personal knowledge and document intake Routines.
 *
 * <p>Stores each knowledge area in its own WAL-mode SQLite file under
 * {@code <root>/information/knowledge/<area>.db} via {@link ToolkitDatabase}, never touching
 * Core's {@code escoria.db}.
 */
public final class KnowledgeStore {

    static final String NAMESPACE = "knowledge";
    static final String DEFAULT_AREA = "personal";

    private static final Set<Jdbi> INITIALIZED = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Pattern WORD_TOKEN = Pattern.compile("[\\p{L}\\p{Nd}_]+");

    record StoredNote(
        long id,
        String title,
        String content,
        String source,
        List<String> tags,
        String createdAt,
        String updatedAt,
        double score
    ) {}

    record UpsertResult(long id, String area, String title, boolean created, int totalEntries) {}

    private KnowledgeStore() {}

    static String normalizeArea(String rawArea) {
        if (rawArea == null || rawArea.isBlank()) {
            return DEFAULT_AREA;
        }
        return rawArea.strip();
    }

    static Jdbi open(Path applicationRoot, String area) {
        try {
            Jdbi jdbi = ToolkitDatabase.openForApplicationRoot(applicationRoot, NAMESPACE, area);
            synchronized (INITIALIZED) {
                if (!INITIALIZED.contains(jdbi) || java.nio.file.Files.notExists(
                        ToolkitDatabase.resolvePath(applicationRoot, NAMESPACE, area))) {
                    ensureSchema(jdbi);
                    INITIALIZED.add(jdbi);
                }
            }
            return jdbi;
        } catch (IOException failure) {
            throw new UncheckedIOException("Cannot open knowledge database for area '" + area + "'", failure);
        }
    }

    private static void ensureSchema(Jdbi jdbi) {
        jdbi.useTransaction(handle -> {
            handle.execute("""
                CREATE TABLE IF NOT EXISTS notes (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    title TEXT NOT NULL,
                    content TEXT NOT NULL,
                    source TEXT NOT NULL DEFAULT '',
                    tags TEXT NOT NULL DEFAULT '',
                    indexed_document INTEGER NOT NULL DEFAULT 0,
                    created_at TEXT NOT NULL,
                    updated_at TEXT NOT NULL
                )
                """);
            handle.execute("""
                CREATE INDEX IF NOT EXISTS idx_notes_title ON notes(title COLLATE NOCASE)
                """);
            // Older intake implementations identified generated passages with a document tag.
            boolean hasDocumentColumn = handle.createQuery("PRAGMA table_info(notes)")
                .map((rs, ctx) -> rs.getString("name")).list().contains("indexed_document");
            if (!hasDocumentColumn) {
                handle.execute("ALTER TABLE notes ADD COLUMN indexed_document INTEGER NOT NULL DEFAULT 0");
                handle.execute("""
                    WITH legacy AS (
                        SELECT id, replace(source, char(92), '/') AS path, title,
                            CASE WHEN instr(title, ' (part ') > 0
                                THEN substr(title, 1, instr(title, ' (part ') - 1) END AS base_title
                        FROM notes WHERE instr(',' || tags || ',', ',document,') > 0
                    )
                    UPDATE notes SET indexed_document = 1 WHERE id IN (
                        SELECT id FROM legacy WHERE substr(path, -length(title) - 1) = '/' || title
                            OR substr(path, -length(base_title) - 1) = '/' || base_title
                    )
                    """);
            }
            handle.execute("CREATE INDEX IF NOT EXISTS idx_notes_source ON notes(source)");
            handle.execute("""
                CREATE VIRTUAL TABLE IF NOT EXISTS notes_fts USING fts5(
                    title, content, tags,
                    content='notes', content_rowid='id',
                    tokenize='unicode61 remove_diacritics 2'
                )
                """);
            handle.execute("""
                CREATE TRIGGER IF NOT EXISTS notes_ai AFTER INSERT ON notes BEGIN
                    INSERT INTO notes_fts(rowid, title, content, tags)
                    VALUES (new.id, new.title, new.content, new.tags);
                END
                """);
            handle.execute("""
                CREATE TRIGGER IF NOT EXISTS notes_ad AFTER DELETE ON notes BEGIN
                    INSERT INTO notes_fts(notes_fts, rowid, title, content, tags)
                    VALUES ('delete', old.id, old.title, old.content, old.tags);
                END
                """);
            handle.execute("""
                CREATE TRIGGER IF NOT EXISTS notes_au AFTER UPDATE ON notes BEGIN
                    INSERT INTO notes_fts(notes_fts, rowid, title, content, tags)
                    VALUES ('delete', old.id, old.title, old.content, old.tags);
                    INSERT INTO notes_fts(rowid, title, content, tags)
                    VALUES (new.id, new.title, new.content, new.tags);
                END
                """);
        });
    }

    static UpsertResult upsert(
        Path applicationRoot,
        String rawArea,
        String rawTitle,
        String content,
        String source,
        List<String> tags
    ) {
        Objects.requireNonNull(applicationRoot, "applicationRoot");
        if (content == null || content.isBlank()) {
            throw new IllegalArgumentException("Note content must not be blank.");
        }
        String area = normalizeArea(rawArea);
        String cleanContent = content.strip();
        String title = (rawTitle != null && !rawTitle.isBlank())
            ? rawTitle.strip()
            : deriveTitle(cleanContent);
        String cleanSource = source == null ? "" : source.strip();
        String joinedTags = encodeTags(tags);
        String now = Instant.now().toString();

        Jdbi jdbi = open(applicationRoot, area);
        return jdbi.inTransaction(handle -> {
            // The first statement takes the write lock, avoiding a deferred read-to-write race.
            Long existingId = handle.createQuery("""
                UPDATE notes SET content = :content, source = :source, tags = :tags, updated_at = :updatedAt
                WHERE id = (SELECT id FROM notes WHERE title = :title COLLATE NOCASE
                    AND indexed_document = 0 AND (:explicitTitle OR (content = :content AND source = :source))
                    ORDER BY id DESC LIMIT 1)
                RETURNING id
                """).bind("title", title)
                .bind("explicitTitle", rawTitle != null && !rawTitle.isBlank())
                .bind("content", cleanContent).bind("source", cleanSource)
                .bind("tags", joinedTags).bind("updatedAt", now)
                .mapTo(Long.class).findOne().orElse(null);

            long id;
            boolean created = existingId == null;
            if (!created) {
                id = existingId;
            } else {
                id = handle.createUpdate("""
                    INSERT INTO notes (title, content, source, tags, created_at, updated_at)
                    VALUES (:title, :content, :source, :tags, :createdAt, :updatedAt)
                    """)
                    .bind("title", title)
                    .bind("content", cleanContent)
                    .bind("source", cleanSource)
                    .bind("tags", joinedTags)
                    .bind("createdAt", now)
                    .bind("updatedAt", now)
                    .executeAndReturnGeneratedKeys("id")
                    .mapTo(Long.class)
                    .one();
            }

            int total = handle.createQuery("SELECT COUNT(*) FROM notes").mapTo(Integer.class).one();
            return new UpsertResult(id, area, title, created, total);
        });
    }

    /** Replaces exactly the indexed passages of one source document in a single transaction. */
    public static void replaceDocument(Path root, String area, String source, String fileName,
                                       List<String> chunks, List<String> tags) {
        String now = Instant.now().toString();
        String joinedTags = encodeTags(tags);
        open(root, area).useTransaction(handle -> {
            handle.createUpdate("""
                DELETE FROM notes WHERE source = :source AND indexed_document = 1
                """).bind("source", source).execute();
            var batch = handle.prepareBatch("""
                INSERT INTO notes (title, content, source, tags, indexed_document, created_at, updated_at)
                VALUES (:title, :content, :source, :tags, 1, :now, :now)
                """);
            for (int i = 0; i < chunks.size(); i++) {
                String title = chunks.size() == 1 ? fileName
                    : fileName + " (part " + (i + 1) + "/" + chunks.size() + ")";
                batch.bind("title", title).bind("content", chunks.get(i))
                    .bind("source", source).bind("tags", joinedTags).bind("now", now).add();
            }
            if (!chunks.isEmpty()) batch.execute();
        });
    }

    static List<StoredNote> searchCandidates(Path applicationRoot, String rawArea, String query, int limit) {
        String ftsQuery = buildFtsQuery(query);
        if (ftsQuery.isEmpty()) return List.of();
        String area = normalizeArea(rawArea);
        int boundedLimit = Math.max(1, Math.min(limit, 200));
        return open(applicationRoot, area).withHandle(handle -> handle.createQuery("""
            SELECT n.id, n.title, n.content, n.source, n.tags, n.created_at, n.updated_at,
                   -bm25(notes_fts) AS score
            FROM notes_fts f JOIN notes n ON n.id = f.rowid
            WHERE notes_fts MATCH :query
            ORDER BY bm25(notes_fts), n.id
            LIMIT :limit
            """).bind("query", ftsQuery).bind("limit", boundedLimit)
            .map((rs, ctx) -> mapRow(rs)).list());
    }

    static String buildFtsQuery(String rawQuery) {
        if (rawQuery == null || rawQuery.isBlank()) {
            return "";
        }
        var tokens = new LinkedHashSet<String>();
        Matcher matcher = WORD_TOKEN.matcher(rawQuery);
        while (matcher.find() && tokens.size() < 16) {
            String token = matcher.group().toLowerCase(Locale.ROOT);
            if (!token.isEmpty()) {
                tokens.add("\"" + token + "\"*");
            }
        }
        return String.join(" OR ", tokens);
    }

    static String deriveTitle(String content) {
        String firstLine = content.lines()
            .map(String::strip)
            .filter(line -> !line.isEmpty())
            .findFirst()
            .orElse("Note");
        if (firstLine.length() <= 72) {
            return firstLine;
        }
        return firstLine.substring(0, 69).stripTrailing() + "...";
    }

    static String encodeTags(List<String> tags) {
        if (tags == null || tags.isEmpty()) {
            return "";
        }
        var unique = new LinkedHashSet<String>();
        for (String tag : tags) {
            if (tag != null && !tag.isBlank()) {
                unique.add(tag.strip().replace(",", " "));
            }
        }
        return String.join(",", unique);
    }

    static List<String> decodeTags(String joined) {
        if (joined == null || joined.isBlank()) {
            return List.of();
        }
        return Arrays.stream(joined.split(","))
            .map(String::strip)
            .filter(s -> !s.isEmpty())
            .toList();
    }

    private static StoredNote mapRow(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new StoredNote(
            rs.getLong("id"),
            rs.getString("title"),
            rs.getString("content"),
            rs.getString("source"),
            decodeTags(rs.getString("tags")),
            rs.getString("created_at"),
            rs.getString("updated_at"),
            rs.getDouble("score")
        );
    }
}
