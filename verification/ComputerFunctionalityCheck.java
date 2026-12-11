import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpServer;
import escoria.dashboard.CoreClient;

import javax.imageio.ImageIO;
import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;

import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import java.awt.Color;
import java.awt.GraphicsEnvironment;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.FileSystemException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CountDownLatch;

import static java.util.concurrent.TimeUnit.SECONDS;

/** Exercises Plan J through the production client, core, dispatcher, and saved call inspection. */
class ComputerFunctionalityCheck {
    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;
    private static final String JAVA = ProcessHandle.current().info().command().orElseThrow();
    private static final int TIMEOUT = 40;

    private final String coreClasspath;
    private final Path data;
    private Process core;

    private ComputerFunctionalityCheck(String coreClasspath, Path data) {
        this.coreClasspath = coreClasspath;
        this.data = data;
    }

    public static void main(String[] args) throws Exception {
        Path data = Files.createTempDirectory("escoria-computer-check-");
        try {
            var check = new ComputerFunctionalityCheck(args[0], data);
            try {
                if (List.of(args).contains("--clipboard-only")) {
                    check.verifyClipboard();
                } else {
                    Path resources = args.length >= 3 && !args[1].startsWith("--")
                            ? Path.of(args[1]).toAbsolutePath() : null;
                    Path vosk = resources == null ? null : Path.of(args[2]).toAbsolutePath();
                    boolean desktop = List.of(args).contains("--desktop");
                    check.verify(resources, vosk, desktop, List.of(args).contains("--dispatch"));
                    if (desktop) check.verifyClipboard();
                }
            } finally {
                if (check.core != null && check.core.isAlive()) check.core.destroyForcibly().waitFor(TIMEOUT, SECONDS);
            }
        } finally {
            try (var paths = Files.walk(data)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
            }
        }
        System.out.println("Plan J verification passed.");
    }

