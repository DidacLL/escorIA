package escoria.routines;

import escoria.core.Core;
import escoria.core.DirectoryTrigger;
import escoria.core.EventTrigger;
import escoria.protocol.CoreClient;
import escoria.protocol.RunDTO;
import escoria.routines.assistant.PromptAssistRoutine;
import escoria.operations.assistant.PromptFeedback;
import escoria.routines.document.DocumentInboxIntakeRoutine;
import escoria.routines.knowledge.KnowledgeRecallRoutine;
import escoria.operations.knowledge.KnowledgeRemember;
import escoria.toolkit.ToolkitDatabase;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Stage2AssistantAndIntakeTest {

    @Test
    void documentInboxIntakeChunksTextAndMakesItRecallableThroughPromptAssistant(@TempDir Path root) throws Exception {
        Core core = new Core(root);
        core.start();
        try {
            assertTrue(core.getOperations().containsKey(DocumentInboxIntakeRoutine.class.getName()));
            assertTrue(core.getOperations().containsKey(PromptAssistRoutine.class.getName()));
            assertTrue(core.getOperations().containsKey(PromptFeedback.class.getName()));

            Path inbox = root.resolve("inbox");
            Files.createDirectories(inbox);
            Path doc = inbox.resolve("release-checklist.md");
            String body = "Section 1: Verify AF_UNIX socket cleanup on shutdown and confirm no stale socket files remain after orderly termination across Windows and Linux.\n\n"
                + "Section 2: Confirm escorIA-cli prints valid JSON on stdout and returns non-zero exit codes when invoked with invalid arguments or an unreachable Core.\n\n"
                + "Section 3: Keep toolkit strictly acyclic and free of escoria.core imports so Routine-owned SQLite stores remain cleanly separated from Core runtime persistence.";
            Files.writeString(doc, body, StandardCharsets.UTF_8);

            DocumentInboxIntakeRoutine.Result ingested = core.run(
                DocumentInboxIntakeRoutine.class,
                new DocumentInboxIntakeRoutine.Input(doc.toString(), null, null, List.of("release"), 250)
            ).await();

            assertEquals("documents", ingested.area());
            assertEquals("release-checklist.md", ingested.documentTitle());
            assertTrue(ingested.chunksIndexed() >= 2);
            assertFalse(ingested.usedOcr());

            // PromptAssistRoutine with no explicit area falls back from empty 'personal' to 'documents'.
            PromptAssistRoutine.Result answer = core.run(
                PromptAssistRoutine.class,
                new PromptAssistRoutine.Input("escorIA-cli valid JSON stdout", null, List.of("personal", "documents"), null, null, null, null, null, false, false)
            ).await();

            assertEquals("RECALL", answer.route());
            assertEquals("documents", answer.area());
            assertFalse(answer.matches().isEmpty());
            assertTrue(answer.summary().contains("escorIA-cli"));
        } finally {
            core.stop();
            evictKnowledgeDbs(root, "documents", "personal");
        }
    }

    @Test
    void recallRejectsUnrelatedNotesAndReindexReplacesOnlyTheSameSource(@TempDir Path root) throws Exception {
        Core core = new Core(root);
        core.start();
        try {
            Path first = Files.createDirectories(root.resolve("first")).resolve("notes.txt");
            Path second = Files.createDirectories(root.resolve("second")).resolve("notes.txt");
            Files.writeString(first, "obsoletekeyword ".repeat(80));
            Files.writeString(second, "independentkeyword");
            core.run(DocumentInboxIntakeRoutine.class, new DocumentInboxIntakeRoutine.Input(
                first.toString(), null, null, List.of(), 250)).await();
            core.run(DocumentInboxIntakeRoutine.class, new DocumentInboxIntakeRoutine.Input(second.toString())).await();
            core.run(KnowledgeRemember.class, new KnowledgeRemember.Input("unrelatedpersonalnote")).await();
            PromptAssistRoutine.Result found = core.run(PromptAssistRoutine.class,
                new PromptAssistRoutine.Input("independentkeyword", null, List.of("personal", "documents"), null, null, null, null, null, false, false)).await();
            assertEquals("documents", found.area());
            assertEquals(second.toString(), found.matches().getFirst().source());
            Files.writeString(first, "freshkeyword");
            core.run(DocumentInboxIntakeRoutine.class, new DocumentInboxIntakeRoutine.Input(first.toString())).await();
            KnowledgeRecallRoutine.Result obsolete = core.run(KnowledgeRecallRoutine.class,
                new KnowledgeRecallRoutine.Input("documents", "obsoletekeyword", 10, false)).await();
            assertTrue(obsolete.matches().isEmpty());
            KnowledgeRecallRoutine.Result independent = core.run(KnowledgeRecallRoutine.class,
                new KnowledgeRecallRoutine.Input("documents", "independentkeyword", 10, false)).await();
            assertEquals(second.toString(), independent.matches().getFirst().source());
            KnowledgeRecallRoutine.Result fresh = core.run(KnowledgeRecallRoutine.class,
                new KnowledgeRecallRoutine.Input("documents", "freshkeyword", 10, false)).await();
            assertEquals(first.toString(), fresh.matches().getFirst().source());
        } finally {
            core.stop();
            evictKnowledgeDbs(root, "documents", "personal");
        }
    }

    @Test
    void concurrentKnowledgeWritesWaitForTheDatabaseWriter(@TempDir Path root) throws Exception {
        Core core = new Core(root);
        core.start();
        try {
            var runs = new java.util.ArrayList<escoria.core.Run>();
            for (int i = 0; i < 24; i++) {
                runs.add(core.run(KnowledgeRemember.class, new KnowledgeRemember.Input(
                    "concurrent", "Note " + i, "concurrentneedle " + i, null, List.of())));
            }
            for (var run : runs) {
                KnowledgeRemember.Result saved = run.await();
                assertTrue(saved.created());
            }
            KnowledgeRecallRoutine.Result recalled = core.run(KnowledgeRecallRoutine.class,
                new KnowledgeRecallRoutine.Input("concurrent", "concurrentneedle", 50, false)).await();
            assertEquals(24, recalled.matches().size());
        } finally {
            core.stop();
            evictKnowledgeDbs(root, "concurrent");
        }
    }

    @Test
    void promptAssistantRoutesExplicitCaptureAndImprovesViaTaughtPreferences(@TempDir Path root) throws Exception {
        UUID historicalRunId;
        Core core = new Core(root);
        core.start();
        try {
            // Owner teaches the cue before configuring contextual prompt capture.
            core.run(PromptFeedback.class, new PromptFeedback.Input(
                null, "remember", "CAPTURE", "personal", null, null)).await();
            // 1. Explicit owner-taught capture via Companion prompt EventTrigger.
            var client = new CoreClient();
            try {
                client.connect(core.getSocketPath());
                client.declareEvent("companion.prompt", "Prompt box input");
                client.createTrigger(
                    EventTrigger.class.getName(),
                    "Companion Prompt Assistant",
                    PromptAssistRoutine.class.getName(),
                    null,
                    Map.of("eventName", "companion.prompt"),
                    true
                );

                List<UUID> captureRuns = client.emitEvent("companion.prompt", Map.of(
                    "text", "remember: Weekly sync happens every Tuesday at 10:00",
                    "windowHandle", 0L,
                    "processId", 0L,
                    "windowTitle", "Calendar",
                    "processName", "Outlook.exe"
                ));
                assertEquals(1, captureRuns.size());
                RunDTO captureRun = awaitRun(client, captureRuns.getFirst());
                assertNull(captureRun.exception());
                assertEquals("CAPTURE", captureRun.output().path("route").asString());
                assertEquals("personal", captureRun.output().path("area").asString());

                // 2. Teach a preference for cue 'standup' -> CAPTURE into 'work' area.
                PromptFeedback.Result taught = core.run(
                    PromptFeedback.class,
                    new PromptFeedback.Input(
                        captureRun.id(),
                        "standup",
                        "CAPTURE",
                        "work",
                        null,
                        "Route standup notes to work area"
                    )
                ).await();
                assertTrue(taught.recordedFeedback());
                assertEquals("CAPTURE", taught.route());
                assertEquals("work", taught.area());

                // 3. Subsequent prompt matching 'standup' automatically uses learned preference & area.
                var learnedRun = core.run(
                    PromptAssistRoutine.class,
                    new PromptAssistRoutine.Input("standup: Finished Stage 2 routines and passed CI")
                );
                PromptAssistRoutine.Result learnedCapture = learnedRun.await();
                historicalRunId = learnedRun.getId();
                assertTrue(learnedCapture.usedLearnedPreference());
                assertEquals("CAPTURE", learnedCapture.route());
                assertEquals("work", learnedCapture.area());

                KnowledgeRecallRoutine.Result workRecall = core.run(
                    KnowledgeRecallRoutine.class,
                    new KnowledgeRecallRoutine.Input("work", "Stage 2 routines", 3, Boolean.FALSE)
                ).await();
                assertEquals(1, workRecall.matches().size());

                // The owner corrects the route of a previous interaction without typing its cue again.
                PromptFeedback.Result correction = core.run(PromptFeedback.class, new PromptFeedback.Input(
                    learnedRun.getId(), null, "RECALL", "work", null, "Recall the captured note" )).await();
                assertEquals("standup: Finished Stage 2 routines and passed CI", correction.cue());
                PromptAssistRoutine.Result corrected = core.run(PromptAssistRoutine.class,
                    new PromptAssistRoutine.Input("standup: Finished Stage 2 routines and passed CI")).await();
                assertEquals("RECALL", corrected.route());
                assertTrue(corrected.usedLearnedPreference());
                assertFalse(corrected.matches().isEmpty());

                // 4. Teach a direct RESPOND preference and verify immediate answer + notification.
                core.run(PromptFeedback.class, new PromptFeedback.Input(
                    null, "wifi guest", "RESPOND", null, "Guest Wi-Fi: StudioGuest", null
                )).await();

                PromptAssistRoutine.Result direct = core.run(
                    PromptAssistRoutine.class,
                    new PromptAssistRoutine.Input("wifi guest", null, null, null, null, null, null, null, false, true)
                ).await();
                assertTrue(direct.usedLearnedPreference());
                assertEquals("RESPOND", direct.route());
                assertEquals("Guest Wi-Fi: StudioGuest", direct.summary());
                assertFalse(client.getNotifications().isEmpty());
            } finally {
                client.disconnect();
            }
        } finally {
            core.stop();
            evictKnowledgeDbs(root, "personal", "work");
        }

        // The existing recorded Run and Toolkit preference state remain useful after restarting Core.
        Core restarted = new Core(root);
        restarted.start();
        try {
            PromptAssistRoutine.Result direct = restarted.run(PromptAssistRoutine.class,
                new PromptAssistRoutine.Input("wifi guest")).await();
            assertEquals("Guest Wi-Fi: StudioGuest", direct.summary());
            PromptFeedback.Result correction = restarted.run(PromptFeedback.class, new PromptFeedback.Input(
                historicalRunId, null, "RECALL", "work", null, "Correction after restart")).await();
            assertEquals("standup: Finished Stage 2 routines and passed CI", correction.cue());
            assertTrue(correction.recordedFeedback());
            PromptAssistRoutine.Result recalled = restarted.run(PromptAssistRoutine.class,
                new PromptAssistRoutine.Input(correction.cue())).await();
            assertFalse(recalled.matches().isEmpty());
        } finally {
            restarted.stop();
            evictKnowledgeDbs(root, "work");
        }
    }

    @Test
    void directoryTriggerFiresDocumentInboxIntakeOnNewFile(@TempDir Path root) throws Exception {
        Path watched = root.resolve("watched-inbox");
        Files.createDirectories(watched);

        Core core = new Core(root);
        core.start();
        try {
            var client = new CoreClient();
            try {
                client.connect(core.getSocketPath());
                client.createTrigger(
                    DirectoryTrigger.class.getName(),
                    "Auto-index inbox text",
                    DocumentInboxIntakeRoutine.class.getName(),
                    Map.of("area", "inbox-docs"),
                    Map.of("directory", watched.toString(), "extensions", List.of("txt")),
                    true
                );

                // Drop a file into the watched directory and wait for automatic indexing.
                Files.writeString(
                    watched.resolve("meeting.txt"),
                    "Decision: ship Stage 2 everyday routines with zero mandatory models.",
                    StandardCharsets.UTF_8
                );

                long deadline = System.nanoTime() + 10_000_000_000L;
                KnowledgeRecallRoutine.Result recalled = null;
                while (System.nanoTime() < deadline) {
                    recalled = core.run(KnowledgeRecallRoutine.class, new KnowledgeRecallRoutine.Input(
                        "inbox-docs", "zero mandatory models", 3, Boolean.FALSE
                    )).await();
                    if (!recalled.matches().isEmpty()) {
                        break;
                    }
                    Thread.sleep(100L);
                }
                assertNotNull(recalled);
                assertFalse(recalled.matches().isEmpty(), "Expected DirectoryTrigger to auto-index meeting.txt");
                assertEquals("meeting.txt", recalled.matches().getFirst().title());
            } finally {
                client.disconnect();
            }
        } finally {
            core.stop();
            evictKnowledgeDbs(root, "inbox-docs");
        }
    }

    private static void evictKnowledgeDbs(Path root, String... areas) {
        for (String area : areas) {
            ToolkitDatabase.evict(ToolkitDatabase.resolvePath(root, "knowledge", area));
        }
    }

    private static RunDTO awaitRun(CoreClient client, UUID id) throws Exception {
        long deadline = System.nanoTime() + 10_000_000_000L;
        RunDTO run = client.getRun(id);
        while (run == null || (run.finishedAt() == null && System.nanoTime() < deadline)) {
            Thread.sleep(20L);
            run = client.getRun(id);
        }
        assertNotNull(run);
        assertNotNull(run.finishedAt());
        return run;
    }
}
