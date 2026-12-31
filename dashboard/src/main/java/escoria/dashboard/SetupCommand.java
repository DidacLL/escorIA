package escoria.dashboard;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CancellationException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

/** Runs and cancels native commands used to verify locally installed runtimes. */
final class SetupCommand {
    private SetupCommand() {}

    static void destroyProcessTree(Process process) {
        if (process != null && process.isAlive()) {
            process.descendants().forEach(ProcessHandle::destroyForcibly);
            process.destroyForcibly();
        }
    }

    record CommandResult(int exitCode, String output) {}

    /** Runs a short-lived native verification command with cooperative cancellation and bounded wait. */
    static CommandResult run(ProcessBuilder builder, long timeoutSeconds,
                                    AtomicReference<Process> activeProcess, BooleanSupplier cancelled,
                                    String timeoutMessage, String cancelMessage) throws IOException {
        ResourceFileTransfer.checkCancelled(cancelled);
        Path log = Files.createTempFile("escoria-setup-check-", ".log");
        Process process = null;
        try {
            builder.redirectErrorStream(true).redirectOutput(log.toFile());
            process = builder.start();
            process.getOutputStream().close();
            if (activeProcess != null) activeProcess.set(process);
            ResourceFileTransfer.checkCancelled(cancelled);
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(timeoutSeconds);
            while (!process.waitFor(100, TimeUnit.MILLISECONDS)) {
                ResourceFileTransfer.checkCancelled(cancelled);
                if (System.nanoTime() >= deadline) throw new IOException(timeoutMessage);
            }
            ResourceFileTransfer.checkCancelled(cancelled);
            String output = new String(Files.readAllBytes(log), StandardCharsets.UTF_8);
            return new CommandResult(process.exitValue(), output);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new CancellationException(cancelMessage);
        } finally {
            if (process != null) {
                if (activeProcess != null) activeProcess.compareAndSet(process, null);
                destroyProcessTree(process);
            }
            Files.deleteIfExists(log);
        }
    }
}