    private void verify(Path resources, Path vosk, boolean desktop, boolean dispatch) throws Exception {
        Path fixture = data.resolve("café.txt");
        Path moved = data.resolve("renamed.txt");
        Path programs = compileFixture();
        Path launchMarker = data.resolve("configured-launch.txt");
        var applications = JSON.arrayNode();
        var configured = applications.addObject().put("id", "sample").put("name", "Café utility")
                .put("executable", JAVA).put("workingDirectory", data.toString());
        configured.putArray("arguments").add("-cp").add(programs.toString()).add("ProgramFixture")
                .add("marker").add(launchMarker.toString()).add("espai à");
        applications.addObject().put("id", "broken").put("name", "Invalid").put("executable", "relative.exe");
        Files.writeString(data.resolve("computer-applications.json"), applications.toString());

        if (resources != null) configureRecognition(resources, vosk);
        start();
        String routine;
        String ownerRoutine;
        String ocrRoutine = null;
        String speechRoutine = null;
        Path pdf = data.resolve("scanned page.pdf");
        try (var client = attach()) {
            var list = request(client, "operation.list", JSON.objectNode()).path("operations");
            require(list.isArray(), "Missing operation metadata");
            for (var operation : list) {
                if (operation.path("operationId").asText().startsWith("recognition.")) {
                    require(operation.path("available").asBoolean() == (resources != null),
                            "Incorrect availability for " + operation);
                }
            }
            require(success(client, "computer.processes.list", JSON.objectNode()).path("processes").isArray(),
                    "Process observation was not returned");
            var system = JSON.objectNode().put("includeScreens", true);
            system.putArray("volumes").add(data.toString()).add(data.resolve("missing-volume-file").toString());
            var observation = success(client, "computer.system.observe", system);
            require(observation.path("availableProcessors").asInt() > 0
                    && observation.path("volumes").get(0).path("totalBytes").asLong() > 0
                    && observation.path("volumes").get(1).path("problem").isTextual(),
                    "System observation lost actual or unavailable values: " + observation);
            if (GraphicsEnvironment.isHeadless()) {
                require(observation.path("screenProblem").isTextual(), "Headless screen request lost its failure");
            }

            var write = path("path", fixture).put("collision", "FAIL_IF_EXISTS").put("charset", "UTF-16LE")
                    .put("text", "Bona tarda\r\nSegona línia");
            var written = invoke(client, "files.write-text", write);
            require(returned(written).asText().equals(fixture.toString())
                    && !written.path("calls").get(0).path("effects").isEmpty(), "Write lost path or effects");
            failure(client, "files.write-text", write);
            var part = success(client, "documents.text",
                    path("path", fixture).put("format", "PLAIN_TEXT").put("charset", "UTF-16LE")).path("parts").get(0);
            require(part.path("source").path("path").asText().equals(fixture.toString())
                    && part.path("source").path("pageNumber").isNull()
                    && part.path("text").asText().equals(write.path("text").asText()),
                    "Plain document text or identity changed: " + part);
            require(success(client, "files.read-bytes", JSON.textNode(fixture.toString())).asText()
                    .equals(Base64.getEncoder().encodeToString(Files.readAllBytes(fixture))), "Incorrect byte result");
            failure(client, "files.copy", path("source", fixture).put("destination", fixture.toString())
                    .put("collision", "REPLACE"));
            verifyLargeBytes(client);
            verifyReadablePdf(client);
            verifyFileEntries(client, fixture);
            success(client, "files.move", path("source", fixture).put("destination", moved.toString())
                    .put("collision", "FAIL_IF_EXISTS"));
            require(Files.notExists(fixture) && Files.exists(moved), "Move did not move the actual file");
            require(success(client, "files.discover", path("root", data).put("maxDepth", 1).put("maxEntries", 1))
                    .path("limitReached").asBoolean(), "Discovery did not stop at the cap");

            var catalogue = success(client, "computer.apps.discover", JSON.objectNode());
            var sample = JSON.objectNode().put("kind", "configured-executable").put("identity", "sample");
            boolean found = false;
            for (var entry : catalogue.path("entries")) {
                if (entry.path("ref").equals(sample)) found = entry.path("displayName").asText().equals("Café utility");
            }
            require(found && !catalogue.path("incompleteSources").isEmpty(), "Catalogue lost valid or invalid entry");
            if (desktop) {
                verifyShellLaunch(client, catalogue, "{1AC14E77-02E7-4E5D-B744-2EB1AE5198B7}\\charmap.exe", "charmap");
                verifyShellLaunch(client, catalogue, "Microsoft.WindowsCalculator_8wekyb3d8bbwe!App", "CalculatorApp");
                verifyScreens(client, observation.path("screens"));
            }
            if (dispatch) verifyDispatch(client);
            require(success(client, "computer.apps.launch", sample).path("startedPid").asLong() > 0,
                    "Configured launch did not return an observed PID");
            long deadline = deadline();
            while (Files.notExists(launchMarker) && System.nanoTime() < deadline) Thread.sleep(25);
            require(Files.readString(launchMarker).equals("espai à"), "Configured application did not receive argv");
            failure(client, "computer.apps.launch", sample.deepCopy().put("identity", "missing"));

            var result = success(client, "computer.program.run", program(programs, "io", 10_000)
                    .put("stdin", "à".repeat(75_000)));
            require(result.path("exitCode").asInt() == 7 && result.path("completion").asText().equals("EXITED")
                    && result.path("stdout").path("text").asText().startsWith("a b||ñ|150000:")
                    && result.path("stdout").path("complete").asBoolean()
                    && result.path("stderr").path("text").asText().length() == 131_072
                    && result.path("stderr").path("complete").asBoolean(), "Program I/O or argv changed");
            var malformed = success(client, "computer.program.run", program(programs, "encoding", 10_000));
            require(malformed.path("stdout").path("decodingReplacement").asBoolean(), "Invalid UTF-8 was unreported");
            var timeout = success(client, "computer.program.run", program(programs, "sleep", 800));
            require(timeout.path("completion").asText().equals("TIMED_OUT")
                    && !timeout.path("processAliveAtReturn").asBoolean(), "Timed out child still alive: " + timeout);
            long started = System.nanoTime();
            var inherited = success(client, "computer.program.run", program(programs, "descendant", 2_500));
            require(inherited.path("completion").asText().equals("EXITED")
                    && System.nanoTime() - started < SECONDS.toNanos(5),
                    "A descendant holding an inherited pipe delayed return: " + inherited);
            failure(client, "computer.program.run", program(programs, "io", 10_000)
                    .put("charset", "US-ASCII").put("stdin", "à"));

            var image = new BufferedImage(9, 7, BufferedImage.TYPE_INT_RGB);
            image.setRGB(5, 3, Color.MAGENTA.getRGB());
            Path png = data.resolve("image.data");
            ImageIO.write(image, "PNG", png.toFile());
            var savedRaster = success(client, "computer.image.read", JSON.textNode(png.toString()));
            var observed = ImageIO.read(Path.of(savedRaster.path("imagePath").asText()).toFile());
            require(observed.getWidth() == 9 && observed.getHeight() == 7
                    && observed.getRGB(5, 3) == Color.MAGENTA.getRGB(), "Image path or actual raster changed");
            failure(client, "computer.image.read", JSON.textNode(moved.toString()));

            routine = save(client, "Copy acquired document text", "java.nio.file.Path", "java.lang.String", """
                    var file = operations().require("files.properties", Path.class, FileInfo.class).call(input);
                    var parts = operations().require("documents.text", DocumentTextInput.class, DocumentTextResult.class)
                        .call(new DocumentTextInput(file.path(), DocumentFormat.PLAIN_TEXT, "UTF-16LE")).parts();
                    var output = input.resolveSibling("export.txt");
                    operations().require("files.write-text", WriteTextInput.class, Path.class)
                        .call(new WriteTextInput(output, parts.getFirst().text(), "UTF-8", Collision.FAIL_IF_EXISTS));
                    return operations().require("files.read-text", ReadTextInput.class, String.class)
                        .call(new ReadTextInput(output, "UTF-8"));
                    """);
            ownerRoutine = save(client, "Launch a configured application selected by the owner",
                    "escoria.callable.NoInput", "escoria.callable.computer.LaunchReceipt", """
                    var catalog = operations().require("computer.apps.discover", NoInput.class, ApplicationCatalog.class)
                        .call(input);
                    var entries = catalog.entries().stream().filter(entry -> entry.ref().kind()
                        .equals("configured-executable")).toList();
                    var choice = operations().require("owner.choose", OwnerChoiceRequest.class, OwnerChoice.class)
                        .call(new OwnerChoiceRequest("Which configured application?",
                            entries.stream().map(ApplicationEntry::displayName).toList()));
                    return operations().require("computer.apps.launch", ApplicationRef.class, LaunchReceipt.class)
                        .call(entries.get(choice.selectedIndex().orElseThrow()).ref());
                    """);
            if (resources != null) {
                createImagePdf(pdf, resources.resolve("en.png"));
                verifyRecognition(client, resources, pdf);
                ocrRoutine = save(client, "Read printed text from a scanned PDF", "java.nio.file.Path",
                        "java.lang.String", """
                        var page = operations().require("documents.render-pdf-page", RenderPdfPageInput.class, PageImage.class)
                            .call(new RenderPdfPageInput(input, 1, 120));
                        if (!page.source().path().equals(input)) throw new IllegalStateException("Source path changed");
                        return operations().preferred(RecognizeImageText.class)
                            .call(new OcrInput(page.image(), java.util.List.of("en"), OcrLayout.SINGLE_BLOCK)).text();
                        """);
                speechRoutine = save(client, "Retain the transcript of a recording", "java.nio.file.Path",
                        "java.nio.file.Path", """
                        var speech = operations().preferred(TranscribeSpeech.class).call(new TranscribeInput(input, "en"));
                        return operations().require("files.write-text", WriteTextInput.class, Path.class)
                            .call(new WriteTextInput(input.getParent().resolve("retained-speech.txt"), speech.text(),
                                "UTF-8", Collision.REPLACE));
                        """);
            }
            stop(client);
        }

        start();
        if (resources != null) verifyDetachedRecognition(resources);
        try (var client = attach()) {
            var inspection = invoke(client, routine, JSON.textNode(moved.toString()));
            require(returned(inspection).asText().equals("Bona tarda\r\nSegona línia")
                    && inspection.path("calls").size() == 5, "Nested calls or results missing: " + inspection);
            require(Files.readString(data.resolve("export.txt"), StandardCharsets.UTF_8)
                    .equals("Bona tarda\r\nSegona línia"), "Routine did not leave actual UTF-8 output");
            Files.delete(launchMarker);
            var selection = begin(client, ownerRoutine, JSON.objectNode());
            var answer = pendingQuestion(client, selection).put("answer", "1");
            request(client, "interaction.reply", answer);
            var selected = finished(client, selection);
            require(returned(selected).path("ref").path("identity").asText().equals("sample")
                    && selected.path("calls").size() == 5, "Owner-selected launch lost identity or calls");
            long deadline = deadline();
            while (Files.notExists(launchMarker) && System.nanoTime() < deadline) Thread.sleep(25);
            require(Files.readString(launchMarker).equals("espai à"), "Selected app did not run");
            if (resources != null) {
                var scanned = invoke(client, ocrRoutine, JSON.textNode(pdf.toString()));
                require(returned(scanned).asText().strip().equals("Invoice total: 123 euros.")
                        && scanned.path("calls").size() == 3, "PDF-to-OCR composition failed: " + scanned);
                var recording = data.resolve("meeting.wav");
                Files.copy(resources.resolve("test.wav"), recording);
                var transcription = invoke(client, speechRoutine, JSON.textNode(recording.toString()));
                require(transcription.path("calls").size() == 3, "Speech-to-file nested calls missing: " + transcription);
                var retained = Path.of(returned(transcription).asText());
                require(Files.readString(retained).startsWith("one zero zero zero one"), "Invalid retained transcript");
            }
            stop(client);
        }
    }

