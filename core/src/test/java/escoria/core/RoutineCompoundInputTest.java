package escoria.core;

import escoria.protocol.CompilationResult;
import escoria.protocol.CoreClient;
import escoria.protocol.OperationDTO;
import escoria.protocol.RoutineSource;
import escoria.protocol.RunDTO;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RoutineCompoundInputTest {

    @Test
    void compilesPersistsDiscoversAndRunsCompoundInputRoutine(@TempDir Path root) throws Exception {
        String className = "escoria.routines.custom.CompoundPromptDemo";
        var source = new RoutineSource(
            className,
            "Compound Prompt Demo",
            "Receives a generated Input record with optional fields.",
            null,
            "",
            "String",
            false,
            List.of("java.util.List"),
            List.of(),
            """
            String app = input.processName() == null ? "none" : input.processName();
            int tagCount = input.tags() == null ? 0 : input.tags().size();
            return input.text() + "@" + app + "#" + tagCount;
            """,
            List.of("@Deprecated String text", "Long windowHandle", "String processName", "List<String> tags")
        );

        Core core = new Core(root);
        core.start();
        try {
            var client = new CoreClient();
            try {
                client.connect(core.getSocketPath());
                CompilationResult compiled = client.compileRoutine(source);
                assertTrue(compiled.successful(), () -> "Compile diagnostics: " + compiled.diagnostics());

                RoutineSource persisted = client.getRoutines().stream()
                    .filter(r -> className.equals(r.className()))
                    .findFirst()
                    .orElseThrow();
                assertEquals(source.inputFields(), persisted.inputFields());
            } finally {
                client.disconnect();
            }
        } finally {
            core.stop();
        }

        // Restart Core to discover the compiled compound-input Routine and execute it via protocol JSON.
        core = new Core(root);
        core.start();
        try {
            var client = new CoreClient();
            try {
                client.connect(core.getSocketPath());
                OperationDTO discovered = client.getOperations().stream()
                    .filter(op -> className.equals(op.className()))
                    .findFirst()
                    .orElseThrow();
                assertNotNull(discovered.inputType().fields());
                assertEquals(4, discovered.inputType().fields().size());
                assertEquals("text", discovered.inputType().fields().get(0).name());
                assertEquals("windowHandle", discovered.inputType().fields().get(1).name());

                // Full payload
                UUID fullId = client.run(className, Map.of(
                    "text", "hello",
                    "windowHandle", 1234L,
                    "processName", "notepad.exe",
                    "tags", List.of("a", "b")
                ), "test");
                RunDTO fullRun = awaitRun(client, fullId);
                assertNull(fullRun.exception());
                assertEquals("hello@notepad.exe#2", fullRun.output().asString());

                // Partial payload with omitted optional fields
                UUID partialId = client.run(className, Map.of("text", "only-text"), "test");
                RunDTO partialRun = awaitRun(client, partialId);
                assertNull(partialRun.exception());
                assertEquals("only-text@none#0", partialRun.output().asString());
            } finally {
                client.disconnect();
            }
        } finally {
            core.stop();
        }
    }

    @Test
    void compilesResumableCompoundInputRoutineAndRejectsInvalidDeclarations(@TempDir Path root) throws Exception {
        Core core = new Core(root);
        core.start();
        try {
            var compiler = core.getRoutineCompiler();

            var resumable = new RoutineSource(
                "escoria.routines.custom.ResumableCompoundDemo",
                "Resumable Compound",
                "",
                null,
                "",
                "String",
                true,
                List.of(),
                List.of(),
                """
                String prefix = input.prefix();
                checkpoint(prefix, input);
                return prefix + ":" + input.count();
                """,
                List.of("String prefix", "int count")
            );
            CompilationResult compiled = compiler.compile(resumable);
            assertTrue(compiled.successful(), () -> "Diagnostics: " + compiled.diagnostics());

            var withFamily = new RoutineSource(
                "escoria.routines.custom.InvalidFamilyCompound",
                "", "", "escoria.families.Rank", "", "",
                false, List.of(), List.of(), "return null;",
                List.of("String query")
            );
            assertFalse(compiler.compile(withFamily).successful());

            for (var fields : List.of(List.of("String"), List.of("String a", "int a"), List.of("String class"))) {
                var invalid = new RoutineSource(
                    "escoria.routines.custom.InvalidCompoundFields", "", "", null, "", "String",
                    false, List.of(), List.of(), "return null;", fields
                );
                CompilationResult rejected = compiler.compile(invalid);
                assertFalse(rejected.successful());
                assertFalse(rejected.diagnostics().isEmpty());
            }
        } finally {
            core.stop();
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
