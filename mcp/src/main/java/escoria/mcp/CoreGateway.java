package escoria.mcp;

import escoria.protocol.ApplicationPaths;
import escoria.protocol.CompilationResult;
import escoria.protocol.CoreClient;
import escoria.protocol.FamilyDTO;
import escoria.protocol.Notification;
import escoria.protocol.OperationDTO;
import escoria.protocol.RoutineSource;
import escoria.protocol.RunDTO;
import escoria.protocol.RunSummary;
import escoria.protocol.SystemResources;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Thin access interface over {@link CoreClient} and Core's local log files.
 * Kept minimal so {@link McpServer} stays a 1:1 wrapper over {@code local-protocol}.
 */
public interface CoreGateway extends AutoCloseable {

    List<OperationDTO> getOperations() throws IOException;

    List<FamilyDTO> getFamilies() throws IOException;

    SystemResources getSystemResources() throws IOException;

    UUID run(String operationClass, Object input, String callerId) throws IOException;

    RunDTO getRun(UUID id) throws IOException;

    List<RunSummary> getRunSummaries(boolean sessionOnly) throws IOException;

    List<RoutineSource> getRoutines() throws IOException;

    void saveRoutine(RoutineSource source) throws IOException;

    CompilationResult compileRoutine(RoutineSource source) throws IOException;

    void deleteRoutine(String className) throws IOException;

    List<Notification> getNotifications() throws IOException;

    void respondNotification(UUID id, String answer) throws IOException;

    long stopCore() throws IOException;

    String readRecentLogs(int maxLines) throws IOException;

    @Override
    default void close() throws IOException {}

    /** Default implementation backed by a live {@link CoreClient} with transparent reconnect. */
    final class Live implements CoreGateway {

        private final CoreClient client = new CoreClient();
        private final Path logsDir;
        private boolean connected;

        public Live() {
            this(ApplicationPaths.LOGS);
        }

        public Live(Path logsDir) {
            this.logsDir = logsDir;
        }

        @FunctionalInterface
        private interface Call<T> {
            T execute(CoreClient client) throws IOException;
        }

        private synchronized <T> T call(Call<T> action) throws IOException {
            ensureConnected();
            try {
                return action.execute(client);
            } catch (IOException firstFailure) {
                reconnect();
                return action.execute(client);
            }
        }

        private void ensureConnected() throws IOException {
            if (!connected) {
                client.connect();
                connected = true;
            }
        }

        private void reconnect() throws IOException {
            try {
                client.disconnect();
            } catch (IOException ignored) {
                // Best-effort cleanup before reconnecting.
            }
            connected = false;
            client.connect();
            connected = true;
        }

        @Override
        public List<OperationDTO> getOperations() throws IOException {
            return call(CoreClient::getOperations);
        }

        @Override
        public List<FamilyDTO> getFamilies() throws IOException {
            return call(CoreClient::getFamilies);
        }

        @Override
        public SystemResources getSystemResources() throws IOException {
            return call(CoreClient::getSystemResources);
        }

        @Override
        public UUID run(String operationClass, Object input, String callerId) throws IOException {
            return call(c -> c.run(operationClass, input, callerId));
        }

        @Override
        public RunDTO getRun(UUID id) throws IOException {
            return call(c -> c.getRun(id));
        }

        @Override
        public List<RunSummary> getRunSummaries(boolean sessionOnly) throws IOException {
            return call(c -> sessionOnly ? c.getSessionRunSummaries() : c.getRunSummaries());
        }

        @Override
        public List<RoutineSource> getRoutines() throws IOException {
            return call(CoreClient::getRoutines);
        }

        @Override
        public void saveRoutine(RoutineSource source) throws IOException {
            call(c -> {
                c.saveRoutine(source);
                return null;
            });
        }

        @Override
        public CompilationResult compileRoutine(RoutineSource source) throws IOException {
            return call(c -> c.compileRoutine(source));
        }

        @Override
        public void deleteRoutine(String className) throws IOException {
            call(c -> {
                c.deleteRoutine(className);
                return null;
            });
        }

        @Override
        public List<Notification> getNotifications() throws IOException {
            return call(CoreClient::getNotifications);
        }

        @Override
        public void respondNotification(UUID id, String answer) throws IOException {
            call(c -> {
                c.respondNotification(id, answer);
                return null;
            });
        }

        @Override
        public long stopCore() throws IOException {
            long pid = call(CoreClient::stopCore);
            connected = false;
            return pid;
        }

        @Override
        public String readRecentLogs(int maxLines) throws IOException {
            int limit = Math.max(1, Math.min(maxLines, 2000));
            if (!Files.isDirectory(logsDir)) {
                return "";
            }
            Path latest;
            try (var stream = Files.list(logsDir)) {
                latest = stream
                    .filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().endsWith(".log"))
                    .max(Comparator.comparingLong(p -> {
                        try {
                            return Files.getLastModifiedTime(p).toMillis();
                        } catch (IOException e) {
                            return Long.MIN_VALUE;
                        }
                    }))
                    .orElse(null);
            }
            if (latest == null) {
                return "";
            }
            List<String> lines = Files.readAllLines(latest, StandardCharsets.UTF_8);
            int start = Math.max(0, lines.size() - limit);
            return String.join(System.lineSeparator(), lines.subList(start, lines.size()));
        }

        @Override
        public synchronized void close() throws IOException {
            connected = false;
            client.disconnect();
        }
    }
}