    private void verifyFileEntries(CoreClient client, Path source) throws Exception {
        Path missing = data.resolve("missing-target.txt");
        Path link = data.resolve("destination-link");
        try {
            Files.createSymbolicLink(link, missing);
        } catch (FileSystemException | UnsupportedOperationException unavailable) {
            System.out.println("Skipped symbolic-link entry checks: " + unavailable.getMessage());
            return;
        }
        var write = path("path", link).put("collision", "REPLACE").put("charset", "UTF-8").put("text", "replacement");
        failure(client, "files.write-text", write);
        require(Files.isSymbolicLink(link) && Files.notExists(missing), "Write followed a dangling destination link");
        var copy = path("source", source).put("destination", link.toString()).put("collision", "FAIL_IF_EXISTS");
        failure(client, "files.copy", copy);
        require(Files.isSymbolicLink(link), "Collision changed the destination entry");
        success(client, "files.copy", copy.put("collision", "REPLACE"));
        require(!Files.isSymbolicLink(link) && Files.mismatch(source, link) == -1 && Files.notExists(missing),
                "Copy did not replace the entry with the source bytes");
    }

    private void verifyLargeBytes(CoreClient client) throws Exception {
        byte[] content = new byte[16_000_000];
        new java.util.Random(86).nextBytes(content);
        String encoded = Base64.getEncoder().encodeToString(content);
        Path file = data.resolve("large.bin");
        var write = path("path", file).put("bytes", encoded).put("collision", "FAIL_IF_EXISTS");
        require(success(client, "files.write-bytes", write).asText().equals(file.toString()),
                "Large byte write returned a different path");
        require(java.util.Arrays.equals(content, Files.readAllBytes(file)), "Large byte write changed file contents");
        require(success(client, "files.read-bytes", JSON.textNode(file.toString())).asText().equals(encoded),
                "Large byte read changed file contents");
    }

