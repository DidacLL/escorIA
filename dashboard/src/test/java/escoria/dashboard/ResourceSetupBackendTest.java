package escoria.dashboard;

import com.sun.net.httpserver.HttpServer;
import escoria.protocol.SystemResources;
import escoria.dashboard.ResourceSetupBackend.Action;
import escoria.dashboard.ResourceSetupBackend.Capability;
import escoria.dashboard.ResourceSetupBackend.Selection;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.json.JsonMapper;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class ResourceSetupBackendTest {
    private static final long GIB = 1024L * 1024 * 1024;
    private static final byte[] MODEL = {1, 2, 3, 4};
    private static final byte[] TOKENIZER = "{\"model\":{}}".getBytes(StandardCharsets.UTF_8);

    @TempDir Path root;

    @Test
    void openingSetupCreatesEditableCatalogWithoutDownloadingAndAdaptsToResources() throws Exception {
        var backend = new ResourceSetupBackend(root);
        var modest = snapshot(1_500 * 1024L * 1024);
        var low = backend.options(modest);
        assertEquals(5, low.size());
        assertTrue(low.stream().allMatch(option -> !option.recommendations().isEmpty()));
        assertTrue(low.stream().noneMatch(ResourceSetupBackend.CapabilityOptions::configured));
        assertTrue(Files.isRegularFile(root.resolve("configuration").resolve(ResourceSetupBackend.CATALOG_FILE)));
        assertFalse(Files.exists(root.resolve("resources")));
        assertFalse(Files.exists(settings()));

        var high = backend.options(snapshot(8 * GIB));
        assertEquals("minilm-l6-fp32", high.stream()
            .filter(option -> option.capability() == Capability.EMBEDDING).findFirst().orElseThrow().suggestedId());
        if (System.getProperty("os.arch").equalsIgnoreCase("amd64")
                || System.getProperty("os.arch").equalsIgnoreCase("x86_64")) {
            assertEquals("minilm-l6-int8", low.stream().filter(option -> option.capability() == Capability.EMBEDDING)
                .findFirst().orElseThrow().suggestedId());
        }
    }

    @Test
    void localResourcesAreExplicitAndPreserveUnrelatedSettings() throws Exception {
        var backend = new ResourceSetupBackend(root);
        ownerSettings("onnx.provider=CPU\nowner.note=keep\n");
        Path local = root.resolve("my resources");
        Files.createDirectories(local);
        Files.write(local.resolve("model.onnx"), MODEL);
        Files.write(local.resolve("tokenizer.json"), TOKENIZER);
        var selection = new Selection(Capability.EMBEDDING, Action.USE_LOCAL, null, Map.of(
            "embedding.onnx.model", Path.of("my resources/model.onnx"),
            "embedding.onnx.tokenizer", Path.of("my resources/tokenizer.json")));

        var outcome = backend.provision(List.of(selection), progress -> {}, () -> false).getFirst();
        assertTrue(outcome.success(), outcome.message());
        var values = ConfigFileStore.readProperties(settings());
        assertEquals(local.resolve("model.onnx"), Path.of(values.get("embedding.onnx.model")));
        assertEquals(local.resolve("tokenizer.json"), Path.of(values.get("embedding.onnx.tokenizer")));
        assertEquals("CPU", values.get("onnx.provider"));
        assertEquals("keep", values.get("owner.note"));
        assertFalse(Files.exists(root.resolve("resources")));
        assertTrue(backend.options(null).stream().filter(option -> option.capability() == Capability.EMBEDDING)
            .findFirst().orElseThrow().configured());
    }

    @Test
    void independentDownloadFailureDoesNotClobberSettingsAndVerifiedFilesAreReused() throws Exception {
        var server = fixtureServer();
        var count = new AtomicInteger();
        try {
            serve(server, "/model", MODEL, count);
            serve(server, "/tokenizer", TOKENIZER, count);
            serve(server, "/bad", MODEL, count);
            ownerSettings("owner.note=keep\nnli.onnx.model=original-nli\n");
            var good = recommendation(Capability.EMBEDDING, "good", List.of(
                file(server, "/model", "model.onnx", MODEL, false, false),
                file(server, "/tokenizer", "tokenizer.json", TOKENIZER, false, false)),
                modelSettings("embedding"));
            var bad = recommendation(Capability.NLI, "bad", List.of(
                file(server, "/bad", "model.onnx", MODEL, false, true),
                file(server, "/tokenizer", "tokenizer.json", TOKENIZER, false, false)),
                Map.of("nli.onnx.model", "model.onnx", "nli.onnx.tokenizer", "tokenizer.json",
                    "nli.onnx.labels", "contradiction,entailment,neutral"));
            writeCatalog(List.of(good, bad));
            var backend = new ResourceSetupBackend(root);
            backend.options(null);

            Path tessdata = Files.createDirectories(root.resolve("my-ocr"));
            Files.write(tessdata.resolve("spa.traineddata"), MODEL);
            var results = backend.provision(List.of(download(Capability.NLI, "bad"),
                download(Capability.EMBEDDING, "good"),
                new Selection(Capability.OCR, Action.USE_LOCAL, null,
                    Map.of("tesseract.tessdata", tessdata))), progress -> {}, () -> false);
            assertFalse(results.get(0).success());
            assertTrue(results.get(0).message().contains("SHA-256"), results.get(0).message());
            assertTrue(results.get(1).success(), results.get(1).message());
            assertTrue(results.get(2).success(), results.get(2).message());
            var values = ConfigFileStore.readProperties(settings());
            assertEquals("original-nli", values.get("nli.onnx.model"));
            assertEquals("keep", values.get("owner.note"));
            assertEquals("spa", values.get("tesseract.language"));
            Path model = root.resolve(values.get("embedding.onnx.model"));
            assertTrue(model.startsWith(root.resolve("resources")));
            assertArrayEquals(MODEL, Files.readAllBytes(model));
            assertArrayEquals(TOKENIZER, Files.readAllBytes(root.resolve(values.get("embedding.onnx.tokenizer"))));

            int requests = count.get();
            assertTrue(backend.provision(List.of(download(Capability.EMBEDDING, "good")),
                progress -> {}, () -> false).getFirst().success());
            assertEquals(requests, count.get(), "A complete verified resource should be reused locally");
            assertNoStagingDirectories();
        } finally {
            server.stop(0);
        }
    }

    @Test
    void cancellationStopsAnInFlightDownloadAndLeavesNoActivePartialResource() throws Exception {
        var server = fixtureServer();
        var sent = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var cancelled = new AtomicBoolean();
        try {
            server.createContext("/slow", exchange -> {
                try (exchange) {
                    exchange.sendResponseHeaders(200, 0);
                    exchange.getResponseBody().write(MODEL);
                    exchange.getResponseBody().flush();
                    sent.countDown();
                    release.await(10, TimeUnit.SECONDS);
                } catch (IOException ignored) {
                    // Client cancellation closes the exchange.
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
            });
            serve(server, "/tokenizer", TOKENIZER, new AtomicInteger());
            ownerSettings("embedding.onnx.model=original\n");
            writeCatalog(List.of(recommendation(Capability.EMBEDDING, "slow", List.of(
                file(server, "/slow", "model.onnx", MODEL, false, false),
                file(server, "/tokenizer", "tokenizer.json", TOKENIZER, false, false)),
                modelSettings("embedding"))));
            var backend = new ResourceSetupBackend(root);
            backend.options(null);
            var future = CompletableFuture.supplyAsync(() -> backend.provision(
                List.of(download(Capability.EMBEDDING, "slow")), progress -> {}, cancelled::get));
            assertTrue(sent.await(5, TimeUnit.SECONDS));
            cancelled.set(true);
            var outcome = future.get(10, TimeUnit.SECONDS).getFirst();
            assertFalse(outcome.success());
            assertEquals("Cancelled.", outcome.message());
            assertEquals("original", ConfigFileStore.readProperties(settings()).get("embedding.onnx.model"));
            assertNoStagingDirectories();
        } finally {
            release.countDown();
            server.stop(0);
        }
    }

    @Test
    void ownerChangeDuringDownloadIsPreservedBeforeActivation() throws Exception {
        var server = fixtureServer();
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        try {
            server.createContext("/model", exchange -> {
                try (exchange) {
                    entered.countDown();
                    release.await(10, TimeUnit.SECONDS);
                    exchange.sendResponseHeaders(200, MODEL.length);
                    exchange.getResponseBody().write(MODEL);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
            });
            serve(server, "/tokenizer", TOKENIZER, new AtomicInteger());
            ownerSettings("embedding.onnx.model=original\nowner.note=keep\n");
            writeCatalog(List.of(recommendation(Capability.EMBEDDING, "model", List.of(
                file(server, "/model", "model.onnx", MODEL, false, false),
                file(server, "/tokenizer", "tokenizer.json", TOKENIZER, false, false)),
                modelSettings("embedding"))));
            var backend = new ResourceSetupBackend(root);
            backend.options(null);
            var pending = CompletableFuture.supplyAsync(() -> backend.provision(
                List.of(download(Capability.EMBEDDING, "model")), progress -> {}, () -> false));
            assertTrue(entered.await(5, TimeUnit.SECONDS));
            ConfigFileStore.writePropertyEntries(settings(), List.of(new ConfigFileStore.PropertyEntry(
                "embedding.onnx.model", "new-owner-choice", "", "", true)), "owner edit");
            release.countDown();

            var outcome = pending.get(10, TimeUnit.SECONDS).getFirst();
            assertFalse(outcome.success());
            assertTrue(outcome.message().contains("Setting changed while setup was running"), outcome.message());
            var active = ConfigFileStore.readProperties(settings());
            assertEquals("new-owner-choice", active.get("embedding.onnx.model"));
            assertEquals("keep", active.get("owner.note"));
            try (var files = Files.walk(root.resolve("resources"))) {
                assertTrue(files.anyMatch(path -> path.getFileName().toString().equals("model.onnx")));
            }
            assertNoStagingDirectories();
        } finally {
            release.countDown();
            server.stop(0);
        }
    }

    @Test
    void completeZipIsActivatedAndArchiveTraversalCannotReplaceExistingResource() throws Exception {
        var server = fixtureServer();
        try {
            byte[] valid = zip(Map.of("fixture/am/final.mdl", MODEL, "fixture/conf/model.conf", MODEL,
                "fixture/graph/HCLr.fst", MODEL));
            byte[] escaping = zip(Map.of("../escape.txt", MODEL));
            serve(server, "/valid.zip", valid, new AtomicInteger());
            serve(server, "/escape.zip", escaping, new AtomicInteger());
            writeCatalog(List.of(
                recommendation(Capability.SPEECH, "valid", List.of(
                    file(server, "/valid.zip", ".", valid, true, false)), Map.of("vosk.model", "fixture")),
                recommendation(Capability.SPEECH, "escape", List.of(
                    file(server, "/escape.zip", ".", escaping, true, false)), Map.of("vosk.model", "fixture"))));
            var backend = new ResourceSetupBackend(root);
            var outcome = backend.provision(List.of(download(Capability.SPEECH, "valid")),
                progress -> {}, () -> false).getFirst();
            assertTrue(outcome.success(), outcome.message());
            String saved = ConfigFileStore.readProperties(settings()).get("vosk.model");
            assertArrayEquals(MODEL, Files.readAllBytes(root.resolve(saved).resolve("am/final.mdl")));
            var invalid = backend.provision(List.of(download(Capability.SPEECH, "escape")),
                progress -> {}, () -> false).getFirst();
            assertFalse(invalid.success());
            assertEquals(saved, ConfigFileStore.readProperties(settings()).get("vosk.model"));
            assertFalse(Files.exists(root.resolve("resources/speech/escape.txt")));
            assertNoStagingDirectories();
        } finally {
            server.stop(0);
        }
    }

    private Path settings() { return root.resolve("configuration/escoria.properties"); }

    private void ownerSettings(String content) throws IOException {
        Files.createDirectories(settings().getParent());
        Files.writeString(settings(), content);
    }

    private SystemResources snapshot(long memory) {
        return new SystemResources(new SystemResources.Installed(8, memory),
            new SystemResources.Available(0.1, memory, new SystemResources.Disk(root.toString(), 20 * GIB)), List.of());
    }

    private static HttpServer fixtureServer() throws IOException {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.start();
        return server;
    }

    private static void serve(HttpServer server, String path, byte[] bytes, AtomicInteger count) {
        server.createContext(path, exchange -> {
            try (exchange) {
                count.incrementAndGet();
                exchange.sendResponseHeaders(200, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
    }

    private static Map<String, Object> file(HttpServer server, String url, String path, byte[] content,
                                            boolean archive, boolean invalidHash) throws Exception {
        String sha256 = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        return Map.of("url", "http://127.0.0.1:" + server.getAddress().getPort() + url,
            "path", path, "size", content.length, "sha256", invalidHash ? "0".repeat(64) : sha256,
            "archive", archive);
    }

    private static Map<String, Object> recommendation(Capability capability, String id,
            List<Map<String, Object>> files, Map<String, String> settings) {
        var entry = new LinkedHashMap<String, Object>();
        long size = files.stream().mapToLong(file -> ((Number) file.get("size")).longValue()).sum();
        entry.put("capability", capability.name());
        entry.put("id", id);
        entry.put("title", id);
        entry.put("description", "Local test fixture");
        entry.put("sourceUrl", "https://example.invalid");
        entry.put("license", "Test fixture");
        entry.put("downloadBytes", size);
        entry.put("diskBytes", size);
        entry.put("minimumMemoryBytes", 0);
        entry.put("priority", 10);
        entry.put("files", files);
        entry.put("settings", settings);
        return entry;
    }

    private static Map<String, String> modelSettings(String prefix) {
        return Map.of(prefix + ".onnx.model", "model.onnx",
            prefix + ".onnx.tokenizer", "tokenizer.json");
    }

    private void writeCatalog(List<Map<String, Object>> recommendations) throws IOException {
        Path file = root.resolve("configuration").resolve(ResourceSetupBackend.CATALOG_FILE);
        Files.createDirectories(file.getParent());
        Files.writeString(file, JsonMapper.builder().build().writeValueAsString(Map.of("recommendations", recommendations)));
    }

    private static Selection download(Capability capability, String id) {
        return new Selection(capability, Action.DOWNLOAD, id, Map.of());
    }

    private static byte[] zip(Map<String, byte[]> contents) throws IOException {
        var output = new ByteArrayOutputStream();
        try (var archive = new ZipOutputStream(output)) {
            for (var entry : contents.entrySet()) {
                archive.putNextEntry(new ZipEntry(entry.getKey()));
                archive.write(entry.getValue());
                archive.closeEntry();
            }
        }
        return output.toByteArray();
    }

    private void assertNoStagingDirectories() throws IOException {
        Path directory = root.resolve("resources");
        if (Files.isDirectory(directory)) {
            try (var paths = Files.walk(directory)) {
                assertTrue(paths.noneMatch(path -> path.getFileName().toString().startsWith(".setup-")));
            }
        }
    }
}
