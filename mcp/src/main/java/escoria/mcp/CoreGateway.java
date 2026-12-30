package escoria.mcp;

import escoria.protocol.ApplicationPaths;
import escoria.protocol.CompilationResult;
import escoria.protocol.CoreClient;
import escoria.protocol.DeclaredEventDTO;
import escoria.protocol.FamilyDTO;
import escoria.protocol.LocalProtocol;
import escoria.protocol.Notification;
import escoria.protocol.OperationDTO;
import escoria.protocol.RoutineSource;
import escoria.protocol.RunDTO;
import escoria.protocol.RunSummary;
import escoria.protocol.SystemResources;
import escoria.protocol.TriggerDTO;
import escoria.protocol.TriggerTypeDTO;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.io.BufferedReader;
import java.nio.channels.Channels;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Properties;
import java.util.UUID;

/**
 * Thin access boundary over {@link CoreClient} and the owner's local log and configuration files.
 *
 * <p>Kept strictly 1:1 with {@code local-protocol} so both {@link McpServer} and {@link EscoriaCli}
 * remain pure Core consumers with no domain logic or dependency on {@code escoria.core}.
 */
public interface CoreGateway extends AutoCloseable {

    String MCP_ENABLED_KEY = "mcp.enabled";

    boolean isMcpEnabled() throws IOException;

    boolean ping() throws IOException;

    List<OperationDTO> getOperations() throws IOException;

    List<FamilyDTO> getFamilies() throws IOException;

    SystemResources getSystemResources() throws IOException;

    UUID run(String operationClass, Object input, String callerId) throws IOException;

    RunDTO getRun(UUID id) throws IOException;

    List<RunSummary> getRunSummaries(boolean sessionOnly, String callerId, int limit) throws IOException;

    List<RunSummary> getActiveRunSummaries() throws IOException;

    boolean stopRun(UUID id) throws IOException;

    List<RoutineSource> getRoutines() throws IOException;

    void saveRoutine(RoutineSource source) throws IOException;

    CompilationResult compileRoutine(RoutineSource source) throws IOException;

    void deleteRoutine(String className) throws IOException;

    List<Notification> getNotifications() throws IOException;

    void respondNotification(UUID id, String answer) throws IOException;

    List<TriggerTypeDTO> getTriggerTypes() throws IOException;

    List<TriggerDTO> getTriggers() throws IOException;

    TriggerDTO createTrigger(
        String triggerClass,
        String name,
        String operationClass,
        Object input,
        Object config,
        boolean enabled
    ) throws IOException;

    TriggerDTO updateTrigger(
        UUID id,
        String name,
        String operationClass,
        Object input,
        Object config,
        boolean enabled
    ) throws IOException;

    TriggerDTO setTriggerEnabled(UUID id, boolean enabled) throws IOException;

    void deleteTrigger(UUID id) throws IOException;

    void declareEvent(String name, String description) throws IOException;

    List<DeclaredEventDTO> getDeclaredEvents() throws IOException;

    List<UUID> emitEvent(String eventName, Object payload) throws IOException;

    UUID fireTrigger(UUID id, Object payload) throws IOException;

    long stopCore() throws IOException;

    String readRecentLogs(int maxLines) throws IOException;

    List<String> listConfigFiles() throws IOException;

    String readConfigFile(String name) throws IOException;

    void writeConfigFile(String name, String content) throws IOException;

    @Override
    default void close() throws IOException {}

    /**
     * Live implementation backed by {@link CoreClient} over {@code AF_UNIX} and direct access to
     * the target escorIA root's {@code logs/} and {@code configuration/} directories.
     */
    final class Live implements CoreGateway {

        private static final int MAX_LOG_LINES = 2000;

        private final CoreClient client = new CoreClient();
        private final Path root;
        private final Path socketPath;
        private final Path logsDir;
        private final Path configDir;

        public Live() {
            this(ApplicationPaths.ROOT);
        }

        public Live(Path root) {
            this.root = Objects.requireNonNull(root, "root").toAbsolutePath().normalize();
            this.socketPath = LocalProtocol.socketPath(this.root);
            this.logsDir = this.root.resolve("logs");
            this.configDir = this.root.resolve("configuration");
        }

        Live(Path socketPath, Path logsDir, Path configDir) {
            this.root = logsDir.toAbsolutePath().normalize().getParent();
            this.socketPath = Objects.requireNonNull(socketPath, "socketPath").toAbsolutePath().normalize();
            this.logsDir = Objects.requireNonNull(logsDir, "logsDir").toAbsolutePath().normalize();
            this.configDir = Objects.requireNonNull(configDir, "configDir").toAbsolutePath().normalize();
        }

        @FunctionalInterface
        private interface Call<T> {
            T execute(CoreClient client) throws IOException;
        }

