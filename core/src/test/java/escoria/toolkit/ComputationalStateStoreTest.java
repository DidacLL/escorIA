package escoria.toolkit;

import escoria.toolkit.ComputationalStateStore.Artifact;
import escoria.toolkit.ComputationalStateStore.Metadata;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ComputationalStateStoreTest {

    @TempDir
    Path tempDir;

    private static final class NotSerializablePayload {
        private final String value = "not-serializable";
    }

    @Test
    void cacheEvictsLeastRecentlyUsedWeightAndCanReuseOneOversizedArtifact() throws IOException {
        Metadata metadata = Metadata.format("cache-v1");
        var cache = new ComputationalStateStore.ArtifactCache(2_048);
        Path first = tempDir.resolve("first.bin");
        Path second = tempDir.resolve("second.bin");
        Path third = tempDir.resolve("third.bin");
        Path large = tempDir.resolve("large.bin");
        Files.writeString(first, "one");
        Files.writeString(second, "two");
        Files.writeString(third, "three");
        Files.write(large, new byte[3_000]);
        var one = new Artifact<>(metadata, "one");
        var two = new Artifact<>(metadata, "two");
        var three = new Artifact<>(metadata, "three");
        var oversized = new Artifact<>(metadata, new byte[3_000]);
        var firstAttrs = Files.readAttributes(first, BasicFileAttributes.class);
        var secondAttrs = Files.readAttributes(second, BasicFileAttributes.class);
        var thirdAttrs = Files.readAttributes(third, BasicFileAttributes.class);
        var largeAttrs = Files.readAttributes(large, BasicFileAttributes.class);

        cache.put(first, one, firstAttrs);
        cache.put(second, two, secondAttrs);
        assertSame(one, cache.get(first, firstAttrs)); // makes the first entry most recently used
        cache.put(third, three, thirdAttrs);
        assertNull(cache.get(second, secondAttrs));
        assertSame(one, cache.get(first, firstAttrs));
        assertSame(three, cache.get(third, thirdAttrs));
        assertEquals("two", Files.readString(second));

        cache.put(large, oversized, largeAttrs);
        assertSame(oversized, cache.get(large, largeAttrs));
        assertNull(cache.get(first, firstAttrs));
        assertNull(cache.get(third, thirdAttrs));
        cache.put(second, two, secondAttrs);
        assertNull(cache.get(large, largeAttrs));
        assertEquals(3_000, Files.size(large));

        // A changed file invalidates its cached value, even when the file size is unchanged.
        Files.writeString(second, "new");
        Files.setLastModifiedTime(second, FileTime.fromMillis(secondAttrs.lastModifiedTime().toMillis() + 2_000));
        assertNull(cache.get(second, Files.readAttributes(second, BasicFileAttributes.class)));
        assertEquals("new", Files.readString(second));
    }

    @Test
    void pathLeasesRetireAfterUseAndKeepWaitingAcquisitionsSerialized() throws Exception {
        int initial = ToolkitFiles.activeLockCount();
        Path first = tempDir.resolve("leased");
        Path other = tempDir.resolve("other");
        var firstAttempted = new CountDownLatch(1);
        var firstAcquired = new CountDownLatch(1);
        var releaseFirst = new CountDownLatch(1);
        var secondAcquired = new CountDownLatch(1);

        try (var pool = Executors.newFixedThreadPool(2)) {
            try {
                Future<?> firstWriter;
                try (var outer = ToolkitFiles.writeLock(first)) {
                    assertEquals(initial + 1, ToolkitFiles.activeLockCount());
                    try (var nestedWrite = ToolkitFiles.writeLock(first);
                         var nestedRead = ToolkitFiles.readLock(first)) {
                        assertEquals(initial + 1, ToolkitFiles.activeLockCount());
                    }

                    firstWriter = pool.submit(() -> {
                        firstAttempted.countDown();
                        try (var lock = ToolkitFiles.writeLock(first)) {
                            firstAcquired.countDown();
                            releaseFirst.await();
                        }
                        return null;
                    });
                    assertTrue(firstAttempted.await(2, TimeUnit.SECONDS));
                    assertFalse(firstAcquired.await(50, TimeUnit.MILLISECONDS));

                    // An unrelated path must remain accessible while the first path is held.
                    pool.submit(() -> {
                        try (var lock = ToolkitFiles.writeLock(other)) {
                            return null;
                        }
                    }).get(2, TimeUnit.SECONDS);
                }

                assertTrue(firstAcquired.await(2, TimeUnit.SECONDS));
                var secondReader = pool.submit(() -> {
                    try (var lock = ToolkitFiles.readLock(first)) {
                        secondAcquired.countDown();
                        return null;
                    }
                });
                assertFalse(secondAcquired.await(50, TimeUnit.MILLISECONDS));
                releaseFirst.countDown();
                firstWriter.get(2, TimeUnit.SECONDS);
                secondReader.get(2, TimeUnit.SECONDS);
                assertTrue(secondAcquired.await(2, TimeUnit.SECONDS));
            } finally {
                releaseFirst.countDown();
            }
        }
        assertEquals(initial, ToolkitFiles.activeLockCount());

        var store = new ComputationalStateStore(tempDir);
        // Missing and distinct artifact paths must not accumulate permanent lock entries.
        for (int i = 0; i < 1_000; i++) {
            assertFalse(store.exists("missing", "item-" + i));
        }
        assertEquals(initial, ToolkitFiles.activeLockCount());
    }

    @Test
    void metadataFactoriesCreateAndValidateMetadata() {
        Metadata formatOnly = Metadata.format("baseline-v1");
        assertEquals(new Metadata("baseline-v1", null, null), formatOnly);

        Metadata vectorMeta = Metadata.vectors("vec-v2", "minilm-l6", 384);
        assertEquals(new Metadata("vec-v2", "minilm-l6", 384), vectorMeta);

        assertThrows(IllegalArgumentException.class, () -> Metadata.format(" "));
        assertThrows(IllegalArgumentException.class, () -> Metadata.format(null));
        assertThrows(IllegalArgumentException.class, () -> Metadata.vectors("vec-v2", " ", 384));
        assertThrows(IllegalArgumentException.class, () -> Metadata.vectors("vec-v2", null, 384));
        assertThrows(IllegalArgumentException.class, () -> Metadata.vectors("vec-v2", "minilm-l6", 0));
        assertThrows(IllegalArgumentException.class, () -> Metadata.vectors("vec-v2", "minilm-l6", -16));
    }

    @Test
    void existingSaveExistsLoadAndReadRemainCompatible() throws IOException {
        var store = new ComputationalStateStore(tempDir);
        Metadata meta = Metadata.format("counts-v1");

        assertFalse(store.exists("counts", "items"));
        assertThrows(NoSuchFileException.class, () -> store.load("counts", "items", meta, String.class));
        assertThrows(NoSuchFileException.class, () -> store.read("counts", "items", String.class));

        store.save("counts", "items", meta, "hello");
        assertTrue(store.exists("counts", "items"));
        assertTrue(Files.isRegularFile(tempDir.resolve("counts").resolve("items.bin")));
        assertEquals("hello", store.load("counts", "items", meta, String.class));

        Artifact<String> artifact = store.read("counts", "items", String.class);
        assertEquals(meta, artifact.metadata());
        assertEquals("hello", artifact.payload());
    }

    @Test
    void findAndFindArtifactHandleMissingHitAndMismatches() throws IOException {
        var store = new ComputationalStateStore(tempDir);
        Metadata expected = Metadata.format("schema-v1");
        Metadata other = Metadata.format("schema-v2");

        assertTrue(store.find("models", "alpha", expected, String.class).isEmpty());
        assertTrue(store.findArtifact("models", "alpha", String.class).isEmpty());

        store.save("models", "alpha", expected, "payload-v1");

        assertEquals(Optional.of("payload-v1"), store.find("models", "alpha", expected, String.class));
        Artifact<String> foundArtifact = store.findArtifact("models", "alpha", String.class).orElseThrow();
        assertEquals(expected, foundArtifact.metadata());
        assertEquals("payload-v1", foundArtifact.payload());

        assertThrows(IOException.class, () -> store.find("models", "alpha", other, String.class));
        assertThrows(IOException.class, () -> store.find("models", "alpha", expected, Integer.class));
        assertThrows(IOException.class, () -> store.findArtifact("models", "alpha", Integer.class));

        // Deleting behind the store's back must evict stale cache on next find.
        Files.delete(tempDir.resolve("models").resolve("alpha.bin"));
        assertTrue(store.find("models", "alpha", expected, String.class).isEmpty());
        assertTrue(store.findArtifact("models", "alpha", String.class).isEmpty());
    }

    @Test
    void updateCreatesUpdatesAndPreservesDiskAndCacheOnFailure() throws IOException {
        var store = new ComputationalStateStore(tempDir);
        Metadata meta = Metadata.format("counter-v1");

        // Upfront validation before any disk writes.
        assertThrows(IllegalArgumentException.class,
                () -> store.update("../bad", "x", meta, Integer.class, current -> 1));
        assertThrows(NullPointerException.class,
                () -> store.update("counters", "x", null, Integer.class, current -> 1));
        assertThrows(NullPointerException.class,
                () -> store.update("counters", "x", meta, null, current -> 1));
        assertThrows(NullPointerException.class,
                () -> store.update("counters", "x", meta, Integer.class, null));

        // Failure on non-existent target must not create parent directory or temp files.
        Path missingKindDir = tempDir.resolve("failed-kind");
        assertThrows(IllegalStateException.class, () -> store.update(
                "failed-kind", "item", meta, Integer.class,
                current -> {
                    assertTrue(current.isEmpty());
                    throw new IllegalStateException("boom");
                }));
        assertFalse(Files.exists(missingKindDir));

        assertThrows(NullPointerException.class, () -> store.update(
                "failed-kind", "item", meta, Integer.class, current -> null));
        assertFalse(Files.exists(missingKindDir));

        assertThrows(IOException.class, () -> store.update(
                "failed-kind", "item", meta, Object.class,
                current -> new NotSerializablePayload()));
        assertFalse(Files.exists(missingKindDir));

        // Normal create + update cycle.
        int created = store.update("counters", "visits", meta, Integer.class,
                current -> current.map(v -> v + 1).orElse(1));
        assertEquals(1, created);

        int incremented = store.update("counters", "visits", meta, Integer.class,
                current -> current.orElseThrow() + 4);
        assertEquals(5, incremented);

        // Failures on existing entry leave both disk and cache intact and clean up any .tmp files.
        assertThrows(IllegalStateException.class, () -> store.update(
                "counters", "visits", meta, Integer.class,
                current -> {
                    assertEquals(Optional.of(5), current);
                    throw new IllegalStateException("abort");
                }));
        assertThrows(NullPointerException.class, () -> store.update(
                "counters", "visits", meta, Integer.class, current -> null));
        assertThrows(IOException.class, () -> store.update(
                "counters", "visits", meta, Object.class, current -> new NotSerializablePayload()));

        // Incompatible metadata / payloadType does not invoke updater.
        AtomicBoolean invoked = new AtomicBoolean(false);
        assertThrows(IOException.class, () -> store.update(
                "counters", "visits", Metadata.format("counter-v2"), Integer.class,
                current -> {
                    invoked.set(true);
                    return 99;
                }));
        assertThrows(IOException.class, () -> store.update(
                "counters", "visits", meta, String.class,
                current -> {
                    invoked.set(true);
                    return "wrong";
                }));
        assertFalse(invoked.get());

        // Existing value and cache remain intact, with no lingering .tmp files.
        assertEquals(Optional.of(5), store.find("counters", "visits", meta, Integer.class));
        assertEquals(5, new ComputationalStateStore(tempDir).load("counters", "visits", meta, Integer.class));
        try (var files = Files.list(tempDir.resolve("counters"))) {
            assertEquals(List.of("visits.bin"), files.map(p -> p.getFileName().toString()).toList());
        }

        // External deletion before update clears stale cache so updater observes Optional.empty().
        Files.delete(tempDir.resolve("counters").resolve("visits.bin"));
        int recreated = store.update("counters", "visits", meta, Integer.class,
                current -> {
                    assertTrue(current.isEmpty());
                    return 42;
                });
        assertEquals(42, recreated);
    }

    @Test
    void updateEliminatesLostUpdatesUnderConcurrentWriters() throws Exception {
        var store = new ComputationalStateStore(tempDir);
        Metadata meta = Metadata.format("counter-v1");
        int threads = 8;
        int incrementsPerThread = 25;

        var startGate = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(threads)) {
            List<Future<Void>> futures = new ArrayList<>();
            for (int t = 0; t < threads; t++) {
                futures.add(pool.submit(() -> {
                    startGate.await();
                    for (int i = 0; i < incrementsPerThread; i++) {
                        store.update("concurrent", "total", meta, Integer.class,
                                current -> current.orElse(0) + 1);
                    }
                    return null;
                }));
            }
            startGate.countDown();
            for (Future<Void> future : futures) {
                future.get(30, TimeUnit.SECONDS);
            }
        }

        assertEquals(Optional.of(threads * incrementsPerThread),
                store.find("concurrent", "total", meta, Integer.class));
        assertEquals(threads * incrementsPerThread,
                new ComputationalStateStore(tempDir).load("concurrent", "total", meta, Integer.class));
    }

    @Test
    void deleteRemovesFileAndEvictsInMemoryCache() throws IOException {
        var store = new ComputationalStateStore(tempDir);
        Metadata meta = Metadata.format("state-v1");
        store.save("cache-test", "entry", meta, "cached-value");

        // Warm cache via read.
        assertEquals("cached-value", store.read("cache-test", "entry", String.class).payload());

        assertTrue(store.delete("cache-test", "entry"));
        assertFalse(store.delete("cache-test", "entry"));
        assertFalse(store.exists("cache-test", "entry"));
        assertTrue(store.find("cache-test", "entry", meta, String.class).isEmpty());
        assertTrue(store.findArtifact("cache-test", "entry", String.class).isEmpty());
        assertThrows(NoSuchFileException.class, () -> store.load("cache-test", "entry", meta, String.class));

        assertThrows(IllegalArgumentException.class, () -> store.delete("cache-test", "../bad"));
    }

    @Test
    void listReturnsSortedImmutableValidNames() throws IOException {
        var store = new ComputationalStateStore(tempDir);
        Metadata meta = Metadata.format("item-v1");

        assertEquals(List.of(), store.list("missing-kind"));
        assertThrows(IllegalArgumentException.class, () -> store.list("../bad"));

        store.save("items", "zebra", meta, "z");
        store.save("items", "alpha", meta, "a");
        store.save("items", "middle_1", meta, "m");

        Path itemsDir = tempDir.resolve("items");
        Files.writeString(itemsDir.resolve("notes.txt"), "ignore");
        Files.writeString(itemsDir.resolve("state-123.tmp"), "ignore");
        store.save("items", ".hidden", meta, "hidden");
        store.save("items", "Qüestió oberta", meta, "owner-named");
        Files.createDirectory(itemsDir.resolve("nested.bin"));

        List<String> listed = store.list("items");
        assertEquals(List.of(".hidden", "Qüestió oberta", "alpha", "middle_1", "zebra"), listed);
        assertEquals("owner-named", store.load("items", "Qüestió oberta", meta, String.class));
        assertThrows(UnsupportedOperationException.class, () -> listed.add("extra"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void updateEvictsCacheWhenInPlaceMutationAborts() throws IOException {
        var store = new ComputationalStateStore(tempDir);
        Metadata meta = Metadata.format("list-v1");
        var initial = new ArrayList<>(List.of("one", "two"));
        store.save("mutable", "items", meta, initial);

        // Warm cache via find.
        assertEquals(Optional.of(List.of("one", "two")), store.find("mutable", "items", meta, ArrayList.class));

        // Mutate the cached ArrayList in-place and throw before returning.
        assertThrows(IllegalStateException.class, () -> store.update(
                "mutable", "items", meta, ArrayList.class,
                current -> {
                    ArrayList<String> list = current.orElseThrow();
                    list.add("mutated-then-thrown");
                    throw new IllegalStateException("abort after mutation");
                }));

        assertEquals(Optional.of(List.of("one", "two")), store.find("mutable", "items", meta, ArrayList.class));
        assertEquals(List.of("one", "two"), new ComputationalStateStore(tempDir).load("mutable", "items", meta, ArrayList.class));

        // Mutate in-place and return null.
        assertThrows(NullPointerException.class, () -> store.update(
                "mutable", "items", meta, ArrayList.class,
                current -> {
                    current.orElseThrow().add("mutated-then-null");
                    return null;
                }));

        assertEquals(Optional.of(List.of("one", "two")), store.find("mutable", "items", meta, ArrayList.class));

        // Mutate in-place and return non-Serializable.
        assertThrows(IOException.class, () -> store.update(
                "mutable", "items", meta, Object.class,
                current -> {
                    ((ArrayList<String>) current.orElseThrow()).add("mutated-then-non-serializable");
                    return new NotSerializablePayload();
                }));

        assertEquals(Optional.of(List.of("one", "two")), store.find("mutable", "items", meta, ArrayList.class));
        assertEquals(List.of("one", "two"), new ComputationalStateStore(tempDir).load("mutable", "items", meta, ArrayList.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {"CON", "PRN", "AUX", "NUL", "COM1", "COM9", "LPT1", "LPT9", "nul"})
    void windowsReservedNamesAreRejectedWithoutCreatingDirectories(String reserved) {
        var store = new ComputationalStateStore(tempDir);
        Metadata meta = Metadata.format("state-v1");

        assertThrows(IllegalArgumentException.class, () -> store.save(reserved, "valid", meta, "x"));
        assertThrows(IllegalArgumentException.class, () -> store.save("valid", reserved, meta, "x"));
        assertThrows(IllegalArgumentException.class, () -> store.exists(reserved, "valid"));
        assertThrows(IllegalArgumentException.class, () -> store.exists("valid", reserved));
        assertThrows(IllegalArgumentException.class, () -> store.list(reserved));
        assertThrows(IllegalArgumentException.class, () -> store.delete("valid", reserved));
        assertFalse(Files.exists(tempDir.resolve(reserved)));
        assertFalse(Files.exists(tempDir.resolve("valid")));
    }
}
