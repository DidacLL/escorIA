import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Reproducible proof runner for Issue #26:
 * 1. Stale descriptor recovery + independent core launch from a separate client JVM that then exits.
 * 2. Duplicate core launch prevention via FileLock.
 * 3. Out-of-order IPC responses over loopback TCP/JSON-lines.
 * 4. Detachment & reattachment from a second client JVM to the SAME core session & PID,
 *    answering a waiting nested owner-input call (with invalid, valid, and duplicate replies)
 *    while an unrelated operation completes concurrently, plus nested observation & JUL JSONL logs.
 * 5. Live incompatible core rejection without launching another core or killing the live one.
 */
public final class ProofRunner {

    public static void main(String[] args) throws Exception {
        if (args.length > 0 && "client-step1".equals(args[0])) {
            runClientStep1(Path.of(args[1]), Path.of(args[2]));
            return;
        }
        if (args.length > 0 && "client-step2".equals(args[0])) {
            runClientStep2(Path.of(args[1]), Path.of(args[2]), args[3], Long.parseLong(args[4]), args[5]);
            return;
        }

        Path baseDir = Files.createTempDirectory("escoria-core-ipc-proof-");
        Path dataDir = baseDir.resolve("data");
        Path incompatDir = baseDir.resolve("incompat");
        Path classesDir = Path.of(ProofRunner.class.getProtectionDomain().getCodeSource().getLocation().toURI());

        System.out.println("Java version: " + System.getProperty("java.version")
                + " (" + System.getProperty("java.vm.name") + ")");
        System.out.println("OS: " + System.getProperty("os.name") + " " + System.getProperty("os.version")
                + " (" + System.getProperty("os.arch") + ")");
        System.out.println("Temp workdir: " + baseDir);

        // 1. Write stale core.json pointing to a closed loopback port (no lock held).
        Files.createDirectories(dataDir);
        Files.writeString(dataDir.resolve("core.json"),
                "{\"protocolVersion\":1,\"host\":\"127.0.0.1\",\"port\":1,\"sessionId\":\"stale\",\"secret\":\"stale\",\"pid\":999999}\n");

        // 2. Spawn Client 1 in a separate JVM: recovers from stale descriptor, launches independent CoreProcess,
        //    starts ask-and-compute, and EXITS completely.
        String step1Out = runSubprocessClient(classesDir, "client-step1", dataDir.toString(), classesDir.toString());
        System.out.println("[Step 1 - Client 1 exited]\n" + step1Out.trim());
        String[] parts = extractMarker(step1Out, "STEP1_OK ").split(" ");
        String sessionId = parts[0];
        long corePid = Long.parseLong(parts[1]);
        String execId = parts[2];

        // Verify CoreProcess is STILL ALIVE after Client 1 JVM terminated!
        assertTrue(ProcessHandle.of(corePid).map(ProcessHandle::isAlive).orElse(false),
                "CoreProcess PID " + corePid + " must stay alive after Client 1 JVM exits");
        System.out.println("Verified: CoreProcess pid=" + corePid + " survived Client 1 exit.");

        // Verify descriptor permissions are restricted to current user (POSIX 0600 or Windows ACL)
        Path descPath = dataDir.resolve("core.json");
        var posixView = Files.getFileAttributeView(descPath, java.nio.file.attribute.PosixFileAttributeView.class);
        if (posixView != null) {
            String perms = java.nio.file.attribute.PosixFilePermissions.toString(Files.getPosixFilePermissions(descPath));
            assertTrue("rw-------".equals(perms), "Expected rw------- on core.json, got " + perms);
            System.out.println("Verified: core.json POSIX permissions=" + perms);
        } else {
            var aclView = Files.getFileAttributeView(descPath, java.nio.file.attribute.AclFileAttributeView.class);
            if (aclView != null) {
                assertTrue(aclView.getAcl().size() == 1, "Expected single owner ACL on core.json");
                System.out.println("Verified: core.json Windows ACL entries=" + aclView.getAcl().size());
            }
        }

        // 3. Attempt a duplicate CoreProcess launch on the same dataDir: must exit with code 2 (lock held).
        int dupExit = runDuplicateCoreAttempt(classesDir, dataDir);
        assertTrue(dupExit == 2, "Duplicate CoreProcess must fail lock acquisition with exit=2, got " + dupExit);
        System.out.println("Verified: Duplicate CoreProcess rejected by FileLock (exit=" + dupExit + ").");

        // 4. Spawn Client 2 in a separate JVM: attaches to SAME core, checks out-of-order IPC,
        //    verifies pending interaction, runs unrelated fast-echo while waiting, tests invalid/valid/duplicate replies,
        //    inspects nested observations, and shuts down core cleanly.
        String step2Out = runSubprocessClient(classesDir, "client-step2",
                dataDir.toString(), classesDir.toString(), sessionId, String.valueOf(corePid), execId);
        System.out.println("[Step 2 - Client 2 exited]\n" + step2Out.trim());
        assertTrue(step2Out.contains("STEP2_OK"), "Client 2 must report STEP2_OK");

        // Verify clean shutdown removed descriptor and preserved observations.jsonl
        Thread.sleep(300);
        assertTrue(!Files.exists(dataDir.resolve("core.json")), "core.json must be removed on clean shutdown");
        Path obsLog = dataDir.resolve("observations.jsonl");
        assertTrue(Files.exists(obsLog), "observations.jsonl must persist after shutdown");
        List<String> logLines = Files.readAllLines(obsLog);
        assertTrue(logLines.size() >= 3, "observations.jsonl should have >=3 JSONL records, got " + logLines.size());
        System.out.println("Verified: observations.jsonl persisted with " + logLines.size() + " JSON-lines records.");

        // 5. Live incompatible core test: start core with protocolVersion=99, attempt client attach with version=1.
        ClientHelper.launchIndependentCore(incompatDir, classesDir, 99);
        long incompatPid = waitForDescriptorPid(incompatDir.resolve("core.json"));
        try {
            ClientHelper.attachOrLaunch(incompatDir, classesDir, 1, true);
            throw new AssertionError("Expected IncompatibleCoreException");
        } catch (ClientHelper.IncompatibleCoreException expected) {
            System.out.println("Verified: Live incompatible core rejected handshake: " + expected.getMessage());
        }
        assertTrue(ProcessHandle.of(incompatPid).map(ProcessHandle::isAlive).orElse(false),
                "Incompatible core must NOT be killed by failed client attachment");
        // Cleanly shut down the incompatible core using protocolVersion=99
        try (ClientHelper admin = ClientHelper.attachOrLaunch(incompatDir, classesDir, 99, false)) {
            admin.request("core.shutdown", Map.of());
        }
        System.out.println("ALL PROOFS PASSED.");
    }

