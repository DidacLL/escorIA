package escoria.core;

import escoria.protocol.CoreClient;
import escoria.protocol.Notification;
import escoria.protocol.RoutineSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CoreLifecycleAndNotificationsTest {

    @TempDir Path home;

    @Test
    void stopRunInterruptsTargetOverProtocolWithoutAffectingIndependentRun() throws Exception {
        var loopStarted = new CountDownLatch(1);
        var allowIndependentFinish = new CountDownLatch(1);

        var core = new Core(home);
        core.start();
        try {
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
                    return "stopped-cleanly";
                }
            }, null);

            Run independent = core.run(new Operation<Void, String>(core) {
                @Override
                protected String execute(Void input, Consumer<String> output) {
                    try {
                        assertTrue(allowIndependentFinish.await(5, TimeUnit.SECONDS));
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        throw new RuntimeException(interrupted);
                    }
                    return "independent-ok";
                }
            }, null);

            assertTrue(loopStarted.await(5, TimeUnit.SECONDS));

            var client = new CoreClient();
            client.connect(core.getSocketPath());
            try {
                assertTrue(client.stopRun(looping.getId()));
                assertEquals("stopped-cleanly", looping.<String>await());
                assertNotNull(looping.getFinishedAt());
                assertFalse(client.stopRun(looping.getId()));
                assertFalse(client.stopRun(UUID.randomUUID()));
            } finally {
                client.disconnect();
            }

            allowIndependentFinish.countDown();
            assertEquals("independent-ok", independent.<String>await());
            assertNull(independent.getException());
        } finally {
            core.stop();
        }
    }

    @Test
    void stopRunUnblocksWaitingQuestionAndClearsPendingNotification() throws Exception {
        var core = new Core(home);
        core.start();
        try {
            Run asking = core.run(new Operation<Void, String>(core) {
                @Override
                protected String execute(Void input, Consumer<String> output) {
                    return core.askOwner("Need confirmation?");
                }
            }, null);

            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (core.getNotifications().isEmpty() && System.nanoTime() < deadline) {
                Thread.sleep(10);
            }
            assertEquals(1, core.getNotifications().size());

            assertTrue(core.stopRun(asking.getId()));
            assertThrows(RuntimeException.class, asking::await);
            assertNotNull(asking.getFinishedAt());
            assertTrue(core.getNotifications().isEmpty());
        } finally {
            core.stop();
        }
    }

    @Test
    void stopRunMarksCheckpointedResumableRoutineFinishedSoRestartDoesNotResumeIt() throws Exception {
        String className = "escoria.custom.StopResumable_" + UUID.randomUUID().toString().replace("-", "");
        Core core = new Core(home);
        core.start();
        try {
            var source = new RoutineSource(
                className,
                "Checkpointed loop",
                "",
                null,
                String.class.getName(),
                String.class.getName(),
                true,
                List.of(),
                List.of(),
                """
                var state = input;
                checkpoint(state);
                output.accept("checkpointed");
                try {
                    while (!Thread.currentThread().isInterrupted()) {
                        Thread.sleep(50);
                    }
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
                return state + "-stopped";
                """
            );
            var compiled = core.getRoutineAuthoring().compile(source);
            assertTrue(compiled.successful(), compiled.diagnostics()::toString);

            core.stop();
            core = new Core(home);
            core.start();

            var opType = core.getOperations().get(className).type();
            Run running = core.getRunExecutor().runRaw(opType, "work", "test");

            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (running.getIntermediateOutputs().isEmpty() && System.nanoTime() < deadline) {
                Thread.sleep(10);
            }
            assertEquals(List.of("checkpointed"), running.getIntermediateOutputs());

            assertTrue(core.stopRun(running.getId()));
            assertEquals("work-stopped", running.<String>await());
            assertNotNull(running.getFinishedAt());

            core.stop();
            core = new Core(home);
            core.start();

            assertNull(core.getRun(running.getId()));
            var recorded = core.getDatabase().getRun(running.getId());
            assertNotNull(recorded);
            assertNotNull(recorded.finishedAt());
            assertEquals("work-stopped", recorded.output().asString());
        } finally {
            core.stop();
        }
    }

    @Test
    void coreStopInterruptsCooperativeLoopingRunAndBoundedStopHandlesNonCooperativeThread() throws Exception {
        var loopStarted = new CountDownLatch(1);
        var loopExited = new AtomicBoolean(false);

        var core = new Core(home);
        core.start();
        core.run(new Operation<Void, String>(core) {
            @Override
            protected String execute(Void input, Consumer<String> output) {
                loopStarted.countDown();
                try {
                    while (!Thread.currentThread().isInterrupted()) {
                        Thread.sleep(50);
                    }
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                } finally {
                    loopExited.set(true);
                }
                return "exited";
            }
        }, null);

        assertTrue(loopStarted.await(5, TimeUnit.SECONDS));
        core.stop();
        assertTrue(loopExited.get());

        // Verify bounded stopAll returns promptly even if a Run ignores interruption.
        var stubbornStarted = new CountDownLatch(1);
        var releaseStubborn = new CountDownLatch(1);
        var boundedCore = new Core(home.resolve("bounded"));
        boundedCore.start();
        try {
            boundedCore.run(new Operation<Void, String>(boundedCore) {
                @Override
                protected String execute(Void input, Consumer<String> output) {
                    stubbornStarted.countDown();
                    while (true) {
                        try {
                            if (releaseStubborn.await(5, TimeUnit.SECONDS)) {
                                break;
                            }
                            break;
                        } catch (InterruptedException ignored) {
                            // Deliberately ignore interruption to exercise bounded shutdown.
                        }
                    }
                    return "released";
                }
            }, null);

            assertTrue(stubbornStarted.await(5, TimeUnit.SECONDS));
            long startNanos = System.nanoTime();
            boundedCore.getRunExecutor().stopAll(Duration.ofMillis(150));
            long elapsedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);
            assertTrue(elapsedMillis < 2000, "Bounded shutdown should return promptly, took " + elapsedMillis + "ms");
        } finally {
            releaseStubborn.countDown();
            boundedCore.stop();
        }
    }

    public static final class ShutdownRoutine extends Routine<Void, Integer> {
        static final AtomicInteger completed = new AtomicInteger();
        static final AtomicInteger starts = new AtomicInteger();

        public ShutdownRoutine(Core core) {
            super(core);
        }

        @Override
        protected Integer execute(Void input, Consumer<Integer> publish) {
            starts.incrementAndGet();
            Integer result = core.run(new Operation<Void, Integer>(core) {
                @Override
                protected Integer execute(Void input, Consumer<Integer> publish) {
                    return 17;
                }
            }, null).await();
            completed.set(result);
            return result;
        }
    }

    @Test
    void configuredShutdownRoutineCompletesOrdinaryCompositionBeforeCoreStops() throws Exception {
        ShutdownRoutine.completed.set(0);
        ShutdownRoutine.starts.set(0);
        var core = new Core(home);
        core.start();
        core.createTrigger(EventTrigger.class.getName(), "shutdown routine",
            ShutdownRoutine.class.getName(), null, new EventTrigger.Config(Core.EVENT_CORE_SHUTDOWN), true);
        core.stop();
        core.awaitStopped();
        assertEquals(17, ShutdownRoutine.completed.get());
        core.stop(); // repeated stop must not emit another shutdown event
        assertEquals(1, ShutdownRoutine.starts.get());
        core.start();
        try {
            assertFalse(core.getOperations().isEmpty());
        } finally {
            core.stop();
        }
    }

    @Test
    void publisherCanUpdateAndDismissOwnNotification() throws Exception {
        var core = new Core(home);
        core.start();
        try {
            UUID id = core.notifyOwner("Step 1");
            assertNotNull(id);

            List<Notification> initial = core.getNotifications();
            assertEquals(1, initial.size());
            assertEquals(id, initial.getFirst().id());
            assertEquals("Step 1", initial.getFirst().message());
            assertFalse(initial.getFirst().expectsReply());

            assertTrue(core.updateNotification(id, "Step 2"));
            List<Notification> updated = core.getNotifications();
            assertEquals(1, updated.size());
            assertEquals(id, updated.getFirst().id());
            assertEquals("Step 2", updated.getFirst().message());
            assertEquals(initial.getFirst().createdAt(), updated.getFirst().createdAt());

            assertTrue(core.dismissNotification(id));
            assertTrue(core.getNotifications().isEmpty());

            assertFalse(core.updateNotification(id, "Step 3"));
            assertFalse(core.dismissNotification(id));
            assertFalse(core.updateNotification(null, "ignored"));
            assertFalse(core.dismissNotification(null));
        } finally {
            core.stop();
        }
    }
}
