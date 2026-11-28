import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermissions;
import java.nio.file.attribute.UserPrincipal;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Independent resident core process for the Stage 1 core/IPC proof.
 */
public final class CoreProcess {

    public static final int MAX_LINE_BYTES = 1024 * 1024;

    private final Path dataDir;
    private final Path descriptorPath;
    private final int protocolVersion;
    private final String sessionId;
    private final String secret;
    private final CallableModel.CoreRuntime runtime;
    private final ServerSocket serverSocket;
    private final FileChannel lockChannel;
    private final FileLock fileLock;

    private final AtomicBoolean running = new AtomicBoolean(true);
    private final AtomicLong execSeq = new AtomicLong(0);
    private final AtomicLong interactionSeq = new AtomicLong(0);

    private final Map<String, ExecutionState> executions = new ConcurrentHashMap<>();
    private final Map<String, PendingInteraction> pendingInteractions = new ConcurrentHashMap<>();
    private final Set<String> resolvedInteractionIds = ConcurrentHashMap.newKeySet();
    private final List<ClientSession> attachedClients = new CopyOnWriteArrayList<>();

    public static final class ExecutionState {
        final String executionId;
        final String operationId;
        volatile String status = "RUNNING";
        volatile Object result;
        volatile String error;

        ExecutionState(String executionId, String operationId) {
            this.executionId = executionId;
            this.operationId = operationId;
        }

        Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("executionId", executionId);
            m.put("operationId", operationId);
            m.put("status", status);
            m.put("result", result);
            m.put("error", error);
            return m;
        }
    }

    public static final class PendingInteraction {
        final String interactionId;
        final String executionId;
        final String callId;
        final String prompt;
        final String answerType;
        final CompletableFuture<String> future = new CompletableFuture<>();
        final AtomicBoolean resolved = new AtomicBoolean(false);

        PendingInteraction(String interactionId, String executionId, String callId, String prompt, String answerType) {
            this.interactionId = interactionId;
            this.executionId = executionId;
            this.callId = callId;
            this.prompt = prompt;
            this.answerType = answerType;
        }

        Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("interactionId", interactionId);
            m.put("executionId", executionId);
            m.put("callId", callId);
            m.put("prompt", prompt);
            m.put("answerType", answerType);
            return m;
        }
    }

    @FunctionalInterface
    public interface OwnerBridge {
        String requestOwner(String prompt, String answerType) throws Exception;
    }

    private CoreProcess(Path dataDir, int protocolVersion) throws IOException {
        this.dataDir = dataDir;
        Files.createDirectories(dataDir);
        Path lockPath = dataDir.resolve("core.lock");
        this.lockChannel = FileChannel.open(lockPath,
                StandardOpenOption.CREATE, StandardOpenOption.WRITE);
        this.fileLock = this.lockChannel.tryLock();
        if (this.fileLock == null) {
            this.lockChannel.close();
            throw new IllegalStateException("Core lock already held at " + lockPath);
        }

        this.protocolVersion = protocolVersion;
        this.sessionId = UUID.randomUUID().toString();
        this.secret = UUID.randomUUID().toString();
        this.descriptorPath = dataDir.resolve("core.json");
        this.runtime = new CallableModel.CoreRuntime(sessionId, dataDir.resolve("observations.jsonl"));
        this.serverSocket = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());

        registerOperations();
        writeDescriptorAtomically();
    }

    private void registerOperations() {
        OwnerBridge bridge = (prompt, answerType) -> {
            CallableModel.CallFrame frame = runtime.currentFrame();
            if (frame == null) {
                throw new IllegalStateException("owner.ask must run inside an observed call");
            }
            String interactionId = "i" + interactionSeq.incrementAndGet();
            PendingInteraction pending = new PendingInteraction(
                    interactionId, frame.executionId, frame.callId, prompt, answerType);
            pendingInteractions.put(interactionId, pending);
            emitEvent("interaction.requested", pending.toMap());
            return pending.future.get();
        };

        runtime.register(new CallableModel.Operation<Object, String>(runtime, "fast-echo") {
            @Override
            protected String execute(Object input) {
                reportEffect("echoed");
                return "echo:" + input;
            }
        });

        runtime.register(new CallableModel.Operation<Object, String>(runtime, "slow-delay") {
            @Override
            protected String execute(Object input) throws Exception {
                long ms = ((Number) input).longValue();
                Thread.sleep(ms);
                reportEffect("slept " + ms + "ms");
                return "slept:" + ms;
            }
        });

        runtime.register(new CallableModel.Operation<Map<String, Object>, String>(runtime, "owner.ask") {
            @Override
            protected String execute(Map<String, Object> input) throws Exception {
                String prompt = String.valueOf(input.get("prompt"));
                String answerType = String.valueOf(input.get("answerType"));
                return bridge.requestOwner(prompt, answerType);
            }
        });

        runtime.register(new CallableModel.Routine<String, String>(runtime, "ask-and-compute") {
            @Override
            @SuppressWarnings("unchecked")
            protected String execute(String input) throws Exception {
                var askOp = operations().require("owner.ask", Map.class, String.class);
                Map<String, Object> req = new LinkedHashMap<>();
                req.put("prompt", "Enter integer multiplier for " + input);
                req.put("answerType", "integer");
                String answer = askOp.call(req);
                int n = Integer.parseInt(answer.trim());
                reportEffect("multiplied by " + n);
                return input + " * " + n + " => " + (n * 10);
            }
        });
    }

    private void writeDescriptorAtomically() throws IOException {
        Map<String, Object> desc = new LinkedHashMap<>();
        desc.put("protocolVersion", protocolVersion);
        desc.put("host", serverSocket.getInetAddress().getHostAddress());
        desc.put("port", serverSocket.getLocalPort());
        desc.put("sessionId", sessionId);
        desc.put("secret", secret);
        desc.put("pid", ProcessHandle.current().pid());

        Path tmp = dataDir.resolve("core.json.tmp." + ProcessHandle.current().pid());
        Files.writeString(tmp, MiniJson.stringify(desc) + "\n", StandardCharsets.UTF_8);
        restrictToCurrentUser(tmp);
        try {
            Files.move(tmp, descriptorPath, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(tmp, descriptorPath, StandardCopyOption.REPLACE_EXISTING);
        }
        restrictToCurrentUser(descriptorPath);
    }

    private static void restrictToCurrentUser(Path path) {
        try {
            PosixFileAttributeView posixView = Files.getFileAttributeView(path, PosixFileAttributeView.class);
            if (posixView != null) {
                Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("rw-------"));
                return;
            }
            AclFileAttributeView aclView = Files.getFileAttributeView(path, AclFileAttributeView.class);
            if (aclView != null) {
                UserPrincipal owner = Files.getOwner(path);
                AclEntry entry = AclEntry.newBuilder()
                        .setType(AclEntryType.ALLOW)
                        .setPrincipal(owner)
                        .setPermissions(EnumSet.allOf(AclEntryPermission.class))
                        .build();
                aclView.setAcl(List.of(entry));
            }
        } catch (Exception ignored) {
            // Best-effort per-user permission restriction on supported filesystems.
        }
    }

    private void emitEvent(String name, Map<String, Object> data) {
        Map<String, Object> ev = new LinkedHashMap<>();
        ev.put("kind", "event");
        ev.put("name", name);
        ev.put("data", data);
        String line = MiniJson.stringify(ev);
        for (ClientSession client : attachedClients) {
            if (client.authenticated) {
                client.sendLine(line);
            }
        }
    }

    public void run() {
        while (running.get()) {
            try {
                Socket socket = serverSocket.accept();
                ClientSession session = new ClientSession(socket);
                attachedClients.add(session);
                Thread.startVirtualThread(session::serve);
            } catch (SocketException e) {
                if (!running.get()) {
                    break;
                }
            } catch (IOException e) {
                if (!running.get()) {
                    break;
                }
            }
        }
    }

    private void shutdownCleanly() {
        if (!running.compareAndSet(true, false)) {
            return;
        }
        for (ClientSession c : attachedClients) {
            c.closeQuietly();
        }
        try {
            serverSocket.close();
        } catch (IOException ignored) {
        }
        try {
            Files.deleteIfExists(descriptorPath);
        } catch (IOException ignored) {
        }
        runtime.closeLog();
        try {
            if (fileLock.isValid()) {
                fileLock.release();
            }
            lockChannel.close();
        } catch (IOException ignored) {
        }
    }

    private final class ClientSession {
        private final Socket socket;
        private final BufferedReader reader;
        private final BufferedWriter writer;
        private final Object writeLock = new Object();
        volatile boolean authenticated = false;

        ClientSession(Socket socket) throws IOException {
            this.socket = socket;
            this.reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            this.writer = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
        }

        void sendLine(String jsonLine) {
            synchronized (writeLock) {
                try {
                    writer.write(jsonLine);
                    writer.write('\n');
                    writer.flush();
                } catch (IOException ignored) {
                    // Disconnected client must not cancel core work.
                }
            }
        }

        void sendOk(Object id, Object result) {
            Map<String, Object> resp = new LinkedHashMap<>();
            resp.put("kind", "response");
            resp.put("id", id);
            resp.put("ok", true);
            resp.put("result", result);
            sendLine(MiniJson.stringify(resp));
        }

        void sendError(Object id, String code, String message) {
            Map<String, Object> err = new LinkedHashMap<>();
            err.put("code", code);
            err.put("message", message);
            Map<String, Object> resp = new LinkedHashMap<>();
            resp.put("kind", "response");
            resp.put("id", id);
            resp.put("ok", false);
            resp.put("error", err);
            sendLine(MiniJson.stringify(resp));
        }

        void closeQuietly() {
            try {
                socket.close();
            } catch (IOException ignored) {
            }
        }

        void serve() {
            try {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (line.getBytes(StandardCharsets.UTF_8).length > MAX_LINE_BYTES) {
                        sendError(null, "PAYLOAD_TOO_LARGE", "Line exceeds 1 MiB limit");
                        continue;
                    }
                    if (line.isBlank()) {
                        continue;
                    }
                    final Map<String, Object> msg;
                    try {
                        msg = MiniJson.parseObject(line);
                    } catch (Exception e) {
                        sendError(null, "MALFORMED_JSON", e.getMessage());
                        continue;
                    }
                    if (!"request".equals(msg.get("kind")) || !msg.containsKey("id") || !(msg.get("method") instanceof String method)) {
                        sendError(msg.get("id"), "INVALID_ENVELOPE", "Expected request with id and method");
                        continue;
                    }
                    Object reqId = msg.get("id");
                    @SuppressWarnings("unchecked")
                    Map<String, Object> params = msg.get("params") instanceof Map<?, ?> m
                            ? (Map<String, Object>) m
                            : Map.of();
                    Thread.startVirtualThread(() -> handleRequest(reqId, method, params));
                }
            } catch (IOException ignored) {
            } finally {
                attachedClients.remove(this);
                closeQuietly();
            }
        }

        private void handleRequest(Object reqId, String method, Map<String, Object> params) {
            if ("hello".equals(method)) {
                Object verObj = params.get("protocolVersion");
                int clientVer = verObj instanceof Number n ? n.intValue() : -1;
                if (clientVer != protocolVersion) {
                    sendError(reqId, "INCOMPATIBLE_PROTOCOL",
                            "Core protocolVersion=" + protocolVersion + ", client=" + clientVer);
                    closeQuietly();
                    return;
                }
                if (!secret.equals(params.get("secret"))) {
                    sendError(reqId, "UNAUTHORIZED", "Invalid session secret");
                    closeQuietly();
                    return;
                }
                authenticated = true;
                Map<String, Object> res = new LinkedHashMap<>();
                res.put("sessionId", sessionId);
                res.put("protocolVersion", protocolVersion);
                res.put("pid", ProcessHandle.current().pid());
                sendOk(reqId, res);
                return;
            }

            if (!authenticated) {
                sendError(reqId, "UNAUTHENTICATED", "Send hello first");
                return;
            }

            switch (method) {
                case "proof.delay" -> {
                    long delayMs = params.get("delayMs") instanceof Number n ? n.longValue() : 0L;
                    String tag = String.valueOf(params.get("tag"));
                    if (delayMs > 0) {
                        try {
                            Thread.sleep(delayMs);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        }
                    }
                    sendOk(reqId, Map.of("tag", tag));
                }
                case "operation.invoke" -> handleInvoke(reqId, params);
                case "execution.list" -> {
                    List<Map<String, Object>> list = executions.values().stream()
                            .map(ExecutionState::toMap)
                            .toList();
                    sendOk(reqId, Map.of("executions", list));
                }
                case "execution.inspect" -> {
                    String execId = String.valueOf(params.get("executionId"));
                    ExecutionState st = executions.get(execId);
                    if (st == null) {
                        sendError(reqId, "NOT_FOUND", "Unknown executionId: " + execId);
                        return;
                    }
                    List<Map<String, Object>> obs = runtime.observations(execId).stream()
                            .map(CallableModel.CallObservation::toMap)
                            .toList();
                    Map<String, Object> res = new LinkedHashMap<>();
                    res.put("execution", st.toMap());
                    res.put("observations", obs);
                    sendOk(reqId, res);
                }
                case "interaction.pending" -> {
                    List<Map<String, Object>> list = pendingInteractions.values().stream()
                            .filter(p -> !p.resolved.get())
                            .map(PendingInteraction::toMap)
                            .toList();
                    sendOk(reqId, Map.of("interactions", list));
                }
                case "interaction.reply" -> handleInteractionReply(reqId, params);
                case "core.shutdown" -> {
                    sendOk(reqId, Map.of("shuttingDown", true, "sessionId", sessionId));
                    Thread.startVirtualThread(CoreProcess.this::shutdownCleanly);
                }
                default -> sendError(reqId, "UNKNOWN_METHOD", "Unsupported method: " + method);
            }
        }

        private void handleInvoke(Object reqId, Map<String, Object> params) {
            if (!(params.get("operationId") instanceof String opId)) {
                sendError(reqId, "INVALID_PARAMS", "Missing operationId");
                return;
            }
            CallableModel.Operation<?, ?> op = runtime.getOperation(opId);
            if (op == null) {
                sendError(reqId, "UNKNOWN_OPERATION", "Unknown operationId: " + opId);
                return;
            }
            Object rawInput = null;
            if (params.get("arguments") instanceof Map<?, ?> args) {
                rawInput = args.get("input");
            }
            if ("slow-delay".equals(opId) && !(rawInput instanceof Number)) {
                sendError(reqId, "INVALID_INPUT", "slow-delay requires numeric input");
                return;
            }

            String executionId = "e" + execSeq.incrementAndGet();
            ExecutionState state = new ExecutionState(executionId, opId);
            executions.put(executionId, state);
            sendOk(reqId, Map.of("executionId", executionId));

            final Object typedInput = rawInput;
            Thread.startVirtualThread(() -> {
                runtime.bindExecution(executionId);
                try {
                    @SuppressWarnings("unchecked")
                    CallableModel.Operation<Object, Object> castOp = (CallableModel.Operation<Object, Object>) op;
                    Object result = castOp.call(typedInput);
                    state.result = result;
                    state.status = "COMPLETED";
                } catch (Throwable t) {
                    state.error = t.getClass().getName() + ": " + t.getMessage();
                    state.status = "FAILED";
                } finally {
                    runtime.clearExecution();
                    emitEvent("execution.changed", state.toMap());
                }
            });
        }

        private void handleInteractionReply(Object reqId, Map<String, Object> params) {
            if (!(params.get("interactionId") instanceof String interactionId)) {
                sendError(reqId, "INVALID_PARAMS", "Missing interactionId");
                return;
            }
            PendingInteraction pending = pendingInteractions.get(interactionId);
            if (pending == null) {
                if (resolvedInteractionIds.contains(interactionId)) {
                    sendError(reqId, "ALREADY_RESOLVED", "Interaction already resolved: " + interactionId);
                } else {
                    sendError(reqId, "NOT_FOUND", "Unknown interactionId: " + interactionId);
                }
                return;
            }
            Object rawAnswer = params.get("answer");
            String answerStr = rawAnswer == null ? "" : String.valueOf(rawAnswer);
            if ("integer".equals(pending.answerType)) {
                try {
                    Integer.parseInt(answerStr.trim());
                } catch (NumberFormatException e) {
                    sendError(reqId, "INVALID_ANSWER", "Expected integer answer, got: " + answerStr);
                    return;
                }
            } else if (answerStr.isBlank()) {
                sendError(reqId, "INVALID_ANSWER", "Answer must be non-empty");
                return;
            }

            if (!pending.resolved.compareAndSet(false, true)) {
                sendError(reqId, "ALREADY_RESOLVED", "Interaction already resolved: " + interactionId);
                return;
            }
            pendingInteractions.remove(interactionId);
            resolvedInteractionIds.add(interactionId);
            pending.future.complete(answerStr.trim());
            sendOk(reqId, Map.of("accepted", true, "interactionId", interactionId));
        }
    }

    public static void main(String[] args) throws Exception {
        Path dataDir = null;
        int protocolVersion = 1;
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--data-dir" -> dataDir = Path.of(args[++i]);
                case "--protocol-version" -> protocolVersion = Integer.parseInt(args[++i]);
                default -> throw new IllegalArgumentException("Unknown arg: " + args[i]);
            }
        }
        if (dataDir == null) {
            throw new IllegalArgumentException("--data-dir is required");
        }
        CoreProcess core;
        try {
            core = new CoreProcess(dataDir, protocolVersion);
        } catch (IllegalStateException e) {
            System.err.println(e.getMessage());
            System.exit(2);
            return;
        }
        System.out.println("CORE_READY sessionId=" + core.sessionId
                + " pid=" + ProcessHandle.current().pid()
                + " port=" + core.serverSocket.getLocalPort());
        System.out.flush();
        core.run();
    }
}