    private static void runClientStep1(Path dataDir, Path classesDir) throws Exception {
        try (ClientHelper client = ClientHelper.attachOrLaunch(dataDir, classesDir, 1, true)) {
            Map<String, Object> invokeRes = client.request("operation.invoke", Map.of(
                    "operationId", "ask-and-compute",
                    "arguments", Map.of("input", "itemA")));
            String execId = String.valueOf(invokeRes.get("executionId"));
            // Wait briefly so ask-and-compute enters owner.ask and registers pending interaction
            Thread.sleep(300);
            System.out.println("STEP1_OK " + client.sessionId + " " + client.corePid + " " + execId);
        }
    }

    @SuppressWarnings("unchecked")
    private static void runClientStep2(Path dataDir, Path classesDir,
            String expectedSessionId, long expectedPid, String execId) throws Exception {
        try (ClientHelper client = ClientHelper.attachOrLaunch(dataDir, classesDir, 1, false)) {
            assertTrue(expectedSessionId.equals(client.sessionId),
                    "Reattached sessionId mismatch: " + client.sessionId + " vs " + expectedSessionId);
            assertTrue(expectedPid == client.corePid,
                    "Reattached corePid mismatch: " + client.corePid + " vs " + expectedPid);

            // Out-of-order IPC response correlation test:
            // Send a slow IPC request (300ms) first, then a fast IPC request (0ms) second.
            // Assert the second response arrives first and each response correlates to its own request ID and tag.
            List<String> arrivalOrder = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
            CompletableFuture<Map<String, Object>> slowIpc = client.requestAsync("proof.delay",
                    Map.of("delayMs", 300, "tag", "slow"))
                    .whenComplete((resp, err) -> {
                        if (resp != null) arrivalOrder.add(String.valueOf(((Map<String, Object>) resp.get("result")).get("tag")));
                    });
            CompletableFuture<Map<String, Object>> fastIpc = client.requestAsync("proof.delay",
                    Map.of("delayMs", 0, "tag", "fast"))
                    .whenComplete((resp, err) -> {
                        if (resp != null) arrivalOrder.add(String.valueOf(((Map<String, Object>) resp.get("result")).get("tag")));
                    });
            CompletableFuture.allOf(slowIpc, fastIpc).get();
            assertTrue(List.of("fast", "slow").equals(arrivalOrder),
                    "Expected out-of-order arrival [fast, slow], got " + arrivalOrder);
            assertTrue("slow".equals(((Map<String, Object>) slowIpc.get().get("result")).get("tag")),
                    "Slow request future must correlate to tag=slow");
            assertTrue("fast".equals(((Map<String, Object>) fastIpc.get().get("result")).get("tag")),
                    "Fast request future must correlate to tag=fast");

            // Concurrent unrelated operation test while ask-and-compute is waiting on owner.ask
            Map<String, Object> fastRes = client.request("operation.invoke", Map.of(
                    "operationId", "fast-echo",
                    "arguments", Map.of("input", "hello-concurrent")));
            String fastExecId = String.valueOf(fastRes.get("executionId"));

            // Wait briefly for fast-echo to complete while ask-and-compute is STILL waiting on owner.ask
            Thread.sleep(150);
            Map<String, Object> fastInspect = client.request("execution.inspect", Map.of("executionId", fastExecId));
            Map<String, Object> fastExec = (Map<String, Object>) fastInspect.get("execution");
            assertTrue("COMPLETED".equals(fastExec.get("status")),
                    "Unrelated fast-echo must complete while ask-and-compute is waiting");

            // Query pending interactions missed while detached
            Map<String, Object> pendingRes = client.request("interaction.pending", Map.of());
            List<Map<String, Object>> pendingList = (List<Map<String, Object>>) pendingRes.get("interactions");
            assertTrue(pendingList.size() == 1, "Expected 1 pending interaction, got " + pendingList.size());
            Map<String, Object> item = pendingList.get(0);
            String interactionId = String.valueOf(item.get("interactionId"));
            assertTrue(execId.equals(item.get("executionId")), "Interaction must correlate to " + execId);

            // Invalid reply must be rejected and keep question pending
            try {
                client.request("interaction.reply", Map.of("interactionId", interactionId, "answer", "not-an-int"));
                throw new AssertionError("Expected INVALID_ANSWER error");
            } catch (ClientHelper.RemoteErrorException e) {
                assertTrue("INVALID_ANSWER".equals(e.code), "Expected INVALID_ANSWER, got " + e.code);
            }

            // Valid reply completes the waiting nested call
            Map<String, Object> replyOk = client.request("interaction.reply",
                    Map.of("interactionId", interactionId, "answer", "7"));
            assertTrue(Boolean.TRUE.equals(replyOk.get("accepted")), "Reply should be accepted");

            // Duplicate reply must be rejected with ALREADY_RESOLVED
            try {
                client.request("interaction.reply", Map.of("interactionId", interactionId, "answer", "8"));
                throw new AssertionError("Expected ALREADY_RESOLVED error");
            } catch (ClientHelper.RemoteErrorException e) {
                assertTrue("ALREADY_RESOLVED".equals(e.code), "Expected ALREADY_RESOLVED, got " + e.code);
            }

            // Poll execution.inspect until ask-and-compute completes
            Map<String, Object> inspect = null;
            for (int i = 0; i < 20; i++) {
                inspect = client.request("execution.inspect", Map.of("executionId", execId));
                Map<String, Object> ex = (Map<String, Object>) inspect.get("execution");
                if ("COMPLETED".equals(ex.get("status"))) {
                    break;
                }
                Thread.sleep(50);
            }
            Map<String, Object> ex = (Map<String, Object>) inspect.get("execution");
            assertTrue("COMPLETED".equals(ex.get("status")), "ask-and-compute must complete");
            assertTrue("itemA * 7 => 70".equals(ex.get("result")), "Unexpected result: " + ex.get("result"));

            List<Map<String, Object>> obs = (List<Map<String, Object>>) inspect.get("observations");
            assertTrue(obs.size() == 2, "Expected 2 nested call observations (owner.ask + ask-and-compute), got " + obs.size());
            Map<String, Object> childObs = obs.get(0);
            Map<String, Object> rootObs = obs.get(1);
            assertTrue("owner.ask".equals(childObs.get("operationId")), "First completed call should be owner.ask");
            assertTrue("ask-and-compute".equals(rootObs.get("operationId")), "Root call should be ask-and-compute");
            assertTrue(rootObs.get("callId").equals(childObs.get("parentCallId")),
                    "Child parentCallId must match root callId");
            assertTrue(rootObs.get("effects").toString().contains("multiplied by 7"),
                    "Expected reported effect on root call");

            client.request("core.shutdown", Map.of());
            System.out.println("STEP2_OK sessionId=" + client.sessionId + " observations=" + obs.size());
        }
    }

