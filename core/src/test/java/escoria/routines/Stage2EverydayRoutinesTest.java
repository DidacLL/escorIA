package escoria.routines;

import escoria.core.Core;
import escoria.core.EventTrigger;
import escoria.protocol.CoreClient;
import escoria.protocol.RunDTO;
import escoria.routines.desktop.ContextNoteCaptureRoutine;
import escoria.routines.desktop.WindowOcrExtractRoutine;
import escoria.routines.knowledge.KnowledgeRecallRoutine;
import escoria.operations.knowledge.KnowledgeRemember;
import escoria.toolkit.ToolkitDatabase;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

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

class Stage2EverydayRoutinesTest {

    @Test
    void rememberRecallAndUpdateNotesAcrossRestartWithZeroModels(@TempDir Path root) throws Exception {
        Core core = new Core(root);
        core.start();
        try {
            assertTrue(core.getOperations().containsKey(KnowledgeRemember.class.getName()));
            assertTrue(core.getOperations().containsKey(KnowledgeRecallRoutine.class.getName()));
            assertTrue(core.getOperations().containsKey(ContextNoteCaptureRoutine.class.getName()));
            assertTrue(core.getOperations().containsKey(WindowOcrExtractRoutine.class.getName()));

            KnowledgeRemember.Result saved1 = core.run(KnowledgeRemember.class, new KnowledgeRemember.Input(
                "work",
                "Architecture Rule",
                "Keep toolkit acyclic and never import escoria.core from escoria.toolkit.",
                "AGENTS.md",
                List.of("architecture", "java")
            )).await();
            assertTrue(saved1.created());
            assertEquals("work", saved1.area());
            assertEquals(1, saved1.totalEntries());

            KnowledgeRemember.Result saved2 = core.run(KnowledgeRemember.class, new KnowledgeRemember.Input(
                "work",
                "Lunch Recipe",
                "Roast vegetables with olive oil and rosemary for twenty minutes.",
                "kitchen",
                List.of("food")
            )).await();
            assertTrue(saved2.created());
            assertEquals(2, saved2.totalEntries());

            // Updating an existing title replaces content in place without duplicating entries.
            KnowledgeRemember.Result updated = core.run(KnowledgeRemember.class, new KnowledgeRemember.Input(
                "work",
                "Architecture Rule",
                "Keep toolkit acyclic (only protocol) and store Routine tables in ToolkitDatabase under information/.",
                "ARCHITECTURE.md",
                List.of("architecture, sqlite")
            )).await();
            assertFalse(updated.created());
            assertEquals(saved1.id(), updated.id());
            assertEquals(2, updated.totalEntries());

            // Routine database must live under information/knowledge/work.db, separate from escoria.db.
            Path routineDb = ToolkitDatabase.resolvePath(root, "knowledge", "work");
            assertTrue(Files.isRegularFile(routineDb));
        } finally {
            core.stop();
        }

        // Evict cached Jdbi handle and restart Core to verify full on-disk persistence and zero-model recall.
        ToolkitDatabase.evict(ToolkitDatabase.resolvePath(root, "knowledge", "work"));
        core = new Core(root);
        core.start();
        try {
            KnowledgeRecallRoutine.Result recalled = core.run(KnowledgeRecallRoutine.class, new KnowledgeRecallRoutine.Input(
                "work",
                "acyclic toolkit sqlite database",
                3,
                Boolean.TRUE // Optional extraction remains unavailable without a configured QA model.
            )).await();

            assertEquals("work", recalled.area());
            assertFalse(recalled.matches().isEmpty());
            assertEquals("Architecture Rule", recalled.matches().getFirst().title());
            assertEquals(List.of("architecture, sqlite"), recalled.matches().getFirst().tags());
            assertTrue(recalled.matches().getFirst().content().contains("ToolkitDatabase"));
            assertEquals(KnowledgeRecallRoutine.RankingMethod.FTS5_BM25, recalled.matches().getFirst().rankingMethod());
            assertNull(recalled.answer());
        } finally {
            core.stop();
            ToolkitDatabase.evict(ToolkitDatabase.resolvePath(root, "knowledge", "work"));
        }
    }

    @Test
    void contextNoteCaptureBindsDirectlyToCompanionPromptEventTrigger(@TempDir Path root) throws Exception {
        Core core = new Core(root);
        core.start();
        try {
            var client = new CoreClient();
            try {
                client.connect(core.getSocketPath());
                client.declareEvent("companion.prompt", "Prompt text from Companion");
                client.createTrigger(
                    EventTrigger.class.getName(),
                    "Capture Companion prompt note",
                    ContextNoteCaptureRoutine.class.getName(),
                    Map.of("area", "inbox"),
                    Map.of("eventName", "companion.prompt"),
                    true
                );

                // Emit payload matching CompanionEvents.PromptPayload fields verbatim.
                List<UUID> runIds = client.emitEvent("companion.prompt", Map.of(
                    "text", "Follow up on Stage 2 memory benchmarks tomorrow",
                    "windowHandle", 0L,
                    "processId", 0L,
                    "windowTitle", "Thesis Notes — Obsidian",
                    "processName", "Obsidian.exe"
                ));
                assertEquals(1, runIds.size());

                RunDTO run = awaitRun(client, runIds.getFirst());
                assertNull(run.exception(), () -> "Unexpected exception: " + run.exception());
                assertEquals("inbox", run.output().path("area").asString());
                assertEquals("Obsidian.exe", run.output().path("sourceApp").asString());
                assertEquals("Thesis Notes — Obsidian", run.output().path("windowTitle").asString());

                // Verify the note is immediately searchable via KnowledgeRecallRoutine in the 'inbox' area.
                KnowledgeRecallRoutine.Result recall = core.run(KnowledgeRecallRoutine.class, new KnowledgeRecallRoutine.Input(
                    "inbox", "Stage 2 memory benchmarks", 3, Boolean.FALSE
                )).await();
                assertEquals(1, recall.matches().size());
                assertTrue(recall.matches().getFirst().source().contains("Obsidian.exe"));
            } finally {
                client.disconnect();
            }
        } finally {
            core.stop();
            ToolkitDatabase.evict(ToolkitDatabase.resolvePath(root, "knowledge", "inbox"));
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
