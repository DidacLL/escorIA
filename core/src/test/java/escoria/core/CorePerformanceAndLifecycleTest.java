package escoria.core;

import escoria.protocol.Request;
import escoria.protocol.CoreClient;
import escoria.protocol.RunDTO;
import escoria.protocol.RunSummary;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import javax.tools.ToolProvider;
import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.sql.DriverManager;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CorePerformanceAndLifecycleTest {

    private static final ObjectMapper MAPPER = JsonMapper.builder().build();

    @TempDir Path tempDir;

    @Test
    void batchedDatabaseWritesIsolateFailingWriteWithoutRollingBackUnrelatedRuns() throws Exception {
        Path dbPath = tempDir.resolve("batched.db");
        var db = new Database(dbPath);
        db.open();

        try {
            var writerEnteredGate = new CountDownLatch(1);
            var releaseGate = new CountDownLatch(1);

            // Hold the single writer thread so all following writes drain into one batched transaction.
            CompletableFuture<Void> gateFuture = db.submit(handle -> {
                writerEnteredGate.countDown();
                try {
                    assertTrue(releaseGate.await(5, TimeUnit.SECONDS));
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
            });
            assertTrue(writerEnteredGate.await(5, TimeUnit.SECONDS));

            UUID run1 = UUID.randomUUID();
            UUID run2 = UUID.randomUUID();
            UUID run3 = UUID.randomUUID();
            Instant now = Instant.now();

            CompletableFuture<Void> f1 = db.submit(handle -> handle.createUpdate("""
                INSERT INTO runs (id, caller_id, operation_class, input, started_at)
                VALUES (:id, :caller, :op, :input, :started)
                """)
                .bind("id", run1.toString())
                .bind("caller", "batch-1")
                .bind("op", "test.Op1")
                .bind("input", "\"one\"")
                .bind("started", now.toString())
                .execute());

            // Deliberately violate FOREIGN KEY on intermediate_outputs for a non-existent run_id.
            CompletableFuture<Void> failing = db.submit(handle -> handle.createUpdate("""
                INSERT INTO intermediate_outputs (run_id, position, value)
                VALUES (:id, 0, '"bad"')
                """)
                .bind("id", UUID.randomUUID().toString())
                .execute());

            CompletableFuture<Void> f2 = db.submit(handle -> handle.createUpdate("""
                INSERT INTO runs (id, caller_id, operation_class, input, started_at)
                VALUES (:id, :caller, :op, :input, :started)
                """)
                .bind("id", run2.toString())
                .bind("caller", "batch-2")
                .bind("op", "test.Op2")
                .bind("input", "\"two\"")
                .bind("started", now.plusMillis(1).toString())
                .execute());

            CompletableFuture<Void> f3 = db.submit(handle -> handle.createUpdate("""
                INSERT INTO runs (id, caller_id, operation_class, input, started_at)
                VALUES (:id, :caller, :op, :input, :started)
                """)
                .bind("id", run3.toString())
                .bind("caller", "batch-3")
                .bind("op", "test.Op3")
                .bind("input", "\"three\"")
                .bind("started", now.plusMillis(2).toString())
                .execute());

            releaseGate.countDown();

            gateFuture.get(5, TimeUnit.SECONDS);
            f1.get(5, TimeUnit.SECONDS);
            f2.get(5, TimeUnit.SECONDS);
            f3.get(5, TimeUnit.SECONDS);

            CompletionException thrown = assertThrows(CompletionException.class, failing::join);
            assertNotNull(thrown.getCause());

            assertNotNull(db.getRun(run1));
            assertEquals("one", db.getRun(run1).input().asString());
            assertNotNull(db.getRun(run2));
            assertEquals("two", db.getRun(run2).input().asString());
            assertNotNull(db.getRun(run3));
            assertEquals("three", db.getRun(run3).input().asString());
            assertEquals(List.of(run2), db.getRunSummaries("batch-2", 1).stream().map(RunSummary::id).toList());
            assertEquals(List.of(run3), db.getRunSummaries(null, 1).stream().map(RunSummary::id).toList());
        } finally {
            db.close();
        }

        // Submissions after close must be rejected cleanly.
        CompletableFuture<Void> afterClose = db.submit(handle -> {});
        CompletionException rejected = assertThrows(CompletionException.class, afterClose::join);
        assertInstanceOf(RejectedExecutionException.class, rejected.getCause());
    }

    record MutableContract(List<int[]> values) {
        static final java.util.concurrent.atomic.AtomicInteger constructions = new java.util.concurrent.atomic.AtomicInteger();
        MutableContract {
            constructions.incrementAndGet();
        }
    }

    @Test
    void delayedWriterCapturesRunValuesAndRetainsResultsAfterInitialRecordingFailure() throws Exception {
        Path home = tempDir.resolve("recording");
        var core = new Core(home);
        core.start();
        try {
            var database = core.getDatabase();
            var entered = new CountDownLatch(1);
            var release = new CountDownLatch(1);
            database.submit(handle -> {
                entered.countDown();
                try {
                    release.await();
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
            });
            assertTrue(entered.await(5, TimeUnit.SECONDS));
            Run run;
            try {
                int[] input = {1};
                MutableContract.constructions.set(0);
                var contract = new MutableContract(List.of(input));
                var routine = new ResumableRoutine<MutableContract, int[]>(core) {
                    @Override
                    protected int[] execute(MutableContract value, Consumer<int[]> publish,
                                            int position, Object[] retained,
                                            java.util.function.BiConsumer<Integer, Object[]> checkpoint) {
                        int[] array = value.values().getFirst();
                        publish.accept(array);
                        checkpoint.accept(1, new Object[]{array});
                        array[0] = 2;
                        return array;
                    }
                };
                run = core.run(routine, contract);
                assertArrayEquals(new int[]{2}, run.<int[]>await());
                input[0] = 9;
                assertArrayEquals(new int[]{9}, (int[]) run.getIntermediateOutputs().getFirst());
                assertEquals(1, MutableContract.constructions.get(),
                    "Capturing a mutable plain record must not re-invoke its constructor");
                var response = new CoreEndpoints(core).handle(new Request("getRun", MAPPER.valueToTree(run.getId())));
                assertNull(response.error());
                var live = MAPPER.treeToValue(response.result(), RunDTO.class);
                assertEquals(1, live.input().get("values").get(0).get(0).asInt());
                assertEquals(1, live.intermediateOutputs().getFirst().get(0).asInt());
                assertEquals(2, live.output().get(0).asInt());
            } finally {
                release.countDown();
            }
            database.submit(handle -> {}).get(5, TimeUnit.SECONDS);
            var saved = database.getRun(run.getId());
            assertEquals(1, saved.input().get("values").get(0).get(0).asInt());
            assertArrayEquals(new int[]{1}, database.getIntermediateOutputs(run.getId(), int[].class).getFirst());
            assertArrayEquals(new int[]{2}, database.getOutput(run.getId(), int[].class));
            assertNull(database.getOutput(null, int[].class));
            assertTrue(database.getIntermediateOutputs(null, int[].class).isEmpty());
            assertArrayEquals(new int[]{1}, (int[]) database.restoreCheckpoint(saved.checkpoint()).values()[0]);

            try (var connection = DriverManager.getConnection("jdbc:sqlite:" + home.resolve("escoria.db"));
                 var statement = connection.createStatement()) {
                statement.execute("""
                    CREATE TRIGGER reject_initial BEFORE INSERT ON runs WHEN NEW.input = '7'
                    BEGIN SELECT RAISE(FAIL, 'test initial failure'); END
                    """);
            }
            var failed = core.run(new Operation<Integer, Integer>(core) {
                @Override
                protected Integer execute(Integer input, Consumer<Integer> publish) {
                    return input + 1;
                }
            }, 7);
            assertEquals(8, failed.<Integer>await());
            database.submit(handle -> {}).get(5, TimeUnit.SECONDS);
            assertNotNull(core.getRun(failed.getId()));
            assertNull(database.getRun(failed.getId()));
        } finally {
            core.stop();
        }
    }

    @Test
    void runAdmissionStopAndIncrementalObservationAreCoherent() throws Exception {
        var core = new Core(tempDir.resolve("observation"));
        core.start();
        var client = new CoreClient();
        client.connect(core.getSocketPath());
        try {
            var operation = new Operation<Void, Boolean>(core) {
                @Override
                protected Boolean execute(Void input, Consumer<Boolean> publish) {
                    while (!Thread.currentThread().isInterrupted()) {
                        Thread.onSpinWait();
                    }
                    return true;
                }
            };
            // Exercise the state before an executor worker has attached.
            var pending = new Run(operation, null, null);
            assertTrue(pending.stop());
            try {
                pending.attachThread(Thread.currentThread());
                assertTrue(Thread.currentThread().isInterrupted());
            } finally {
                pending.detachThreadAndComplete();
            }

            long cursor = client.getSessionRunSummaries(0).revision();
            var run = core.run(operation, null);
            assertTrue(client.getActiveRunSummaries().stream().anyMatch(summary -> summary.id().equals(run.getId())));
            var started = client.getSessionRunSummaries(cursor);
            assertTrue(started.summaries().stream().anyMatch(summary -> summary.id().equals(run.getId())));
            assertTrue(client.stopRun(run.getId()));
            assertTrue(run.<Boolean>await());
            var finished = client.getSessionRunSummaries(started.revision());
            assertTrue(finished.summaries().stream().anyMatch(summary ->
                summary.id().equals(run.getId()) && summary.finishedAt() != null));
            assertFalse(client.getActiveRunSummaries().stream().anyMatch(summary -> summary.id().equals(run.getId())));
            assertTrue(client.getSessionRunSummaries(finished.revision()).summaries().isEmpty());

            core.getRunExecutor().stopAll(Duration.ofSeconds(2));
            assertThrows(RejectedExecutionException.class, () -> core.run(operation, null));
            assertFalse(core.getRunExecutor().getActiveSummaries().stream()
                .anyMatch(summary -> summary.id().equals(run.getId())));
        } finally {
            client.disconnect();
            core.stop();
        }
        core.awaitStopped();
    }

    public static final class InterruptedCloseableOp extends Operation<String, String> implements AutoCloseable {
        static volatile CountDownLatch started;
        static volatile AtomicBoolean closeObservedInterrupted;
        static volatile AtomicReference<String> threadName;
        static volatile AtomicBoolean threadDaemon;

        public InterruptedCloseableOp(Core c) { super(c); }

        @Override
        protected String execute(String input, Consumer<String> output) {
            Thread current = Thread.currentThread();
            threadName.set(current.getName());
            threadDaemon.set(current.isDaemon());
            started.countDown();
            try {
                Thread.sleep(5_000);
            } catch (InterruptedException interrupted) {
                current.interrupt(); // Leave interrupt flag set when returning!
            }
            return "interrupted-" + input;
        }

        @Override
        public void close() {
            closeObservedInterrupted.set(Thread.currentThread().isInterrupted());
        }
    }

    @Test
    void runExecutorReusesThreadsWithoutLeakingInterruptsRetainsSummaryAndEvictsPersistedRun() throws Exception {
        Path home = tempDir.resolve("lifecycle");
        var core = new Core(home);
        core.start();
        try {
            var firstThreadName = new AtomicReference<String>();
            var firstThreadDaemon = new AtomicBoolean(false);
            var startedBlocking = new CountDownLatch(1);
            var closeObservedInterrupted = new AtomicBoolean(true);
            InterruptedCloseableOp.started = startedBlocking;
            InterruptedCloseableOp.closeObservedInterrupted = closeObservedInterrupted;
            InterruptedCloseableOp.threadName = firstThreadName;
            InterruptedCloseableOp.threadDaemon = firstThreadDaemon;

            // First Run is interrupted via stop() and leaves interrupt flag set on exit.
            // AutoCloseable cleanup on a class-constructed Run must observe a cleared interrupt flag.
            Run interruptedRun = core.run(InterruptedCloseableOp.class, "first");

            assertTrue(startedBlocking.await(5, TimeUnit.SECONDS));
            assertTrue(core.stopRun(interruptedRun.getId()));
            assertEquals("interrupted-first", interruptedRun.<String>await());
            assertFalse(closeObservedInterrupted.get(), "AutoCloseable.close() must not observe a stale interrupt flag");
            assertTrue(firstThreadName.get().startsWith("escoria-run-"));
            assertTrue(firstThreadDaemon.get());

            // Calling stop() again after completion must return false and never disturb the pooled thread.
            assertFalse(interruptedRun.stop());

            // Subsequent sequential Runs must reuse pooled threads and never observe a leaked interrupt flag.
            var seenThreads = new java.util.HashSet<String>();
            seenThreads.add(firstThreadName.get());
            UUID lastRunId = null;
            for (int i = 0; i < 20; i++) {
                var observedInterrupted = new AtomicBoolean(true);
                var observedThread = new AtomicReference<String>();
                Run next = core.run(new Operation<String, String>(core) {
                    @Override
                    protected String execute(String input, Consumer<String> output) {
                        observedInterrupted.set(Thread.currentThread().isInterrupted());
                        observedThread.set(Thread.currentThread().getName());
                        return "ok-" + input;
                    }
                }, "v" + i);
                assertEquals("ok-v" + i, next.<String>await());
                assertFalse(observedInterrupted.get(), "Stale interrupt leaked onto pooled Run thread");
                assertTrue(observedThread.get().startsWith("escoria-run-"));
                seenThreads.add(observedThread.get());
                lastRunId = next.getId();
            }
            assertTrue(seenThreads.size() < 20,
                "Expected cached pool to reuse worker threads across 20 sequential Runs, saw: " + seenThreads);

            // Wait for asynchronous finishRun persistence to evict the heavy Run from active runs.
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (core.getRun(lastRunId) != null && System.nanoTime() < deadline) {
                Thread.sleep(10);
            }
            assertNull(core.getRun(lastRunId), "Finished persisted Run should be evicted from active runs map");

            // Lightweight session summary must still be retained without hitting SQLite.
            UUID targetRunId = lastRunId;
            List<RunSummary> summaries = core.getRunExecutor().getSessionSummaries();
            var lastSummary = summaries.stream()
                .filter(summary -> summary.id().equals(targetRunId))
                .findFirst()
                .orElse(null);
            assertNotNull(lastSummary);
            assertNotNull(lastSummary.startedAt());
            assertNotNull(lastSummary.finishedAt());
            assertFalse(lastSummary.failed());

            // Both CoreEndpoints.getRun and Database.getRun must still return the full persisted RunDTO.
            var endpoints = new CoreEndpoints(core);
            var response = endpoints.handle(new Request("getRun", MAPPER.valueToTree(lastRunId)));
            assertNull(response.error());
            RunDTO viaEndpoints = MAPPER.treeToValue(response.result(), RunDTO.class);
            assertNotNull(viaEndpoints);
            assertEquals("ok-v19", viaEndpoints.output().asString());

            RunDTO viaDb = core.getDatabase().getRun(lastRunId);
            assertNotNull(viaDb);
            assertEquals("ok-v19", viaDb.output().asString());

            // If finishRun fails in SQLite, the Run must remain retained in active runs so it isn't lost in-session.
            try (var connection = DriverManager.getConnection("jdbc:sqlite:" + home.resolve("escoria.db"));
                 var statement = connection.createStatement()) {
                statement.execute("""
                    CREATE TRIGGER reject_finish_for_test BEFORE UPDATE ON runs
                    WHEN NEW.output = '"keep-in-memory"'
                    BEGIN SELECT RAISE(FAIL, 'simulated finish failure'); END
                    """);
            }
            Run failedPersist = core.run(new Operation<Void, String>(core) {
                @Override
                protected String execute(Void input, Consumer<String> output) {
                    return "keep-in-memory";
                }
            }, null);
            assertEquals("keep-in-memory", failedPersist.<String>await());
            // Flush writer queue so the failed finishRun definitely completed.
            core.getDatabase().submit(handle -> {}).get(5, TimeUnit.SECONDS);
            assertNotNull(core.getRun(failedPersist.getId()),
                "Run whose finishRun failed must remain in active runs map");

            // Cooperative stopAll should cleanly interrupt and await active looping Runs.
            var loopStarted = new CountDownLatch(1);
            Run looping = core.run(new Operation<Void, String>(core) {
                @Override
                protected String execute(Void input, Consumer<String> output) {
                    loopStarted.countDown();
                    try {
                        while (!Thread.currentThread().isInterrupted()) {
                            Thread.sleep(50);
                        }
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                    }
                    return "stopped";
                }
            }, null);
            assertTrue(loopStarted.await(5, TimeUnit.SECONDS));
            core.getRunExecutor().stopAll(Duration.ofSeconds(5));
            assertTrue(looping.isCompleted());
        } finally {
            core.stop();
        }
    }

    @Test
    void coreJarDiscoveryCacheHitsOnUnchangedClasspathAndInvalidatesOnChange() throws Exception {
        // 1. Verify two real Core starts hit the JAR discovery cache on the second start.
        var core1 = new Core(tempDir.resolve("core-1"));
        var core2 = new Core(tempDir.resolve("core-2"));
        try {
            core1.start();
            core2.start();
            assertTrue(core2.lastDiscoveryUsedCache(), "Second Core.start() should hit JAR discovery cache");
            assertEquals(core1.getOperations().keySet(), core2.getOperations().keySet());
            assertEquals(core1.getFamilies().keySet(), core2.getFamilies().keySet());
            assertEquals(core1.getTriggerTypes().keySet(), core2.getTriggerTypes().keySet());
        } finally {
            core2.stop();
            core1.stop();
        }

        // 2. Verify custom non-escoria JAR discovery caches, hits, invalidates on JAR change, and falls back on bad cache.
        Path cacheDir = tempDir.resolve("discovery-cache");
        Path emptyClasses = tempDir.resolve("empty-classes");
        Files.createDirectories(emptyClasses);

        Path jarPath = tempDir.resolve("custom-ops.jar");
        buildCustomOperationJar(jarPath, List.of("CustomJarOpOne"));

        Path coreLocation = Path.of(Core.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        String customClasspath = jarPath + File.pathSeparator + coreLocation;

        try (var loader1 = new URLClassLoader(new URL[] { jarPath.toUri().toURL() }, Core.class.getClassLoader())) {
            var first = Core.discoverFromClasspath(customClasspath, emptyClasses, loader1, cacheDir);
            assertFalse(first.usedCache(), "Cold cache should perform full scan");
            assertTrue(first.operations().containsKey("com.acme.perf.CustomJarOpOne"));

            var second = Core.discoverFromClasspath(customClasspath, emptyClasses, loader1, cacheDir);
            assertTrue(second.usedCache(), "Second scan with unchanged JAR should hit discovery cache");
            assertTrue(second.operations().containsKey("com.acme.perf.CustomJarOpOne"));

            // Corrupt the cache file with a missing class name -> must gracefully fall back to full scan.
            List<Path> cacheFiles = Files.list(cacheDir).toList();
            assertEquals(1, cacheFiles.size());
            Files.writeString(
                cacheFiles.getFirst(),
                "ESCORIA_DISCOVERY_CACHE_V1\nO:com.acme.perf.MissingClass\n",
                StandardCharsets.UTF_8
            );
            var fallback = Core.discoverFromClasspath(customClasspath, emptyClasses, loader1, cacheDir);
            assertFalse(fallback.usedCache(), "Unloadable cached class must fall back to full scan");
            assertTrue(fallback.operations().containsKey("com.acme.perf.CustomJarOpOne"));
        }

        // Rebuild JAR with a second Operation and bumped mtime -> fingerprint changes -> cache invalidates cleanly.
        buildCustomOperationJar(jarPath, List.of("CustomJarOpOne", "CustomJarOpTwo"));
        Files.setLastModifiedTime(jarPath, FileTime.from(Instant.now().plusSeconds(10)));

        try (var loader2 = new URLClassLoader(new URL[] { jarPath.toUri().toURL() }, Core.class.getClassLoader())) {
            var afterChange = Core.discoverFromClasspath(customClasspath, emptyClasses, loader2, cacheDir);
            assertFalse(afterChange.usedCache(), "Modified JAR must invalidate discovery cache");
            assertTrue(afterChange.operations().containsKey("com.acme.perf.CustomJarOpOne"));
            assertTrue(afterChange.operations().containsKey("com.acme.perf.CustomJarOpTwo"));

            var hitAfterChange = Core.discoverFromClasspath(customClasspath, emptyClasses, loader2, cacheDir);
            assertTrue(hitAfterChange.usedCache(), "Subsequent scan after JAR update should hit new cache");
            assertEquals(
                Set.of("com.acme.perf.CustomJarOpOne", "com.acme.perf.CustomJarOpTwo"),
                hitAfterChange.operations().keySet().stream()
                    .filter(name -> name.startsWith("com.acme.perf."))
                    .collect(Collectors.toSet())
            );
        }
    }

    private void buildCustomOperationJar(Path jarPath, List<String> simpleNames) throws IOException {
        Path srcDir = tempDir.resolve("jar-src-" + UUID.randomUUID());
        Path outDir = tempDir.resolve("jar-out-" + UUID.randomUUID());
        Path pkgDir = srcDir.resolve("com/acme/perf");
        Files.createDirectories(pkgDir);
        Files.createDirectories(outDir);

        var sourceFiles = new java.util.ArrayList<String>();
        for (String simpleName : simpleNames) {
            Path javaFile = pkgDir.resolve(simpleName + ".java");
            Files.writeString(javaFile, """
                package com.acme.perf;
                import escoria.core.Core;
                import escoria.core.Operation;
                import java.util.function.Consumer;
                public class %s extends Operation<String, String> {
                    public %s(Core core) { super(core); }
                    @Override
                    protected String execute(String input, Consumer<String> output) {
                        return "%s:" + input;
                    }
                }
                """.formatted(simpleName, simpleName, simpleName), StandardCharsets.UTF_8);
            sourceFiles.add(javaFile.toString());
        }

        var compiler = ToolProvider.getSystemJavaCompiler();
        assertNotNull(compiler, "JDK compiler required for test");
        var args = new java.util.ArrayList<String>();
        args.add("-cp");
        args.add(System.getProperty("java.class.path"));
        args.add("-d");
        args.add(outDir.toString());
        args.addAll(sourceFiles);
        assertEquals(0, compiler.run(null, null, null, args.toArray(String[]::new)));

        try (var jar = new JarOutputStream(Files.newOutputStream(jarPath))) {
            try (var stream = Files.walk(outDir)) {
                for (Path file : stream.filter(Files::isRegularFile).toList()) {
                    String entryName = outDir.relativize(file).toString().replace('\\', '/');
                    jar.putNextEntry(new JarEntry(entryName));
                    jar.write(Files.readAllBytes(file));
                    jar.closeEntry();
                }
            }
        }
    }
}
