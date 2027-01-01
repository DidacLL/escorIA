package escoria.toolkit;

import org.jdbi.v3.core.Jdbi;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ToolkitDatabaseTest {

    @Test
    void opensWalDatabaseSupportsFts5AndPersistsAcrossReopen(@TempDir Path root) throws Exception {
        Path expectedPath = ToolkitDatabase.resolvePath(root, "journal", "notes");
        assertEquals(
            root.toAbsolutePath().normalize().resolve("information").resolve("journal").resolve("notes.db"),
            expectedPath
        );

        Jdbi first = ToolkitDatabase.openForApplicationRoot(root, "journal", "notes");
        Jdbi cached = ToolkitDatabase.openForApplicationRoot(root, "journal", "notes.db");
        assertSame(first, cached);

        String journalMode = first.withHandle(h ->
            h.createQuery("PRAGMA journal_mode").mapTo(String.class).one());
        assertEquals("wal", journalMode.toLowerCase());

        first.useHandle(h -> {
            h.execute("CREATE VIRTUAL TABLE docs USING fts5(title, body)");
            h.execute("INSERT INTO docs(title, body) VALUES (?, ?)", "Architecture", "Acyclic layers keep core clean");
            h.execute("INSERT INTO docs(title, body) VALUES (?, ?)", "Cooking", "Olive oil and garlic");
        });

        ToolkitDatabase.evict(expectedPath);
        Jdbi reopened = ToolkitDatabase.open(expectedPath);
        List<String> matches = reopened.withHandle(h ->
            h.createQuery("SELECT title FROM docs WHERE docs MATCH ?")
                .bind(0, "acyclic")
                .mapTo(String.class)
                .list());
        assertEquals(List.of("Architecture"), matches);
        ToolkitDatabase.evict(expectedPath);
    }

    @Test
    void readTransactionDoesNotBlockAnotherConnectionWriting(@TempDir Path root) throws Exception {
        Path path = ToolkitDatabase.resolvePath(root, "journal", "notes");
        Jdbi database = ToolkitDatabase.open(path);
        database.useHandle(handle -> handle.execute("CREATE TABLE note (text TEXT)"));
        try (var reader = database.open(); var writer = database.open()) {
            reader.begin();
            assertEquals(0, reader.createQuery("SELECT COUNT(*) FROM note").mapTo(int.class).one());
            writer.execute("INSERT INTO note VALUES (?)", "new note");
            assertEquals(0, reader.createQuery("SELECT COUNT(*) FROM note").mapTo(int.class).one());
            reader.commit();
            assertEquals(1, reader.createQuery("SELECT COUNT(*) FROM note").mapTo(int.class).one());
        } finally {
            ToolkitDatabase.evict(path);
        }
    }

    @Test
    void resolvesOwnerDatabaseNamesAndRejectsInvalidSegments(@TempDir Path root) throws Exception {
        Path named = ToolkitDatabase.resolvePath(root, "journal", "escoria");
        assertTrue(named.startsWith(root.resolve("information")));
        ToolkitDatabase.open(named).useHandle(handle -> handle.execute("CREATE TABLE note (text TEXT)"));
        ToolkitDatabase.evict(named);
        assertThrows(IllegalArgumentException.class,
            () -> ToolkitDatabase.resolvePath(root, "../escape", "notes"));
        assertThrows(IllegalArgumentException.class,
            () -> ToolkitDatabase.resolvePath(root, "journal", "a/b"));
        assertTrue(ToolkitDatabase.resolvePath(root, "journal", "items").endsWith("items.db"));
    }
}