    private void configureRecognition(Path resources, Path vosk) throws IOException {
        Path traineddata = Files.createDirectories(data.resolve("tessdata"));
        Path alternate = Files.createDirectories(traineddata.resolve("alternate models")).resolve("English print.traineddata");
        Files.copy(resources.resolve("tessdata/eng.traineddata"), alternate);
        for (String name : List.of("spa.traineddata", "cat.traineddata")) {
            Files.copy(resources.resolve("tessdata").resolve(name), traineddata.resolve(name));
        }
        var ocr = path("traineddataDirectory", traineddata);
        ocr.putObject("languages").put("en", "alternate models/English print").put("es", "spa").put("ca", "cat");

        Path nativeDirectory = Files.createDirectories(data.resolve("vosk-native"));
        try (var files = Files.newDirectoryStream(vosk.getParent(), "*.dll")) {
            for (Path file : files) {
                if (!file.equals(vosk)) Files.copy(file, nativeDirectory.resolve(file.getFileName()));
            }
        }
        Path alternateLibrary = Files.copy(vosk, nativeDirectory.resolve("owner-vosk.dll"));
        var speech = path("nativeLibrary", alternateLibrary);
        speech.putObject("models")
                .put("en", resources.resolve("vosk-model-small-en-us-0.15").toString())
                .put("es", resources.resolve("vosk-model-small-es-0.42").toString())
                .put("ca", resources.resolve("vosk-model-small-ca-0.4").toString());
        Files.writeString(data.resolve("tesseract.json"), ocr.toString());
        Files.writeString(data.resolve("vosk.json"), speech.toString());
    }

