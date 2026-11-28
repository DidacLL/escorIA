import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Reusable IPC client + independent core launcher/attacher for the proof.
 */
public final class ClientHelper implements Closeable {

    public static final class IncompatibleCoreException extends IOException {
        public IncompatibleCoreException(String message) {
            super(message);
        }
    }

    public static final class RemoteErrorException extends IOException {
        public final String code;

        public RemoteErrorException(String code, String message) {
            super(code + ": " + message);
            this.code = code;
        }
    }

    private final Socket socket;
    private final BufferedReader reader;
    private final BufferedWriter writer;
    private final Object writeLock = new Object();
    private final AtomicLong reqSeq = new AtomicLong(0);
    private final Map<String, CompletableFuture<Map<String, Object>>> inflight = new ConcurrentHashMap<>();
    private final List<Map<String, Object>> events = new CopyOnWriteArrayList<>();
    public final String sessionId;
    public final long corePid;

    private ClientHelper(String host, int port, int protocolVersion, String secret) throws IOException {
        this.socket = new Socket();
        this.socket.connect(new InetSocketAddress(host, port), 2000);
        this.reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
        this.writer = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
        Thread.startVirtualThread(this::readLoop);

        try {
            Map<String, Object> hello = request("hello", Map.of(
                    "protocolVersion", protocolVersion,
                    "secret", secret));
            this.sessionId = String.valueOf(hello.get("sessionId"));
            this.corePid = ((Number) hello.get("pid")).longValue();
        } catch (RemoteErrorException e) {
            close();
            if ("INCOMPATIBLE_PROTOCOL".equals(e.code)) {
                throw new IncompatibleCoreException(e.getMessage());
            }
            throw e;
        } catch (IOException e) {
            close();
            throw e;
        }
    }

    private void readLoop() {
        try {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank()) continue;
                Map<String, Object> msg = MiniJson.parseObject(line);
                String kind = String.valueOf(msg.get("kind"));
                if ("response".equals(kind)) {
                    String id = String.valueOf(msg.get("id"));
                    CompletableFuture<Map<String, Object>> f = inflight.remove(id);
                    if (f != null) {
                        f.complete(msg);
                    }
                } else if ("event".equals(kind)) {
                    events.add(msg);
                }
            }
        } catch (IOException ignored) {
        } finally {
            for (var f : inflight.values()) {
                f.completeExceptionally(new IOException("Connection closed"));
            }
            inflight.clear();
        }
    }

    public CompletableFuture<Map<String, Object>> requestAsync(String method, Map<String, Object> params) throws IOException {
        String id = "r" + reqSeq.incrementAndGet();
        CompletableFuture<Map<String, Object>> f = new CompletableFuture<>();
        inflight.put(id, f);
        Map<String, Object> req = new LinkedHashMap<>();
        req.put("kind", "request");
        req.put("id", id);
        req.put("method", method);
        req.put("params", params == null ? Map.of() : params);
        String line = MiniJson.stringify(req);
        synchronized (writeLock) {
            writer.write(line);
            writer.write('\n');
            writer.flush();
        }
        return f;
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> request(String method, Map<String, Object> params) throws IOException {
        try {
            Map<String, Object> resp = requestAsync(method, params).get(10, TimeUnit.SECONDS);
            if (Boolean.TRUE.equals(resp.get("ok"))) {
                Object res = resp.get("result");
                return res instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
            }
            Map<String, Object> err = (Map<String, Object>) resp.get("error");
            throw new RemoteErrorException(String.valueOf(err.get("code")), String.valueOf(err.get("message")));
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Request failed: " + method, e);
        }
    }

    public List<Map<String, Object>> eventsSnapshot() {
        return new ArrayList<>(events);
    }

    @Override
    public void close() throws IOException {
        socket.close();
    }

    public static ClientHelper attachOrLaunch(Path dataDir, Path classesDir, int clientProtocolVersion, boolean launchIfMissing)
            throws IOException, InterruptedException {
        Path descPath = dataDir.resolve("core.json");
        if (Files.exists(descPath)) {
            try {
                Map<String, Object> desc = MiniJson.parseObject(Files.readString(descPath, StandardCharsets.UTF_8));
                String host = String.valueOf(desc.get("host"));
                int port = ((Number) desc.get("port")).intValue();
                String secret = String.valueOf(desc.get("secret"));
                return new ClientHelper(host, port, clientProtocolVersion, secret);
            } catch (IncompatibleCoreException e) {
                // Live incompatible core: never launch another or kill it.
                throw e;
            } catch (IOException ignored) {
                // Descriptor is absent/stale or unreachable; check lock before launching.
            }
        }

        if (!launchIfMissing) {
            throw new IOException("No live core found and launchIfMissing=false");
        }

        if (!isLockFree(dataDir.resolve("core.lock"))) {
            // Lock is held; give the starting core a brief window to publish core.json.
            long deadline = System.currentTimeMillis() + 3000;
            while (System.currentTimeMillis() < deadline) {
                if (Files.exists(descPath)) {
                    try {
                        Map<String, Object> desc = MiniJson.parseObject(Files.readString(descPath, StandardCharsets.UTF_8));
                        return new ClientHelper(
                                String.valueOf(desc.get("host")),
                                ((Number) desc.get("port")).intValue(),
                                clientProtocolVersion,
                                String.valueOf(desc.get("secret")));
                    } catch (IncompatibleCoreException e) {
                        throw e;
                    } catch (IOException ignored) {
                    }
                }
                Thread.sleep(100);
            }
            throw new IOException("Core lock held but failed to attach");
        }

        launchIndependentCore(dataDir, classesDir, 1);

        long deadline = System.currentTimeMillis() + 5000;
        while (System.currentTimeMillis() < deadline) {
            if (Files.exists(descPath)) {
                try {
                    Map<String, Object> desc = MiniJson.parseObject(Files.readString(descPath, StandardCharsets.UTF_8));
                    return new ClientHelper(
                            String.valueOf(desc.get("host")),
                            ((Number) desc.get("port")).intValue(),
                            clientProtocolVersion,
                            String.valueOf(desc.get("secret")));
                } catch (IncompatibleCoreException e) {
                    throw e;
                } catch (IOException ignored) {
                }
            }
            Thread.sleep(100);
        }
        throw new IOException("Timed out waiting for launched core descriptor");
    }

    public static void launchIndependentCore(Path dataDir, Path classesDir, int protocolVersion) throws IOException {
        String javaExe = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        ProcessBuilder pb = new ProcessBuilder(
                javaExe, "-cp", classesDir.toAbsolutePath().toString(),
                "CoreProcess", "--data-dir", dataDir.toAbsolutePath().toString(),
                "--protocol-version", String.valueOf(protocolVersion));
        pb.redirectInput(ProcessBuilder.Redirect.from(new java.io.File(isWindows() ? "NUL" : "/dev/null")));
        Path logOut = dataDir.resolve("core-stdout.log");
        Files.createDirectories(dataDir);
        pb.redirectOutput(logOut.toFile());
        pb.redirectErrorStream(true);
        pb.start();
    }

    private static boolean isLockFree(Path lockPath) throws IOException {
        Files.createDirectories(lockPath.getParent());
        try (FileChannel ch = FileChannel.open(lockPath, StandardOpenOption.CREATE, StandardOpenOption.WRITE)) {
            FileLock lock = ch.tryLock();
            if (lock != null) {
                lock.release();
                return true;
            }
            return false;
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase().contains("win");
    }
}
