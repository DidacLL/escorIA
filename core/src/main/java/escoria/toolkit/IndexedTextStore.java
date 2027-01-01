package escoria.toolkit;

import escoria.protocol.ApplicationPaths;

import org.jdbi.v3.core.Jdbi;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Instant;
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
 * A named, persistent collection of searchable text entries. The Toolkit owns the
 * SQLite index and its transactions; callers supply ordinary Java text and metadata.
 * Collections are independent and named by namespace and name.
 * <pre>{@code
 * var index = new IndexedTextStore("my-routine", "observations");
 * index.put(text);
 * var matches = index.search(query, 5);
 * }</pre>
 */
public final class IndexedTextStore {

    private final Path path;

    private static final Set<Jdbi> INITIALIZED = Collections.synchronizedSet(
        Collections.newSetFromMap(new WeakHashMap<>()));
    private static final ObjectMapper MAPPER = JsonMapper.builder().build();
    private static final Pattern WORD_TOKEN = Pattern.compile("[\\p{L}\\p{Nd}_]+");

    public record Entry(
        long id,
        String title,
        String content,
        String source,
        List<String> tags,
        String createdAt,
        String updatedAt,
        double score,
        String excerpt
    ) {}

    public record PutResult(long id, String title, boolean created, int totalEntries) {}

    /** Text and optional metadata supplied when replacing the entries from a source. */
    public record Text(String title, String content, List<String> tags) {}

    public IndexedTextStore(String namespace, String name) {
        this(ApplicationPaths.ROOT, namespace, name);
    }

    public IndexedTextStore(Path root, String namespace, String name) {
        path = ToolkitDatabase.resolvePath(root, namespace, name);
    }

    private Jdbi open() {
        try {
            Jdbi jdbi = ToolkitDatabase.open(path);
            synchronized (jdbi) {
                if (!INITIALIZED.contains(jdbi) || java.nio.file.Files.notExists(path)) {
                    ensureSchema(jdbi);
                    INITIALIZED.add(jdbi);
                }
            }
            return jdbi;
        } catch (IOException failure) {
            throw new UncheckedIOException("Cannot open text index " + path, failure);
        }
    }

    private static void ensureSchema(Jdbi jdbi) {
        ToolkitDatabase.writeTransaction(jdbi, handle -> {
            handle.execute("""
                CREATE TABLE IF NOT EXISTS entries (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    title TEXT NOT NULL,
                    content TEXT NOT NULL,
                    source TEXT NOT NULL DEFAULT '',
                    tags TEXT NOT NULL DEFAULT '',
                    source_managed INTEGER NOT NULL DEFAULT 0,
                    created_at TEXT NOT NULL,
                    updated_at TEXT NOT NULL
                )
                """);
            handle.execute("""
                CREATE INDEX IF NOT EXISTS idx_entries_title ON entries(title COLLATE NOCASE)
                """);
            handle.execute("CREATE INDEX IF NOT EXISTS idx_entries_source ON entries(source)");
            handle.execute("""
                CREATE VIRTUAL TABLE IF NOT EXISTS entries_fts USING fts5(
                    title, content, tags,
                    content='entries', content_rowid='id',
                    tokenize='unicode61 remove_diacritics 2'
                )
                """);
            handle.execute("""
                CREATE TRIGGER IF NOT EXISTS entries_ai AFTER INSERT ON entries BEGIN
                    INSERT INTO entries_fts(rowid, title, content, tags)
                    VALUES (new.id, new.title, new.content, new.tags);
                END
                """);
            handle.execute("""
                CREATE TRIGGER IF NOT EXISTS entries_ad AFTER DELETE ON entries BEGIN
                    INSERT INTO entries_fts(entries_fts, rowid, title, content, tags)
                    VALUES ('delete', old.id, old.title, old.content, old.tags);
                END
                """);
            handle.execute("""
                CREATE TRIGGER IF NOT EXISTS entries_au AFTER UPDATE ON entries BEGIN
                    INSERT INTO entries_fts(entries_fts, rowid, title, content, tags)
                    VALUES ('delete', old.id, old.title, old.content, old.tags);
                    INSERT INTO entries_fts(rowid, title, content, tags)
                    VALUES (new.id, new.title, new.content, new.tags);
                END
                """);
            return null;
        });
    }

    /** Adds text using its first nonempty line as the title. */
    public PutResult put(String content) {
        return put(null, content, null, List.of());
    }