    private void verifyDetachedRecognition(Path resources) throws Exception {
        String speech;
        String ocr;
        try (var client = attach()) {
            speech = begin(client, "recognition.speech.vosk",
                    path("recording", resources.resolve("test.wav")).put("languageTag", "en"));
            var input = path("imagePath", resources.resolve("es.png")).put("layout", "SINGLE_BLOCK");
            input.putArray("languageTags").add("es");
            ocr = begin(client, "recognition.ocr.tesseract", input);
            require(success(client, "computer.system.observe", JSON.objectNode()).path("osName").isTextual(),
                    "Unrelated observation did not proceed with recognition calls in flight");
        }
        try (var reattached = attach()) {
            require(!returned(finished(reattached, speech)).path("words").isEmpty(), "Detached speech lost outcomes");
            require(!returned(finished(reattached, ocr)).path("words").isEmpty(), "Detached OCR lost outcomes");
        }
    }

    private static void createImagePdf(Path path, Path input) throws IOException {
        try (var document = new PDDocument()) {
            var raster = ImageIO.read(input.toFile());
            var page = new PDPage(new PDRectangle(720, 180));
            document.addPage(page);
            try (var content = new PDPageContentStream(document, page)) {
                content.drawImage(LosslessFactory.createFromImage(document, raster), 0, 0, 720, 180);
            }
            document.save(path.toFile());
        }
    }

    private void verifyRecognition(CoreClient client, Path resources, Path pdf) throws Exception {
        for (var format : List.of(new AudioFormat(16_000, 16, 2, true, false),
                new AudioFormat(22_050, 16, 1, true, false), new AudioFormat(48_000, 8, 1, false, false))) {
            int frames = ((int) format.getFrameRate() / 4 + 19) * 2;
            byte[] silence = new byte[frames * format.getFrameSize()];
            if (format.getSampleSizeInBits() == 8) java.util.Arrays.fill(silence, (byte) 128);
            var file = data.resolve("silence-" + (int) format.getSampleRate() + ".wav");
            try (var stream = new AudioInputStream(new ByteArrayInputStream(silence), format, frames)) {
                AudioSystem.write(stream, AudioFileFormat.Type.WAVE, file.toFile());
            }
            var transcript = success(client, "recognition.speech.vosk", path("recording", file).put("languageTag", "en"));
            require(transcript.path("text").asText().isEmpty() && transcript.path("words").isEmpty(),
                    "Silence returned speech for " + format);
        }
        var part = success(client, "documents.text",
                path("path", pdf).put("format", "PDF").putNull("charset")).path("parts").get(0);
        require(part.path("source").path("pageNumber").asInt() == 1
                && part.path("text").asText().isBlank(), "Image-only PDF did not preserve its page");
        for (String tag : List.of("en", "es", "ca")) {
            var image = path("imagePath", resources.resolve(tag + ".png")).put("layout", "SINGLE_BLOCK");
            image.putArray("languageTags").add(tag);
            var inspection = invoke(client, "recognition.ocr.tesseract", image);
            var ocr = returned(inspection);
            require(!ocr.path("text").asText().isBlank() && !ocr.path("words").isEmpty()
                    && ocr.path("imageWidth").asInt() == 1200 && ocr.path("imageHeight").asInt() == 300
                    && inspection.path("calls").get(0).path("input").path("image").hasNonNull("imagePath"),
                    "OCR lost text, boxes or the actual input raster: " + inspection);
            Path recording = resources.resolve(tag.equals("en") ? "test.wav" : tag + "-pcm16.wav");
            var speech = success(client, "recognition.speech.vosk", path("recording", recording).put("languageTag", tag));
            double previous = 0;
            require(!speech.path("text").asText().isBlank() && !speech.path("words").isEmpty(),
                    "Missing positioned speech for " + tag);
            for (JsonNode word : speech.path("words")) {
                double start = word.path("startSeconds").asDouble(-1);
                double end = word.path("endSeconds").asDouble(-1);
                require(start >= previous && end >= start, "Invalid speech times: " + word);
                previous = start;
            }
        }
        failure(client, "recognition.speech.vosk",
                path("recording", resources.resolve("truncated.wav")).put("languageTag", "en"));
    }