        /** Executes an idempotent read, transparently reconnecting once if the socket dropped. */
        private synchronized <T> T callIdempotent(Call<T> action) throws IOException {
            ensureConnected();
            try {
                return action.execute(client);
            } catch (IOException firstFailure) {
                reconnect();
                return action.execute(client);
            }
        }

        /**
         * Executes a mutating or side-effecting call once without blind retry on I/O error
         * so operations like {@code run}, {@code emitEvent}, or {@code stopCore} are never duplicated.
         */
        private synchronized <T> T callOnce(Call<T> action) throws IOException {
            ensureConnected();
            return action.execute(client);
        }

        private void ensureConnected() throws IOException {
            if (!client.isConnected()) {
                client.connect(socketPath);
            }
        }

        private void reconnect() throws IOException {
            try {
                client.disconnect();
            } catch (IOException ignored) {
                // Best-effort cleanup before opening a fresh socket.
            }
            client.connect(socketPath);
        }

        @Override
        public boolean isMcpEnabled() throws IOException {
            Path propsFile = configDir.resolve("escoria.properties");
            if (!Files.isRegularFile(propsFile)) {
                return false;
            }
            var properties = new Properties();
            try (var reader = Files.newBufferedReader(propsFile, StandardCharsets.UTF_8)) {
                properties.load(reader);
            } catch (IllegalArgumentException malformed) {
                throw new IOException("Malformed escoria.properties: " + malformed.getMessage(), malformed);
            }
            String raw = properties.getProperty(MCP_ENABLED_KEY);
            return raw != null && "true".equalsIgnoreCase(raw.strip());
        }

        @Override
        public boolean ping() throws IOException {
            return callIdempotent(CoreClient::ping);
        }

        @Override
        public List<OperationDTO> getOperations() throws IOException {
            return callIdempotent(CoreClient::getOperations);
        }

        @Override
        public List<FamilyDTO> getFamilies() throws IOException {
            return callIdempotent(CoreClient::getFamilies);
        }

        @Override
        public SystemResources getSystemResources() throws IOException {
            return callIdempotent(CoreClient::getSystemResources);
        }

        @Override
        public UUID run(String operationClass, Object input, String callerId) throws IOException {
            return callOnce(c -> c.run(operationClass, input, callerId));
        }

        @Override
        public RunDTO getRun(UUID id) throws IOException {
            return callIdempotent(c -> c.getRun(id));
        }

        @Override
        public List<RunSummary> getRunSummaries(boolean sessionOnly, String callerId, int limit) throws IOException {
            return callIdempotent(c -> sessionOnly ? c.getSessionRunSummaries(callerId, limit)
                : c.getRunSummaries(callerId, limit));
        }

        @Override
        public List<RunSummary> getActiveRunSummaries() throws IOException {
            return callIdempotent(CoreClient::getActiveRunSummaries);
        }

        @Override
        public boolean stopRun(UUID id) throws IOException {
            return callOnce(c -> c.stopRun(id));
        }

        @Override
        public List<RoutineSource> getRoutines() throws IOException {
            return callIdempotent(CoreClient::getRoutines);
        }

        @Override
        public void saveRoutine(RoutineSource source) throws IOException {
            callOnce(c -> {
                c.saveRoutine(source);
                return null;
            });
        }

        @Override
        public CompilationResult compileRoutine(RoutineSource source) throws IOException {
            return callOnce(c -> c.compileRoutine(source));
        }

        @Override
        public void deleteRoutine(String className) throws IOException {
            callOnce(c -> {
                c.deleteRoutine(className);
                return null;
            });
        }

        @Override
        public List<Notification> getNotifications() throws IOException {
            return callIdempotent(CoreClient::getNotifications);
        }

        @Override
        public void respondNotification(UUID id, String answer) throws IOException {
            callOnce(c -> {
                c.respondNotification(id, answer);
                return null;
            });
        }

        @Override
        public List<TriggerTypeDTO> getTriggerTypes() throws IOException {
            return callIdempotent(CoreClient::getTriggerTypes);
        }

        @Override
        public List<TriggerDTO> getTriggers() throws IOException {
            return callIdempotent(CoreClient::getTriggers);
        }

        @Override
        public TriggerDTO createTrigger(
            String triggerClass,
            String name,
            String operationClass,
            Object input,
            Object config,
            boolean enabled
        ) throws IOException {
            return callOnce(c -> c.createTrigger(triggerClass, name, operationClass, input, config, enabled));
        }

        @Override
        public TriggerDTO updateTrigger(
            UUID id,
            String name,
            String operationClass,
            Object input,
            Object config,
            boolean enabled
        ) throws IOException {
            return callOnce(c -> c.updateTrigger(id, name, operationClass, input, config, enabled));
        }

