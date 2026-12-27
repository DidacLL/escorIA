package escoria.toolkit;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.core.Routine;
import escoria.protocol.ApplicationPaths;
import escoria.protocol.CompilationResult;
import escoria.protocol.RoutineSource;
import escoria.toolkit.ComputationalStateStore.Metadata;
import escoria.toolkit.RetainedInformation.Format;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.core.JacksonException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RetainedInformationTest {

    @TempDir
    Path tempDir;

    public record SampleNote(String title, int count, List<String> tags) {}

    public record AuditEvent(String actor, int step) {}

    @Test
    void constructorRejectsNullRoot() {
        assertThrows(NullPointerException.class, () -> new RetainedInformation(null));
    }

    @Test
    void textAndLinesRoundTripAndUpdateAcrossSeparateInstances() {
        var sessionOne = new RetainedInformation(tempDir);

        assertTrue(sessionOne.findText("notes", "summary").isEmpty());
        assertEquals("fallback", sessionOne.readText("notes", "summary", "fallback"));
        assertEquals(List.of(), sessionOne.readLines("notes", "log"));

        sessionOne.writeText("notes", "summary", "Initial — café Δ");
        assertEquals("Initial — café Δ\nRevised", sessionOne.updateText("notes", "summary",
                current -> current + "\nRevised"));
        assertEquals("created", sessionOne.updateText("notes", "fresh", current -> {
            assertEquals("", current);
            return "created";
        }));

        sessionOne.writeLines("notes", "log", List.of("alpha", "beta"));
        List<String> afterAppend = sessionOne.appendLine("notes", "log", "gamma");
        assertEquals(List.of("alpha", "beta", "gamma"), afterAppend);
        assertThrows(UnsupportedOperationException.class, () -> afterAppend.add("delta"));

        List<String> afterUpdate = sessionOne.updateLines("notes", "log", lines -> {
            lines.removeFirst();
            lines.add("delta");
            return lines;
        });
        assertEquals(List.of("beta", "gamma", "delta"), afterUpdate);
        assertThrows(UnsupportedOperationException.class, () -> afterUpdate.add("epsilon"));

        // Separate RetainedInformation instance simulates a subsequent session reading from disk.
        var sessionTwo = new RetainedInformation(tempDir);
        assertEquals(Optional.of("Initial — café Δ\nRevised"), sessionTwo.findText("notes", "summary"));
        assertEquals("Initial — café Δ\nRevised", sessionTwo.readText("notes", "summary", "fallback"));
        assertEquals(Optional.of("created"), sessionTwo.findText("notes", "fresh"));
        List<String> readLines = sessionTwo.readLines("notes", "log");
        assertEquals(List.of("beta", "gamma", "delta"), readLines);
        assertThrows(UnsupportedOperationException.class, () -> readLines.add("omega"));
    }

    @Test
    void propertiesRoundTripCaseDistinctOrderingAndUpdateAcrossInstances() {
        var sessionOne = new RetainedInformation(tempDir);

        assertEquals(Map.of(), sessionOne.readEntries("prefs", "settings"));
        assertTrue(sessionOne.getEntry("prefs", "settings", "missing").isEmpty());

        var initial = new LinkedHashMap<String, String>();
        initial.put("b", "lower-b");
        initial.put("a", "lower-a");
        initial.put("B", "upper-B");
        initial.put("A", "upper-A");
        initial.put("greeting", "café — Δ");
        sessionOne.writeEntries("prefs", "settings", initial);

        sessionOne.putEntry("prefs", "settings", "theme", "light");
        Map<String, String> updated = sessionOne.updateEntries("prefs", "settings", entries -> {
            entries.put("theme", "dark");
            entries.remove("b");
            return entries;
        });
        assertThrows(UnsupportedOperationException.class, () -> updated.put("extra", "1"));
        assertEquals(List.of("A", "a", "B", "greeting", "theme"), new ArrayList<>(updated.keySet()));

        var sessionTwo = new RetainedInformation(tempDir);
        Map<String, String> reloaded = sessionTwo.readEntries("prefs", "settings");
        assertThrows(UnsupportedOperationException.class, () -> reloaded.put("extra", "1"));
        assertEquals(List.of("A", "a", "B", "greeting", "theme"), new ArrayList<>(reloaded.keySet()));
        assertEquals(Optional.of("upper-A"), sessionTwo.getEntry("prefs", "settings", "A"));
        assertEquals(Optional.of("lower-a"), sessionTwo.getEntry("prefs", "settings", "a"));
        assertEquals(Optional.of("café — Δ"), sessionTwo.getEntry("prefs", "settings", "greeting"));
        assertEquals(Optional.of("dark"), sessionTwo.getEntry("prefs", "settings", "theme"));
    }

    @Test
    void propertiesFileIsDeterministicWithoutTimestampAndEscapesSpecialCharacters() throws IOException {
        var info = new RetainedInformation(tempDir);
        var entries = new LinkedHashMap<String, String>();
        entries.put("z=key:1", "  leading and trailing  ");
        entries.put("a key#2!\\x", "line1\nline2\tTabbed\r\f\\end=:#!");
        entries.put("B", "upper");
        entries.put("b", "lower");

        info.writeEntries("prefs", "deterministic", entries);
        Path file = info.pathOf(Format.PROPERTIES, "prefs", "deterministic");
        String firstRaw = Files.readString(file, StandardCharsets.UTF_8);

        // No volatile timestamp comment lines, and deterministic ENTRY_KEY_ORDER on disk.
        List<String> rawLines = firstRaw.lines().toList();
        assertEquals(4, rawLines.size());
        assertTrue(rawLines.stream().noneMatch(line -> line.startsWith("#")));
        assertTrue(rawLines.get(0).startsWith("a\\ key\\#2\\!\\\\x="));
        assertTrue(rawLines.get(1).startsWith("B="));
        assertTrue(rawLines.get(2).startsWith("b="));
        assertTrue(rawLines.get(3).startsWith("z\\=key\\:1="));

        // Round-trips cleanly through Properties.load.
        Map<String, String> reloaded = new RetainedInformation(tempDir).readEntries("prefs", "deterministic");
        assertEquals(List.of("a key#2!\\x", "B", "b", "z=key:1"), new ArrayList<>(reloaded.keySet()));
        assertEquals("  leading and trailing  ", reloaded.get("z=key:1"));
        assertEquals("line1\nline2\tTabbed\r\f\\end=:#!", reloaded.get("a key#2!\\x"));

        // Rewriting produces identical bytes.
        info.writeEntries("prefs", "deterministic", entries);
        assertEquals(firstRaw, Files.readString(file, StandardCharsets.UTF_8));
    }

    @Test
    void jsonRecordsListsMapsAndLiteralNullHandleAcrossInstances() throws IOException {
        var sessionOne = new RetainedInformation(tempDir);
        var fallback = new SampleNote("default", 0, List.of());

        assertTrue(sessionOne.findJson("records", "note", SampleNote.class).isEmpty());
        assertEquals(fallback, sessionOne.readJson("records", "note", SampleNote.class, fallback));
        assertEquals(List.of(), sessionOne.readJsonList("records", "events", AuditEvent.class));
        assertEquals(Map.of(), sessionOne.readJsonMap("records", "ordered", Integer.class));

        var note = new SampleNote("Report", 1, List.of("v1"));
        sessionOne.writeJson("records", "note", note);
        SampleNote updatedNote = sessionOne.updateJson("records", "note", SampleNote.class, current -> {
            SampleNote prev = current.orElseThrow();
            return new SampleNote(prev.title(), prev.count() + 1, List.of("v1", "v2"));
        });
        assertEquals(new SampleNote("Report", 2, List.of("v1", "v2")), updatedNote);

        sessionOne.writeJsonList("records", "events", List.of(new AuditEvent("init", 1)));
        List<AuditEvent> appendedList = sessionOne.appendJsonList(
                "records", "events", AuditEvent.class, new AuditEvent("check", 2));
        assertEquals(List.of(new AuditEvent("init", 1), new AuditEvent("check", 2)), appendedList);
        assertThrows(UnsupportedOperationException.class, () -> appendedList.add(new AuditEvent("x", 3)));

        List<AuditEvent> updatedList = sessionOne.updateJsonList("records", "events", AuditEvent.class, items -> {
            items.add(new AuditEvent("finish", 3));
            return items;
        });
        assertThrows(UnsupportedOperationException.class, () -> updatedList.add(new AuditEvent("x", 4)));

        var initialMap = new LinkedHashMap<String, Integer>();
        initialMap.put("zebra", 10);
        initialMap.put("alpha", 20);
        initialMap.put("middle", 30);
        sessionOne.writeJsonMap("records", "ordered", initialMap);
        Map<String, Integer> updatedMap = sessionOne.updateJsonMap("records", "ordered", Integer.class, entries -> {
            entries.put("beta", 40);
            return entries;
        });
        assertThrows(UnsupportedOperationException.class, () -> updatedMap.put("x", 1));
        assertEquals(List.of("zebra", "alpha", "middle", "beta"), new ArrayList<>(updatedMap.keySet()));

        // Literal JSON null files behave cleanly as absent/empty.
        Files.writeString(sessionOne.pathOf(Format.JSON, "records", "null-record"), "null\n", StandardCharsets.UTF_8);
        Files.writeString(sessionOne.pathOf(Format.JSON, "records", "null-list"), "null", StandardCharsets.UTF_8);
        Files.writeString(sessionOne.pathOf(Format.JSON, "records", "null-map"), "null", StandardCharsets.UTF_8);

        var sessionTwo = new RetainedInformation(tempDir);
        assertEquals(Optional.of(updatedNote), sessionTwo.findJson("records", "note", SampleNote.class));
        assertEquals(updatedNote, sessionTwo.readJson("records", "note", SampleNote.class, fallback));
        assertEquals(
                List.of(new AuditEvent("init", 1), new AuditEvent("check", 2), new AuditEvent("finish", 3)),
                sessionTwo.readJsonList("records", "events", AuditEvent.class));
        Map<String, Integer> reloadedMap = sessionTwo.readJsonMap("records", "ordered", Integer.class);
        assertEquals(List.of("zebra", "alpha", "middle", "beta"), new ArrayList<>(reloadedMap.keySet()));
        assertEquals(40, reloadedMap.get("beta"));
        assertThrows(UnsupportedOperationException.class, () -> reloadedMap.put("x", 1));

        assertTrue(sessionTwo.findJson("records", "null-record", SampleNote.class).isEmpty());
        assertEquals(fallback, sessionTwo.readJson("records", "null-record", SampleNote.class, fallback));
        assertEquals(List.of(), sessionTwo.readJsonList("records", "null-list", AuditEvent.class));
        assertEquals(Map.of(), sessionTwo.readJsonMap("records", "null-map", Integer.class));
    }

    @Test
    void lifecycleExistsDeleteListAndPathOfBehaveCorrectly() throws IOException {
        var info = new RetainedInformation(tempDir);

        Path expected = tempDir.resolve("ns1").resolve("item_1.json").toAbsolutePath().normalize();
        assertEquals(expected, info.pathOf(Format.JSON, "ns1", "item_1"));
        assertEquals(List.of(), info.list(Format.TEXT, "missing-ns"));

        assertFalse(info.exists(Format.TEXT, null, "name"));
        assertFalse(info.exists(Format.TEXT, " ", "name"));
        assertFalse(info.exists(Format.TEXT, "ns1", null));
        assertFalse(info.exists(Format.TEXT, "ns1", " "));
        assertThrows(IllegalArgumentException.class, () -> info.exists(null, "ns1", "name"));
        assertThrows(IllegalArgumentException.class, () -> info.exists(Format.TEXT, "../bad", "name"));
        assertThrows(IllegalArgumentException.class, () -> info.exists(Format.TEXT, "ns1", "../bad"));

        info.writeText("ns1", "zebra", "z");
        info.writeText("ns1", "alpha", "a");
        info.writeJson("ns1", "alpha", Map.of("k", "v"));
        info.writeEntries("ns1", "cfg", Map.of("k", "v"));

        // Add files/directories that list() must ignore.
        Path nsDir = tempDir.resolve("ns1");
        Files.writeString(nsDir.resolve("info-123.tmp"), "ignore");
        Files.writeString(nsDir.resolve(".hidden.txt"), "owner note");
        Files.writeString(nsDir.resolve("Estat del projecte.txt"), "owner data");
        info.writeText("ns1", "Qüestió", "text");
        Files.createDirectory(nsDir.resolve("nested.txt"));

        assertTrue(info.exists(Format.TEXT, "ns1", "alpha"));
        assertTrue(info.exists(Format.JSON, "ns1", "alpha"));
        assertTrue(info.exists(Format.PROPERTIES, "ns1", "cfg"));

        List<String> textNames = info.list(Format.TEXT, "ns1");
        assertEquals(List.of(".hidden", "Estat del projecte", "Qüestió", "alpha", "zebra"), textNames);
        assertEquals("owner data", info.findText("ns1", "Estat del projecte").orElseThrow());
        assertEquals("text", info.findText("ns1", "Qüestió").orElseThrow());
        assertThrows(UnsupportedOperationException.class, () -> textNames.add("extra"));
        assertEquals(List.of("alpha"), info.list(Format.JSON, "ns1"));
        assertEquals(List.of("cfg"), info.list(Format.PROPERTIES, "ns1"));

        assertTrue(info.delete(Format.TEXT, "ns1", "alpha"));
        assertFalse(info.delete(Format.TEXT, "ns1", "alpha"));
        assertFalse(info.exists(Format.TEXT, "ns1", "alpha"));
        assertTrue(info.exists(Format.JSON, "ns1", "alpha"));
        assertEquals(List.of(".hidden", "Estat del projecte", "Qüestió", "zebra"), info.list(Format.TEXT, "ns1"));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", ".", "..", "a/b", "a\\b", "drive:path", "trailing.", "trailing ", "a?b"})
    void invalidSegmentsAreRejected(String badSegment) {
        var info = new RetainedInformation(tempDir);
        assertThrows(IllegalArgumentException.class, () -> info.pathOf(Format.TEXT, badSegment, "valid"));
        assertThrows(IllegalArgumentException.class, () -> info.pathOf(Format.TEXT, "valid", badSegment));
        assertThrows(IllegalArgumentException.class, () -> info.list(Format.TEXT, badSegment));
        assertThrows(IllegalArgumentException.class, () -> info.delete(Format.TEXT, "valid", badSegment));
    }

    @ParameterizedTest
    @ValueSource(strings = {"CON", "PRN", "AUX", "NUL", "COM1", "LPT1", "nul"})
    void windowsReservedNamesAreRejectedWithoutCreatingDirectoriesOrReadingDevice(String reserved) {
        var info = new RetainedInformation(tempDir);

        assertThrows(IllegalArgumentException.class, () -> info.pathOf(Format.TEXT, reserved, "valid"));
        assertThrows(IllegalArgumentException.class, () -> info.pathOf(Format.TEXT, "valid", reserved));
        assertThrows(IllegalArgumentException.class, () -> info.findText(reserved, "valid"));
        assertThrows(IllegalArgumentException.class, () -> info.findText("valid", reserved));
        assertThrows(IllegalArgumentException.class, () -> info.writeText(reserved, "valid", "x"));
        assertThrows(IllegalArgumentException.class, () -> info.writeText("valid", reserved, "x"));
        assertThrows(IllegalArgumentException.class, () -> info.exists(Format.TEXT, reserved, "valid"));
        assertThrows(IllegalArgumentException.class, () -> info.exists(Format.TEXT, "valid", reserved));
        assertThrows(IllegalArgumentException.class, () -> info.list(Format.TEXT, reserved));
        assertThrows(IllegalArgumentException.class, () -> info.delete(Format.TEXT, "valid", reserved));

        assertFalse(Files.exists(tempDir.resolve(reserved)));
        assertFalse(Files.exists(tempDir.resolve("valid")));
    }

    @Test
    void validLongNamesAreNotLimitedByAnArbitraryIdentifierLength() {
        var info = new RetainedInformation(tempDir);
        String entry = "a".repeat(150);
        Path target = info.pathOf(Format.TEXT, "owner notes", entry);
        assertEquals(tempDir.resolve("owner notes").resolve(entry + ".txt"), target);
        info.writeText("owner notes", entry, "actual filename including extension");
        assertEquals("actual filename including extension", info.findText("owner notes", entry).orElseThrow());
        assertEquals(List.of(entry), info.list(Format.TEXT, "owner notes"));
        // A filename too long for the actual filesystem still fails as an ordinary I/O error,
        // including the extension added by the helper.
        if (System.getProperty("os.name", "").startsWith("Windows")) {
            assertThrows(java.io.UncheckedIOException.class,
                () -> info.writeText("owner notes", "a".repeat(252), "too long for NTFS with .txt"));
        }
    }

    @Test
    void lineValidationRejectsNullAndLineBreaksBeforeCreatingDirectoriesOrTempFiles() {
        var info = new RetainedInformation(tempDir);
        Path missingDir = tempDir.resolve("never-created-lines");

        assertThrows(NullPointerException.class, () -> info.writeLines("never-created-lines", "log", null));
        List<String> listWithNull = new ArrayList<>();
        listWithNull.add("ok");
        listWithNull.add(null);
        assertThrows(IllegalArgumentException.class, () -> info.writeLines("never-created-lines", "log", listWithNull));
        assertThrows(IllegalArgumentException.class, () -> info.writeLines("never-created-lines", "log", List.of("a\nb")));
        assertThrows(IllegalArgumentException.class, () -> info.writeLines("never-created-lines", "log", List.of("a\rb")));

        assertThrows(IllegalArgumentException.class, () -> info.appendLine("never-created-lines", "log", null));
        assertThrows(IllegalArgumentException.class, () -> info.appendLine("never-created-lines", "log", "line\nbreak"));
        assertThrows(IllegalArgumentException.class, () -> info.appendLine("never-created-lines", "log", "line\rbreak"));
        assertThrows(IllegalArgumentException.class, () -> info.appendLine("never-created-lines", "log", "line\r\nbreak"));

        assertThrows(NullPointerException.class, () -> info.updateLines("never-created-lines", "log", lines -> null));
        assertThrows(IllegalArgumentException.class, () -> info.updateLines("never-created-lines", "log", lines -> {
            lines.add(null);
            return lines;
        }));
        assertThrows(IllegalArgumentException.class, () -> info.updateLines("never-created-lines", "log", lines -> {
            lines.add("bad\nline");
            return lines;
        }));
        assertThrows(IllegalArgumentException.class, () -> info.updateLines("never-created-lines", "log", lines -> {
            lines.add("bad\rline");
            return lines;
        }));

        assertFalse(Files.exists(missingDir));
    }

    @Test
    void propertyAndJsonValidationRejectBadInputsAndMalformedJson() throws IOException {
        var info = new RetainedInformation(tempDir);
        Path missingDir = tempDir.resolve("never-created-props");

        assertThrows(IllegalArgumentException.class, () -> info.getEntry("never-created-props", "cfg", null));
        assertThrows(IllegalArgumentException.class, () -> info.getEntry("never-created-props", "cfg", "   "));
        assertThrows(IllegalArgumentException.class, () -> info.putEntry("never-created-props", "cfg", "", "v"));
        assertThrows(IllegalArgumentException.class, () -> info.putEntry("never-created-props", "cfg", "k", null));

        var mapWithNullVal = new LinkedHashMap<String, String>();
        mapWithNullVal.put("k", null);
        assertThrows(IllegalArgumentException.class, () -> info.writeEntries("never-created-props", "cfg", mapWithNullVal));
        assertThrows(IllegalArgumentException.class,
                () -> info.updateEntries("never-created-props", "cfg", e -> mapWithNullVal));

        var mapWithNullKey = new LinkedHashMap<String, String>();
        mapWithNullKey.put(null, "v");
        assertThrows(IllegalArgumentException.class, () -> info.writeEntries("never-created-props", "cfg", mapWithNullKey));
        assertFalse(Files.exists(missingDir));

        var jsonMapWithNullKey = new LinkedHashMap<String, Integer>();
        jsonMapWithNullKey.put(null, 1);
        assertThrows(IllegalArgumentException.class, () -> info.writeJsonMap("never-created-json", "m", jsonMapWithNullKey));
        assertThrows(NullPointerException.class, () -> info.writeJson("never-created-json", "item", null));
        assertFalse(Files.exists(tempDir.resolve("never-created-json")));

        // Malformed JSON and trailing tokens wrap JacksonException in IllegalArgumentException.
        Path malformed = info.pathOf(Format.JSON, "bad-json", "broken");
        Files.createDirectories(malformed.getParent());
        Files.writeString(malformed, "{not-valid-json", StandardCharsets.UTF_8);
        IllegalArgumentException malformedEx = assertThrows(
                IllegalArgumentException.class,
                () -> info.findJson("bad-json", "broken", SampleNote.class));
        assertInstanceOf(JacksonException.class, malformedEx.getCause());

        Path trailing = info.pathOf(Format.JSON, "bad-json", "trailing");
        Files.writeString(trailing, "{\"title\":\"ok\",\"count\":1,\"tags\":[]} trailing", StandardCharsets.UTF_8);
        IllegalArgumentException trailingEx = assertThrows(
                IllegalArgumentException.class,
                () -> info.findJson("bad-json", "trailing", SampleNote.class));
        assertInstanceOf(JacksonException.class, trailingEx.getCause());

        assertThrows(IllegalArgumentException.class,
                () -> info.readJsonList("bad-json", "broken", AuditEvent.class));
        assertThrows(IllegalArgumentException.class,
                () -> info.readJsonMap("bad-json", "broken", Integer.class));
    }

    @Test
    void atomicPreservationLeavesExistingFilesAndDirectoriesCleanWhenUpdaterFails() throws IOException {
        var info = new RetainedInformation(tempDir);

        info.writeText("atomic", "doc", "original");
        info.writeLines("atomic", "lines", List.of("one"));
        info.writeEntries("atomic", "props", Map.of("k", "v"));
        info.writeJson("atomic", "record", new SampleNote("keep", 7, List.of("a")));
        info.writeJsonList("atomic", "list", List.of("x"));
        info.writeJsonMap("atomic", "map", Map.of("m", 1));

        assertThrows(IllegalStateException.class, () -> info.updateText("atomic", "doc", s -> {
            throw new IllegalStateException("boom");
        }));
        assertThrows(NullPointerException.class, () -> info.updateText("atomic", "doc", s -> null));

        assertThrows(IllegalStateException.class, () -> info.updateLines("atomic", "lines", l -> {
            throw new IllegalStateException("boom");
        }));
        assertThrows(IllegalArgumentException.class, () -> info.updateLines("atomic", "lines", l -> List.of("bad\nline")));

        assertThrows(IllegalStateException.class, () -> info.updateEntries("atomic", "props", m -> {
            throw new IllegalStateException("boom");
        }));
        assertThrows(IllegalArgumentException.class, () -> info.updateEntries("atomic", "props", m -> Map.of(" ", "bad")));

        assertThrows(IllegalStateException.class, () -> info.updateJson("atomic", "record", SampleNote.class, v -> {
            throw new IllegalStateException("boom");
        }));
        assertThrows(NullPointerException.class, () -> info.updateJson("atomic", "record", SampleNote.class, v -> null));

        assertThrows(IllegalStateException.class, () -> info.updateJsonList("atomic", "list", String.class, l -> {
            throw new IllegalStateException("boom");
        }));
        assertThrows(NullPointerException.class, () -> info.updateJsonList("atomic", "list", String.class, l -> null));

        assertThrows(IllegalStateException.class, () -> info.updateJsonMap("atomic", "map", Integer.class, m -> {
            throw new IllegalStateException("boom");
        }));
        assertThrows(NullPointerException.class, () -> info.updateJsonMap("atomic", "map", Integer.class, m -> null));

        assertEquals(Optional.of("original"), info.findText("atomic", "doc"));
        assertEquals(List.of("one"), info.readLines("atomic", "lines"));
        assertEquals(Map.of("k", "v"), info.readEntries("atomic", "props"));
        assertEquals(Optional.of(new SampleNote("keep", 7, List.of("a"))),
                info.findJson("atomic", "record", SampleNote.class));
        assertEquals(List.of("x"), info.readJsonList("atomic", "list", String.class));
        assertEquals(Map.of("m", 1), info.readJsonMap("atomic", "map", Integer.class));

        try (var files = Files.list(tempDir.resolve("atomic"))) {
            List<String> fileNames = files.map(p -> p.getFileName().toString()).sorted().toList();
            assertEquals(
                    List.of("doc.txt", "lines.txt", "list.json", "map.json", "props.properties", "record.json"),
                    fileNames);
        }
    }

    @Test
    void concurrentWritersAndReadersHaveZeroLostUpdatesOrTornReads() throws Exception {
        var info = new RetainedInformation(tempDir);
        int writers = 6;
        int opsPerWriter = 20;
        var startGate = new CountDownLatch(1);

        try (var pool = Executors.newFixedThreadPool(writers + 2)) {
            List<Future<Void>> futures = new ArrayList<>();
            for (int w = 0; w < writers; w++) {
                int writerId = w;
                futures.add(pool.submit(() -> {
                    startGate.await();
                    for (int i = 0; i < opsPerWriter; i++) {
                        String token = "w" + writerId + "-" + i;
                        info.appendLine("concurrent", "lines", token);
                        info.updateJsonList("concurrent", "events", String.class, list -> {
                            list.add(token);
                            return list;
                        });
                        info.putEntry("concurrent", "entries", token, Integer.toString(i));
                    }
                    return null;
                }));
            }
            for (int r = 0; r < 2; r++) {
                futures.add(pool.submit(() -> {
                    startGate.await();
                    for (int i = 0; i < opsPerWriter; i++) {
                        List<String> lines = info.readLines("concurrent", "lines");
                        List<String> json = info.readJsonList("concurrent", "events", String.class);
                        Map<String, String> props = info.readEntries("concurrent", "entries");
                        assertTrue(lines.size() <= writers * opsPerWriter);
                        assertTrue(json.size() <= writers * opsPerWriter);
                        assertTrue(props.size() <= writers * opsPerWriter);
                    }
                    return null;
                }));
            }

            startGate.countDown();
            for (Future<Void> future : futures) {
                future.get(30, TimeUnit.SECONDS);
            }
        }

        int expectedTotal = writers * opsPerWriter;
        List<String> finalLines = info.readLines("concurrent", "lines");
        List<String> finalJson = info.readJsonList("concurrent", "events", String.class);
        Map<String, String> finalProps = info.readEntries("concurrent", "entries");

        assertEquals(expectedTotal, finalLines.size());
        assertEquals(expectedTotal, finalJson.size());
        assertEquals(expectedTotal, finalProps.size());
        for (int w = 0; w < writers; w++) {
            for (int i = 0; i < opsPerWriter; i++) {
                String token = "w" + w + "-" + i;
                assertTrue(finalLines.contains(token), () -> "Missing line token " + token);
                assertTrue(finalJson.contains(token), () -> "Missing JSON token " + token);
                assertEquals(Integer.toString(i), finalProps.get(token));
            }
        }
    }

    @Test
    void crossExecutionReuseAcrossCoreRestartsFromOrdinaryJavaAndCompiledRoutine() throws Exception {
        String javaBin = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        String classpath = System.getProperty("java.class.path");
        Path harnessRoot = tempDir.resolve("escoria-root");
        Path logFile = tempDir.resolve("core-restart-harness.log");

        var process = new ProcessBuilder(
                javaBin,
                "-Descoria.root=" + harnessRoot.toAbsolutePath(),
                "-cp", classpath,
                CoreRestartHarness.class.getName()
        ).redirectErrorStream(true).redirectOutput(logFile.toFile()).start();

        boolean completed;
        try {
            completed = process.waitFor(30, TimeUnit.SECONDS);
            if (!completed) {
                process.destroyForcibly();
            }
        } finally {
            process.destroyForcibly();
        }

        String output = Files.exists(logFile) ? Files.readString(logFile, StandardCharsets.UTF_8) : "";
        assertTrue(completed, "CoreRestartHarness timed out:\n" + output);
        assertEquals(0, process.exitValue(), "CoreRestartHarness failed:\n" + output);
        assertTrue(output.contains("CORE_RESTART_OK"), "Unexpected harness output:\n" + output);
    }

    /** Package-private ordinary Java Operation using ComputationalStateStore and RetainedInformation. */
    static class RetainedCounterOperation extends Operation<String, String> {

        private static final Metadata META = Metadata.format("counter-v1");

        RetainedCounterOperation(Core core) {
            super(core);
        }

        @Override
        protected String execute(String input, Consumer<String> output) {
            var state = new ComputationalStateStore();
            var info = new RetainedInformation();
            try {
                int count = state.update("ordinary-op", "counter", META, Integer.class,
                        current -> current.orElse(0) + 1);
                List<String> history = info.appendLine("ordinary-op", "inputs", input);
                return count + ":" + String.join(",", history);
            } catch (IOException failure) {
                throw new IllegalStateException(failure);
            }
        }
    }

    /** Package-private ordinary Java Routine composing RetainedCounterOperation and RetainedInformation. */
    static class RetainedHistoryRoutine extends Routine<String, String> {

        private static final Metadata META = Metadata.format("counter-v1");

        RetainedHistoryRoutine(Core core) {
            super(core);
        }

        @Override
        protected String execute(String input, Consumer<String> output) {
            String opResult = core.run(new RetainedCounterOperation(core), input).await();
            var state = new ComputationalStateStore();
            var info = new RetainedInformation();
            try {
                int count = state.find("ordinary-op", "counter", META, Integer.class).orElseThrow();
                Map<String, Integer> map = info.updateJsonMap("ordinary-op", "counts", Integer.class, entries -> {
                    entries.put(input, count);
                    return entries;
                });
                return opResult + "|" + map.toString();
            } catch (IOException failure) {
                throw new IllegalStateException(failure);
            }
        }
    }

    /** Forked subprocess harness verifying real Core restarts with zero pollution to the repo workspace. */
    public static final class CoreRestartHarness {

        public static void main(String[] args) throws Exception {
            Path expectedRoot = Path.of(System.getProperty("escoria.root")).toAbsolutePath().normalize();
            if (!expectedRoot.equals(ApplicationPaths.ROOT.toAbsolutePath().normalize())) {
                throw new AssertionError("Expected isolated escoria.root=" + expectedRoot
                        + " but ApplicationPaths.ROOT=" + ApplicationPaths.ROOT);
            }

            String compiledClassName = "escoria.custom.CompiledRetentionRoutine_"
                    + UUID.randomUUID().toString().replace("-", "");

            Core core = new Core(ApplicationPaths.ROOT, 0);
            try {
                // Session 1: compile Routine using default RetainedInformation() and exercise ordinary Operation/Routine.
                core.start();
                var source = new RoutineSource(
                        compiledClassName,
                        "Compiled Retention Routine",
                        "Stores, retrieves, and updates retained information across restarts.",
                        null,
                        String.class.getName(),
                        String.class.getName(),
                        false,
                        List.of(
                                "escoria.toolkit.RetainedInformation",
                                "java.util.List",
                                "java.util.Map"
                        ),
                        List.of(),
                        """
                        var info = new RetainedInformation();
                        List<String> lines = info.appendLine("compiled-routine", "history", input);
                        Map<String, String> props = info.updateEntries("compiled-routine", "stats", entries -> {
                            int next = Integer.parseInt(entries.getOrDefault("runs", "0")) + 1;
                            entries.put("runs", Integer.toString(next));
                            entries.put("last", input);
                            return entries;
                        });
                        List<String> events = info.appendJsonList("compiled-routine", "events", String.class,
                                props.get("runs") + ":" + input);
                        return props.get("runs") + "|" + String.join(",", lines) + "|" + String.join(",", events);
                        """);
                CompilationResult compilation = core.getRoutineCompiler().compile(source);
                if (!compilation.successful()) {
                    throw new AssertionError("Compilation failed: " + compilation.diagnostics());
                }

                String ordinaryRun1 = core.run(new RetainedHistoryRoutine(core), "alpha").await();
                assertEqual("1:alpha|{alpha=1}", ordinaryRun1, "ordinaryRun1");

                // Restart 1: Core discovers compiled Routine from ApplicationPaths.CLASSES.
                core.stop();
                core = new Core(ApplicationPaths.ROOT, 0);
                core.start();

                var operationInfo = core.getOperations().get(compiledClassName);
                if (operationInfo == null) {
                    throw new AssertionError("Compiled Routine not discovered after Core restart: " + compiledClassName);
                }
                @SuppressWarnings("unchecked")
                var compiledType = (Class<? extends Operation<String, String>>) operationInfo.type();

                String compiledRun1 = core.run(compiledType, "first").await();
                assertEqual("1|first|1:first", compiledRun1, "compiledRun1");

                String compiledRun2 = core.run(compiledType, "second").await();
                assertEqual("2|first,second|1:first,2:second", compiledRun2, "compiledRun2");

                String ordinaryRun2 = core.run(new RetainedHistoryRoutine(core), "beta").await();
                assertEqual("2:alpha,beta|{alpha=1, beta=2}", ordinaryRun2, "ordinaryRun2");

                // Restart 2: verify compiled Routine and ordinary Routine retrieve & reuse state across restart.
                core.stop();
                core = new Core(ApplicationPaths.ROOT, 0);
                core.start();

                @SuppressWarnings("unchecked")
                var compiledTypeAfterRestart = (Class<? extends Operation<String, String>>)
                        core.getOperations().get(compiledClassName).type();

                String compiledRun3 = core.run(compiledTypeAfterRestart, "third").await();
                assertEqual("3|first,second,third|1:first,2:second,3:third", compiledRun3, "compiledRun3");

                String ordinaryRun3 = core.run(new RetainedHistoryRoutine(core), "gamma").await();
                assertEqual("3:alpha,beta,gamma|{alpha=1, beta=2, gamma=3}", ordinaryRun3, "ordinaryRun3");

                var verifyInfo = new RetainedInformation();
                assertEqual(List.of("first", "second", "third"),
                        verifyInfo.readLines("compiled-routine", "history"), "persisted compiled history");
                assertEqual(Optional.of("3"),
                        verifyInfo.getEntry("compiled-routine", "stats", "runs"), "persisted compiled run count");
                assertEqual(List.of("1:first", "2:second", "3:third"),
                        verifyInfo.readJsonList("compiled-routine", "events", String.class), "persisted compiled events");
                assertEqual(List.of("alpha", "beta", "gamma"),
                        verifyInfo.readLines("ordinary-op", "inputs"), "persisted ordinary lines");

                var verifyStore = new ComputationalStateStore();
                assertEqual(Optional.of(3),
                        verifyStore.find("ordinary-op", "counter", Metadata.format("counter-v1"), Integer.class),
                        "persisted computational state");

                System.out.println("CORE_RESTART_OK");
            } finally {
                core.stop();
            }
        }

        private static void assertEqual(Object expected, Object actual, String label) {
            if (!java.util.Objects.equals(expected, actual)) {
                throw new AssertionError(label + " mismatch: expected=" + expected + " actual=" + actual);
            }
        }
    }
}