    private static void verifyShellLaunch(CoreClient client, JsonNode catalogue, String identity,
                                          String processName) throws Exception {
        var ref = JSON.objectNode().put("kind", "windows-shell").put("identity", identity);
        boolean found = false;
        for (JsonNode entry : catalogue.path("entries")) if (entry.path("ref").equals(ref)) found = true;
        require(found, "Windows Shell fixture missing from the actual catalogue: " + identity
                + " " + catalogue.path("incompleteSources"));
        if (!processesNamed(processName).isEmpty()) {
            System.out.println("Already running, skipped launching a second instance of " + processName);
            return;
        }
        var launch = success(client, "computer.apps.launch", ref);
        require(launch.path("ref").equals(ref) && launch.path("startedPid").isNull(), "Incorrect Shell receipt");
        long deadline = deadline();
        List<ProcessHandle> started = List.of();
        try {
            while (started.isEmpty() && System.nanoTime() < deadline) {
                Thread.sleep(100);
                started = processesNamed(processName);
            }
            require(!started.isEmpty(), "A successful Shell request did not start " + processName);
            System.out.println("Observed Windows Shell start " + processName);
        } finally {
            if (started.size() == 1) started.getFirst().destroy();
        }
    }

    private static List<ProcessHandle> processesNamed(String name) {
        try (var processes = ProcessHandle.allProcesses()) {
            return processes.filter(process -> process.info().command().map(command ->
                    Path.of(command).getFileName().toString().equalsIgnoreCase(name + ".exe")).orElse(false)).toList();
        }
    }

    private static void verifyScreens(CoreClient client, JsonNode screens) throws Exception {
        require(!screens.isEmpty(), "No desktop screen devices were observed");
        for (JsonNode screen : screens) {
            int index = screen.path("index").asInt();
            int originX = screen.path("originX").asInt();
            int originY = screen.path("originY").asInt();
            var frames = new JFrame[1];
            try {
                SwingUtilities.invokeAndWait(() -> {
                    var frame = new JFrame("escorIA screen verification");
                    var swatch = new JPanel();
                    swatch.setBackground(new Color(25, 115, 210));
                    frame.setUndecorated(true);
                    frame.setAlwaysOnTop(true);
                    frame.setContentPane(swatch);
                    frame.setBounds(originX + 80, originY + 80, 160, 120);
                    frames[0] = frame;
                    frame.setVisible(true);
                });
                Thread.sleep(400);
                var request = JSON.objectNode().put("screenIndex", index)
                        .put("x", 120).put("y", 115).put("width", 48).put("height", 40);
                var result = success(client, "computer.screen.capture", request);
                var pixels = ImageIO.read(Path.of(result.path("imagePath").asText()).toFile());
                int expectedWidth = (int) Math.round(48 * screen.path("scaleX").asDouble());
                int expectedHeight = (int) Math.round(40 * screen.path("scaleY").asDouble());
                require(Math.abs(pixels.getWidth() - expectedWidth) <= 1
                        && Math.abs(pixels.getHeight() - expectedHeight) <= 1
                        && pixels.getRGB(pixels.getWidth() / 2, pixels.getHeight() / 2) == new Color(25, 115, 210).getRGB(),
                        "Screen raster disagrees with visible fixture on screen " + index);
                failure(client, "computer.screen.capture", request.deepCopy().put("x", -1));
                System.out.println("Captured visible pixels on screen " + index + " at scale "
                        + screen.path("scaleX").asDouble() + "×" + screen.path("scaleY").asDouble());
            } finally {
                if (frames[0] != null) SwingUtilities.invokeAndWait(frames[0]::dispose);
            }
        }
    }

