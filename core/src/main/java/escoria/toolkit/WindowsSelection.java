package escoria.toolkit;

import java.awt.GraphicsEnvironment;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

/** Queries Windows UI Automation in a bounded helper process. */
enum WindowsSelection implements DesktopSelection {
    INSTANCE;

    @Override
    public Optional<String> underPointer() throws IOException, InterruptedException {
        if (GraphicsEnvironment.isHeadless() || WindowsDesktop.INSTANCE.isDown(MouseButtons.Button.LEFT)) {
            return Optional.empty();
        }
        var point = WindowsDesktop.INSTANCE.physicalPointer();
        String script = "$px = " + point.x + "\n$py = " + point.y + "\n" + Script.SOURCE;
        String command = Base64.getEncoder().encodeToString(script.getBytes(StandardCharsets.UTF_16LE));
        String windows = System.getenv("SystemRoot");
        if (windows == null) throw new IOException("Windows system directory is unavailable.");
        var powershell = Path.of(windows, "System32", "WindowsPowerShell", "v1.0", "powershell.exe");
        var process = new ProcessBuilder(powershell.toString(), "-NoLogo", "-NoProfile", "-NonInteractive",
            "-EncodedCommand", command).redirectError(ProcessBuilder.Redirect.DISCARD).start();
        try (var output = process.getInputStream()) {
            var response = new FutureTask<>(() -> output.readNBytes(12_001));
            Thread.startVirtualThread(response);
            try {
                if (!process.waitFor(4, TimeUnit.SECONDS)) {
                    // A slow provider should only cost this hover, not end the watcher.
                    return Optional.empty();
                }
                byte[] bytes = response.get();
                if (process.exitValue() != 0 || bytes.length > 12_000) {
                    throw new IOException("Windows UI Automation selection lookup failed.");
                }
                if (!point.equals(WindowsDesktop.INSTANCE.physicalPointer())
                    || WindowsDesktop.INSTANCE.isDown(MouseButtons.Button.LEFT)) return Optional.empty();

                String encoded = new String(bytes, StandardCharsets.US_ASCII).strip();
                if (encoded.isEmpty()) return Optional.empty();
                return Optional.of(new String(Base64.getDecoder().decode(encoded), StandardCharsets.UTF_8));
            } catch (ExecutionException | IllegalArgumentException failure) {
                throw new IOException("Could not read the Windows UI Automation response.", failure);
            } finally {
                if (process.isAlive()) process.destroyForcibly();
                response.cancel(true);
            }
        }
    }

    private static final class Script {
        private static final String SOURCE = load();

        private static String load() {
            try (var resource = WindowsSelection.class.getResourceAsStream("windows-selection.ps1")) {
                if (resource == null) throw new IllegalStateException("Windows selection helper is missing.");
                return new String(resource.readAllBytes(), StandardCharsets.UTF_8);
            } catch (IOException failure) {
                throw new IllegalStateException("Could not load the Windows selection helper.", failure);
            }
        }
    }
}