    /** Adds text, or updates a matching explicit title within this collection. */
    public PutResult put(
        String rawTitle,
        String content,
        String source,
        List<String> tags
    ) {
        if (content == null || content.isBlank()) {
            throw new IllegalArgumentException("Text content must not be blank.");
        }
        String cleanContent = content.strip();
        String title = (rawTitle != null && !rawTitle.isBlank())
            ? rawTitle.strip()
            : deriveTitle(cleanContent);
        String cleanSource = source == null ? "" : source.strip();
        String joinedTags = encodeTags(tags);
        String now = Instant.now().toString();

        return ToolkitDatabase.writeTransaction(open(), handle -> {
            Long existingId = handle.createQuery("""
                UPDATE entries SET content = :content, source = :source, tags = :tags, updated_at = :updatedAt
                WHERE id = (SELECT id FROM entries WHERE title = :title COLLATE NOCASE
                    AND source_managed = 0 AND (:explicitTitle OR (content = :content AND source = :source))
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
                    INSERT INTO entries (title, content, source, tags, created_at, updated_at)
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

            int total = handle.createQuery("SELECT COUNT(*) FROM entries").mapTo(Integer.class).one();
            return new PutResult(id, title, created, total);
        });
    }

    /** Atomically replaces the entries managed as a group by a source. */
    public void replaceSource(String source, List<Text> texts) {
        Objects.requireNonNull(source, "source");
        String now = Instant.now().toString();
        ToolkitDatabase.writeTransaction(open(), handle -> {
            handle.createUpdate("""
                DELETE FROM entries WHERE source = :source AND source_managed = 1
                """).bind("source", source).execute();
            var batch = handle.prepareBatch("""
                INSERT INTO entries (title, content, source, tags, source_managed, created_at, updated_at)
                VALUES (:title, :content, :source, :tags, 1, :now, :now)
                """);
            for (Text text : texts) {
                batch.bind("title", text.title()).bind("content", text.content())
                    .bind("source", source).bind("tags", encodeTags(text.tags())).bind("now", now).add();
            }
            if (!texts.isEmpty()) batch.execute();
            return null;
        });
    }

    /** Returns relevant entries in full-text relevance order, up to the supplied positive limit. */
    public List<Entry> search(String query, int limit) {
        String ftsQuery = buildFtsQuery(query);
        if (ftsQuery.isEmpty()) return List.of();
        if (limit <= 0) throw new IllegalArgumentException("Candidate limit must be positive.");
        // Searching a collection that has never been populated does not create a database.
        if (java.nio.file.Files.notExists(path)) {
            return List.of();
        }
        return open().withHandle(handle -> handle.createQuery("""
            SELECT n.id, n.title, n.content, n.source, n.tags, n.created_at, n.updated_at,
                   -bm25(entries_fts) AS score,
                   snippet(entries_fts, 1, '', '', ' … ', 32) AS excerpt
            FROM entries_fts f JOIN entries n ON n.id = f.rowid
            WHERE entries_fts MATCH :query
            ORDER BY bm25(entries_fts), n.id
            LIMIT :limit
            """).bind("query", ftsQuery).bind("limit", limit)
            .map((rs, ctx) -> mapRow(rs)).list());
    }

    static String buildFtsQuery(String rawQuery) {
        if (rawQuery == null || rawQuery.isBlank()) {
            return "";
        }
        var tokens = new LinkedHashSet<String>();
        Matcher matcher = WORD_TOKEN.matcher(rawQuery);
        while (matcher.find()) {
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
            .orElse("Text");
        if (firstLine.codePointCount(0, firstLine.length()) <= 72) {
            return firstLine;
        }
        return firstLine.substring(0, firstLine.offsetByCodePoints(0, 69)).stripTrailing() + "...";
    }

    static String encodeTags(List<String> tags) {
        if (tags == null || tags.isEmpty()) {
            return "[]";
        }
        var unique = new LinkedHashSet<String>();
        for (String tag : tags) {
            if (tag != null && !tag.isBlank()) {
                unique.add(tag.strip());
            }
        }
        return MAPPER.writeValueAsString(unique);
    }

    static List<String> decodeTags(String joined) {
        if (joined == null || joined.isBlank()) {
            return List.of();
        }
        return List.of(MAPPER.readValue(joined, String[].class));
    }

    private static Entry mapRow(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Entry(
            rs.getLong("id"),
            rs.getString("title"),
            rs.getString("content"),
            rs.getString("source"),
            decodeTags(rs.getString("tags")),
            rs.getString("created_at"),
            rs.getString("updated_at"),
            rs.getDouble("score"),
            rs.getString("excerpt")
        );
    }
}