    private void verifyDispatch(CoreClient client) throws Exception {
        Path fixture = data.resolve("escoria-dispatch-test.txt");
        Files.writeString(fixture, "escorIA Windows dispatch fixture");
        var receipt = success(client, "computer.file.open", JSON.textNode(fixture.toString()));
        require(receipt.path("target").asText().equals(fixture.toString()), "Wrong dispatched file: " + receipt);
        failure(client, "computer.file.open", JSON.textNode(data.resolve("missing.txt").toString()));

        var visited = new CountDownLatch(1);
        var localhost = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        localhost.createContext("/escoria-verification", exchange -> {
            try (exchange) {
                byte[] response = "escorIA local URI dispatch check".getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=UTF-8");
                exchange.sendResponseHeaders(200, response.length);
                exchange.getResponseBody().write(response);
                visited.countDown();
            }
        });
        try {
            localhost.start();
            String uri = "http://127.0.0.1:" + localhost.getAddress().getPort() + "/escoria-verification";
            require(success(client, "computer.uri.open", JSON.textNode(uri)).path("target").asText().equals(uri),
                    "Wrong dispatched URI");
            require(visited.await(15, SECONDS), "The URI handler did not visit the actual loopback fixture");
            System.out.println("Observed the Windows URI handler visit the loopback fixture");
        } finally {
            localhost.stop(0);
        }
    }

