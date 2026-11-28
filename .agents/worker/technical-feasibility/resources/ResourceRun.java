import java.io.IOException;
import java.io.PrintWriter;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public final class ResourceRun {
    private static final int CLIENTS = 4;
    private static final int CALLS_PER_CLIENT = 40;
    private static final int SEND_INTERVAL_MS = 125;

    public static void main(String[] args) throws Exception {
        String role = args[0];
        Path dir = Path.of(args[1]);
        if (!"calls".equals(role)) {
            startHeapSampling(dir.resolve(role + "-heap.csv"));
        }
        switch (role) {
            case "core" -> CoreProcess.main(new String[]{"--data-dir", dir.resolve("core-data").toString()});
            case "dashboard" -> DesktopProof.main(new String[]{"dashboard"});
            case "calls" -> runCalls(dir, Path.of(args[2]));
            case "compiler" -> runCompiler(dir);
            default -> throw new IllegalArgumentException("Unknown role " + role);
        }
    }

    private static void startHeapSampling(Path path) throws IOException {
        var memory = ManagementFactory.getMemoryMXBean();
        var runtime = ManagementFactory.getRuntimeMXBean();
        System.out.println("VM " + runtime.getVmName() + " " + runtime.getVmVersion()
                + " processors=" + Runtime.getRuntime().availableProcessors()
                + " gc=" + ManagementFactory.getGarbageCollectorMXBeans().stream().map(b -> b.getName()).toList()
                + " args=" + runtime.getInputArguments());
        var writer = new PrintWriter(Files.newBufferedWriter(path), true);
        writer.println("UnixMs,HeapUsedBytes,HeapCommittedBytes,HeapMaxBytes,NonHeapUsedBytes");
        Thread.ofPlatform().daemon().name("resource-heap-sampler").start(() -> {
            try (writer) {
                for (;;) {
                    var heap = memory.getHeapMemoryUsage();
                    var nonHeap = memory.getNonHeapMemoryUsage();
                    writer.println(System.currentTimeMillis() + "," + heap.getUsed() + ","
                            + heap.getCommitted() + "," + heap.getMax() + "," + nonHeap.getUsed());
                    Thread.sleep(100);
                }
            } catch (InterruptedException stop) {
                Thread.currentThread().interrupt();
            }
        });
    }

    private static void runCompiler(Path dir) throws Exception {
        signal(dir, "compiler-ready");
        await(dir, "compile-go");
        long started = System.nanoTime();
        proof.Proof.main(new String[]{dir.resolve("owner").toString()});
        System.out.println("Compile/load sequence elapsed ms=" + (System.nanoTime() - started) / 1_000_000);
        signal(dir, "compile-done");
        await(dir, "compiler-stop");
    }

    private static void runCalls(Path dir, Path classes) throws Exception {
        Path data = dir.resolve("core-data");
        String execution;
        String interaction;
        try (var client = attach(data, classes)) {
            execution = invoke(client, "ask-and-compute", "itemA");
            interaction = waitForInteraction(client, execution);
        }
        System.out.println("One owner question pending; initiating client detached");
        signal(dir, "calls-waiting");
        await(dir, "burst-go");

        var ids = new String[CLIENTS][];
        try (var workers = Executors.newVirtualThreadPerTaskExecutor()) {
            var tasks = new java.util.ArrayList<Future<String[]>>();
            for (int index = 0; index < CLIENTS; index++) {
                int clientNumber = index;
                tasks.add(workers.submit(() -> {
                    try (var client = attach(data, classes)) {
                        var calls = new String[CALLS_PER_CLIENT + 1];
                        calls[0] = invoke(client, "slow-delay", 500);
                        for (int call = 1; call < calls.length; call++) {
                            calls[call] = invoke(client, "fast-echo", clientNumber + "/" + call);
                            Thread.sleep(SEND_INTERVAL_MS);
                        }
                        return calls;
                    }
                }));
            }
            for (int index = 0; index < tasks.size(); index++) {
                ids[index] = tasks.get(index).get();
            }
        }
        try (var client = attach(data, classes)) {
            verifyCompleted(client, ids);
            if (!interaction.equals(waitForInteraction(client, execution))) {
                throw new IllegalStateException("Original owner question changed");
            }
            System.out.println((CLIENTS * CALLS_PER_CLIENT) + " fast-echo + " + CLIENTS
                    + " slow-delay executions completed while the owner question remained pending");
            signal(dir, "burst-done");
            await(dir, "reply-go");
            client.request("interaction.reply", Map.of("interactionId", interaction, "answer", "7"));
            for (int attempt = 0; attempt < 100; attempt++) {
                var result = (Map<?, ?>) client.request("execution.inspect", Map.of("executionId", execution))
                        .get("execution");
                if ("COMPLETED".equals(result.get("status")) && "itemA * 7 => 70".equals(result.get("result"))) {
                    System.out.println("Detached owner call completed with the correct reply");
                    signal(dir, "reply-done");
                    break;
                }
                Thread.sleep(20);
            }
        }
        if (!Files.exists(dir.resolve("reply-done"))) {
            throw new IllegalStateException("The owner call did not complete with its expected result");
        }
        await(dir, "core-stop");
        try (var client = attach(data, classes)) {
            client.request("core.shutdown", Map.of());
        }
    }

    private static String waitForInteraction(ClientHelper client, String execution) throws Exception {
        for (int attempt = 0; attempt < 100; attempt++) {
            var items = (List<?>) client.request("interaction.pending", Map.of()).get("interactions");
            if (items.size() == 1 && items.getFirst() instanceof Map<?, ?> item
                    && execution.equals(item.get("executionId"))) {
                return (String) item.get("interactionId");
            }
            Thread.sleep(20);
        }
        throw new IllegalStateException("Expected one pending question for " + execution);
    }

    private static void verifyCompleted(ClientHelper client, String[][] ids) throws IOException {
        var completed = new java.util.HashMap<Object, Object>();
        var rows = (List<?>) client.request("execution.list", Map.of()).get("executions");
        for (Object row : rows) {
            var execution = (Map<?, ?>) row;
            if ("COMPLETED".equals(execution.get("status"))) {
                completed.put(execution.get("executionId"), execution.get("result"));
            }
        }
        if (completed.size() != CLIENTS * (CALLS_PER_CLIENT + 1)
                || Arrays.stream(ids).flatMap(Arrays::stream).anyMatch(id -> !completed.containsKey(id))) {
            throw new IllegalStateException("Missing completed calls while owner input was pending");
        }
        for (int clientIndex = 0; clientIndex < ids.length; clientIndex++) {
            if (!"slept:500".equals(completed.get(ids[clientIndex][0]))) {
                throw new IllegalStateException("Wrong delay result");
            }
            for (int index = 1; index < ids[clientIndex].length; index++) {
                if (!("echo:" + clientIndex + "/" + index).equals(completed.get(ids[clientIndex][index]))) {
                    throw new IllegalStateException("Wrong echo result");
                }
            }
        }
    }

    private static ClientHelper attach(Path data, Path classes) throws Exception {
        return ClientHelper.attachOrLaunch(data, classes, 1, false);
    }

    private static String invoke(ClientHelper client, String operation, Object input) throws Exception {
        return (String) client.request("operation.invoke",
                Map.of("operationId", operation, "arguments", Map.of("input", input))).get("executionId");
    }

    private static void signal(Path dir, String marker) throws IOException {
        Files.createFile(dir.resolve(marker));
    }

    private static void await(Path dir, String marker) throws Exception {
        long deadline = System.nanoTime() + 90_000_000_000L;
        while (!Files.exists(dir.resolve(marker))) {
            if (System.nanoTime() > deadline) {
                throw new IllegalStateException("Timed out waiting for " + marker);
            }
            Thread.sleep(15);
        }
    }
}