        @Override
        public TriggerDTO setTriggerEnabled(UUID id, boolean enabled) throws IOException {
            return callOnce(c -> c.setTriggerEnabled(id, enabled));
        }

        @Override
        public void deleteTrigger(UUID id) throws IOException {
            callOnce(c -> {
                c.deleteTrigger(id);
                return null;
            });
        }

        @Override
        public void declareEvent(String name, String description) throws IOException {
            callOnce(c -> {
                c.declareEvent(name, description);
                return null;
            });
        }

        @Override
        public List<DeclaredEventDTO> getDeclaredEvents() throws IOException {
            return callIdempotent(CoreClient::getDeclaredEvents);
        }

        @Override
        public List<UUID> emitEvent(String eventName, Object payload) throws IOException {
            return callOnce(c -> c.emitEvent(eventName, payload));
        }

        @Override
        public UUID fireTrigger(UUID id, Object payload) throws IOException {
            return callOnce(c -> c.fireTrigger(id, payload));
        }

        @Override
        public long stopCore() throws IOException {
            long pid = callOnce(CoreClient::stopCore);
            try {
                client.disconnect();
            } catch (IOException ignored) {
                // Core is already shutting down.
            }
            return pid;
        }

        @Override
        public String readRecentLogs(int maxLines) throws IOException {
            int limit = Math.max(1, Math.min(maxLines, MAX_LOG_LINES));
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
            try (var file = new RandomAccessFile(latest.toFile(), "r")) {
                long end = file.length();
                long position = end;
                long start = 0;
                int separators = 0;
                byte[] block = new byte[8192];
                search:
                while (position > 0) {
                    int length = (int) Math.min(position, block.length);
                    position -= length;
                    file.seek(position);
                    file.readFully(block, 0, length);
                    for (int i = length - 1; i >= 0; i--) {
                        if (block[i] == '\n' && position + i != end - 1 && ++separators == limit) {
                            start = position + i + 1;
                            break search;
                        }
                    }
                }
                file.seek(start);
                var lines = new java.util.ArrayDeque<String>(limit);
                try (var reader = new BufferedReader(Channels.newReader(file.getChannel(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        if (lines.size() == limit) lines.removeFirst();
                        lines.addLast(line);
                    }
                }
                return String.join(System.lineSeparator(), lines);
            }
        }

        @Override
        public List<String> listConfigFiles() throws IOException {
            if (!Files.isDirectory(configDir)) {
                return List.of();
            }
            Path base = configDir.toAbsolutePath().normalize();
            try (var stream = Files.walk(base)) {
                return stream
                    .filter(Files::isRegularFile)
                    .map(path -> base.relativize(path).toString().replace('\\', '/'))
                    .sorted()
                    .toList();
            }
        }

        @Override
        public String readConfigFile(String name) throws IOException {
            Path target = resolveConfigPath(name);
            if (!Files.isRegularFile(target)) {
                throw new IOException("Configuration file not found: " + name);
            }
            return Files.readString(target, StandardCharsets.UTF_8);
        }

        @Override
        public void writeConfigFile(String name, String content) throws IOException {
            Objects.requireNonNull(content, "content");
            Path target = resolveConfigPath(name);
            Path parent = target.getParent();
            Files.createDirectories(parent);
            Path temp = Files.createTempFile(parent, ".cfg-", ".tmp");
            try {
                Files.writeString(temp, content, StandardCharsets.UTF_8);
                try {
                    Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException unsupported) {
                    Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
                }
            } finally {
                Files.deleteIfExists(temp);
            }
        }

        private Path resolveConfigPath(String name) throws IOException {
            if (name == null || name.isBlank()) {
                throw new IllegalArgumentException("Configuration file name is required.");
            }
            String normalizedName = name.strip().replace('\\', '/');
            if (normalizedName.startsWith("/") || normalizedName.contains(":")) {
                throw new IllegalArgumentException("Configuration path must be relative to configuration/: " + name);
            }
            Path base = configDir.toAbsolutePath().normalize();
            Path target = base.resolve(normalizedName).normalize();
            if (!target.startsWith(base) || target.equals(base)) {
                throw new IllegalArgumentException("Configuration path escapes configuration/: " + name);
            }
            if (Files.exists(base)) {
                Path realBase = base.toRealPath();
                Path existingAncestor = target;
                while (existingAncestor != null && !Files.exists(existingAncestor)) {
                    existingAncestor = existingAncestor.getParent();
                }
                if (existingAncestor != null && !existingAncestor.toRealPath().startsWith(realBase)) {
                    throw new IllegalArgumentException("Configuration path escapes configuration/: " + name);
                }
            }
            return target;
        }

        @Override
        public synchronized void close() throws IOException {
            client.disconnect();
        }
    }
}