    private void verifyReadablePdf(CoreClient client) throws Exception {
        Path pdf = data.resolve("readable-document.pdf");
        String expected = "Readable document text";
        try (var document = new PDDocument()) {
            var page = new PDPage(PDRectangle.A4);
            document.addPage(page);
            try (var content = new PDPageContentStream(document, page)) {
                content.beginText();
                content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 16);
                content.newLineAtOffset(50, 700);
                content.showText(expected);
                content.endText();
            }
            var permissions = new AccessPermission();
            permissions.setCanExtractContent(false);
            document.protect(new StandardProtectionPolicy("fixture-owner", "", permissions));
            document.save(pdf.toFile());
        }
        var result = success(client, "documents.text",
                path("path", pdf).put("format", "PDF").putNull("charset"));
        require(result.path("parts").get(0).path("text").asText().contains(expected),
                "Readable PDF text was not returned");
        var page = success(client, "documents.render-pdf-page",
                path("path", pdf).put("pageNumber", 1).put("dpi", 150));
        require(page.path("source").path("pageNumber").asInt() == 1
                && page.path("image").path("imagePath").isTextual(), "Readable PDF raster was not returned");
    }

    private void verifyClipboard() throws Exception {
        start();
        try (var client = attach()) {
            var clipboard = java.awt.Toolkit.getDefaultToolkit().getSystemClipboard();
            String text = "Cafè i demà\nSegona línia";
            require(success(client, "computer.clipboard.write", JSON.textNode(text)).path("utf16Length").asInt()
                    == text.length(), "Wrong clipboard receipt");
            require(text.equals(clipboard.getData(java.awt.datatransfer.DataFlavor.stringFlavor)),
                    "Other process did not observe the actual text");
            require(success(client, "computer.clipboard.read", JSON.objectNode()).path("text").asText().equals(text),
                    "Core did not read back the text written to the system clipboard");
            clipboard.setContents(new java.awt.datatransfer.StringSelection(""), null);
            require(success(client, "computer.clipboard.read", JSON.objectNode()).path("text").asText("missing")
                    .equals(""), "Empty text was not present");
            stop(client);
        }
    }

    private Path compileFixture() throws IOException {
        Path file = data.resolve("ProgramFixture.java");
        Files.writeString(file, """
                import java.nio.file.Files;
                import java.nio.file.Path;
                class ProgramFixture {
                    public static void main(String[] args) throws Exception {
                        switch (args[0]) {
                            case "io" -> {
                                Thread error = Thread.startVirtualThread(() -> System.err.print("e".repeat(131072)));
                                System.out.print(String.join("|", args[1], args[2], args[3]) + "|");
                                byte[] input = System.in.readAllBytes();
                                System.out.print(input.length + ":" + "o".repeat(131072));
                                error.join();
                                System.exit(7);
                            }
                            case "encoding" -> System.out.write(new byte[]{(byte) 0xc3, 0x28});
                            case "sleep" -> Thread.sleep(6500);
                            case "marker" -> {
                                Path destination = Path.of(args[1]);
                                Path draft = Files.createTempFile(destination.getParent(), "marker-", ".tmp");
                                Files.writeString(draft, args[2]);
                                Files.move(draft, destination);
                            }
                            case "descendant" -> new ProcessBuilder(ProcessHandle.current().info().command().orElseThrow(),
                                "-cp", System.getProperty("java.class.path"), "ProgramFixture", "sleep").inheritIO().start();
                            default -> throw new IllegalArgumentException(args[0]);
                        }
                    }
                }
                """);
        var compiler = javax.tools.ToolProvider.getSystemJavaCompiler();
        require(compiler.run(null, null, null, "-encoding", "UTF-8", "-d", data.toString(), file.toString()) == 0,
                "Could not compile program fixture");
        return data;
    }

    private static ObjectNode program(Path programs, String mode, int timeoutMillis) {
        var request = JSON.objectNode().put("executable", JAVA).put("timeoutMillis", timeoutMillis);
        var arguments = request.putArray("arguments").add("-cp").add(programs.toString()).add("ProgramFixture").add(mode);
        if (mode.equals("io")) arguments.add("a b").add("").add("ñ");
        return request;
    }

    private void start() throws Exception {
        core = new ProcessBuilder(JAVA, "--enable-native-access=ALL-UNNAMED", "-cp", coreClasspath,
                "escoria.core.CoreMain", "--data-dir", data.toString())
                .inheritIO().start();
        long deadline = deadline();
        while (System.nanoTime() < deadline) {
            require(core.isAlive(), "Core process stopped before a client attached");
            try (var client = attach()) {
                return;
            } catch (IOException starting) {
                Thread.sleep(25);
            }
        }
        throw new AssertionError("Could not attach to newly started core");
    }

    private CoreClient attach() throws IOException, InterruptedException {
        return CoreClient.attach(data, ignored -> {});
    }

    private void stop(CoreClient client) throws Exception {
        request(client, "core.stop", JSON.objectNode());
        require(core.waitFor(TIMEOUT, SECONDS) && core.exitValue() == 0, "Core failed to stop");
    }

    private static JsonNode request(CoreClient client, String method, ObjectNode params) throws Exception {
        return client.request(method, params).get(TIMEOUT, SECONDS);
    }

    private static ObjectNode path(String field, Path path) {
        return JSON.objectNode().put(field, path.toString());
    }

    private static ObjectNode pendingQuestion(CoreClient client, String execution) throws Exception {
        long deadline = deadline();
        while (System.nanoTime() < deadline) {
            for (var question : request(client, "interaction.pending", JSON.objectNode()).path("interactions")) {
                if (question.path("executionId").asText().equals(execution)) {
                    return JSON.objectNode().put("interactionId", question.path("interactionId").asText());
                }
            }
            Thread.sleep(25);
        }
        throw new AssertionError("Owner request did not reach the existing interaction bridge");
    }

    private static String begin(CoreClient client, String id, JsonNode input) throws Exception {
        var target = JSON.objectNode().put("operationId", id);
        target.putObject("arguments").set("input", input);
        return request(client, "operation.invoke", target).path("executionId").asText();
    }

    private static JsonNode invoke(CoreClient client, String id, JsonNode input) throws Exception {
        return finished(client, begin(client, id, input));
    }

    private static JsonNode finished(CoreClient client, String execution) throws Exception {
        var key = JSON.objectNode().put("executionId", execution);
        long deadline = deadline();
        while (System.nanoTime() < deadline) {
            var inspection = request(client, "execution.inspect", key);
            String state = inspection.path("execution").path("state").asText();
            if (state.equals("returned") || state.equals("failed")) return inspection;
            Thread.sleep(25);
        }
        throw new AssertionError("Unfinished execution " + execution);
    }

    private static String save(CoreClient client, String name, String input, String output, String body) throws Exception {
        var params = JSON.objectNode().put("displayName", name).put("body", body);
        params.putObject("declaration").put("inputType", input).put("outputType", output);
        return request(client, "routine.save", params).path("routineId").asText();
    }

    private static JsonNode success(CoreClient client, String id, JsonNode input) throws Exception {
        return returned(invoke(client, id, input));
    }

    private static JsonNode returned(JsonNode inspection) {
        require(inspection.path("execution").path("state").asText().equals("returned"), "Call failed: " + inspection);
        return inspection.path("calls").get(0).path("result");
    }

    private static void failure(CoreClient client, String id, JsonNode input) throws Exception {
        var inspection = invoke(client, id, input);
        require(inspection.path("execution").path("state").asText().equals("failed"), "Unexpected success: " + inspection);
    }

    private static long deadline() {
        return System.nanoTime() + SECONDS.toNanos(TIMEOUT);
    }

    private static void require(boolean passed, String problem) {
        if (!passed) throw new AssertionError(problem);
    }
}