    private static String runSubprocessClient(Path classesDir, String... args) throws Exception {
        String javaExe = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        String[] cmd = new String[4 + args.length];
        cmd[0] = javaExe;
        cmd[1] = "-cp";
        cmd[2] = classesDir.toAbsolutePath().toString();
        cmd[3] = "ProofRunner";
        System.arraycopy(args, 0, cmd, 4, args.length);
        Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        String out = new String(p.getInputStream().readAllBytes());
        int code = p.waitFor();
        if (code != 0) {
            throw new IllegalStateException("Subprocess " + args[0] + " failed (exit=" + code + "):\n" + out);
        }
        return out;
    }

    private static int runDuplicateCoreAttempt(Path classesDir, Path dataDir) throws Exception {
        String javaExe = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        Process p = new ProcessBuilder(
                javaExe, "-cp", classesDir.toAbsolutePath().toString(),
                "CoreProcess", "--data-dir", dataDir.toAbsolutePath().toString())
                .redirectErrorStream(true)
                .start();
        return p.waitFor();
    }

    private static long waitForDescriptorPid(Path descPath) throws Exception {
        long deadline = System.currentTimeMillis() + 5000;
        while (System.currentTimeMillis() < deadline) {
            if (Files.exists(descPath)) {
                try {
                    Map<String, Object> desc = MiniJson.parseObject(Files.readString(descPath));
                    return ((Number) desc.get("pid")).longValue();
                } catch (Exception ignored) {
                }
            }
            Thread.sleep(100);
        }
        throw new IllegalStateException("Timed out waiting for " + descPath);
    }

    private static String extractMarker(String output, String prefix) {
        for (String line : output.split("\\R")) {
            if (line.startsWith(prefix)) {
                return line.substring(prefix.length()).trim();
            }
        }
        throw new IllegalStateException("Missing marker " + prefix + " in:\n" + output);
    }

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) {
            throw new AssertionError(msg);
        }
    }
}
