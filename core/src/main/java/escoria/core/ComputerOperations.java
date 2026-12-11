package escoria.core;

import escoria.callable.NoInput;
import escoria.callable.RuntimeBindings;
import escoria.callable.computer.ApplicationCatalog;
import escoria.callable.computer.ApplicationRef;
import escoria.callable.computer.ClipboardText;
import escoria.callable.computer.ClipboardWriteReceipt;
import escoria.callable.computer.DispatchReceipt;
import escoria.callable.computer.LaunchReceipt;
import escoria.callable.computer.ProcessSnapshot;
import escoria.callable.computer.ProgramRequest;
import escoria.callable.computer.ProgramResult;
import escoria.callable.computer.ScreenRegion;
import escoria.callable.computer.SystemObservation;
import escoria.callable.computer.SystemRequest;
import escoria.core.computer.ApplicationAccess;
import escoria.core.computer.ComputerObservations;
import escoria.core.computer.DesktopAccess;
import escoria.core.computer.ImageFiles;
import escoria.core.computer.ProgramExecution;

import java.awt.Desktop;
import java.awt.GraphicsEnvironment;
import java.awt.image.BufferedImage;
import java.net.URI;
import java.nio.file.Path;

final class ComputerOperations {
    private ComputerOperations() {}

    static void register(Operations operations, RuntimeBindings bindings, Settings settings) {
        var applications = new ApplicationAccess(settings);
        String desktopRequired = GraphicsEnvironment.isHeadless() ? "Requires an interactive desktop" : null;
        operations.register(bindings, "computer.apps.discover", "Discover applications",
                "List application references from the Windows Shell and configured executables.",
                NoInput.class, ApplicationCatalog.class, input -> applications.discover());
        operations.register(bindings, "computer.apps.launch", "Launch application",
                "Resolve and launch a selected application reference.",
                ApplicationRef.class, LaunchReceipt.class, input -> applications.launch(input, bindings::reportEffect));
        operations.register(bindings, "computer.file.open", "Open file or directory",
                "Dispatch a local file or directory to its registered desktop handler.",
                Path.class, DispatchReceipt.class, input -> DesktopAccess.openFile(input, bindings::reportEffect),
                dispatchAvailability(Desktop.Action.OPEN));
        operations.register(bindings, "computer.uri.open", "Open URI",
                "Dispatch an absolute URI to its desktop handler.",
                URI.class, DispatchReceipt.class, input -> DesktopAccess.openUri(input, bindings::reportEffect),
                dispatchAvailability(Desktop.Action.BROWSE));
        operations.register(bindings, "computer.program.run", "Run program",
                "Run an executable with literal arguments and capture its output and status.",
                ProgramRequest.class, ProgramResult.class, input -> ProgramExecution.run(input, bindings::reportEffect));
        operations.register(bindings, "computer.clipboard.read", "Read clipboard text",
                "Read the current text value from the desktop clipboard if available.",
                NoInput.class, ClipboardText.class, input -> DesktopAccess.readClipboard(), desktopRequired);
        operations.register(bindings, "computer.clipboard.write", "Write clipboard text",
                "Replace the desktop clipboard contents with text.",
                String.class, ClipboardWriteReceipt.class,
                input -> DesktopAccess.writeClipboard(input, bindings::reportEffect), desktopRequired);
        operations.register(bindings, "computer.image.read", "Read image",
                "Decode a local PNG or JPEG as a raster.",
                Path.class, BufferedImage.class, ImageFiles::read);
        operations.register(bindings, "computer.screen.capture", "Capture screen region",
                "Capture pixels from a specified region of one display.",
                ScreenRegion.class, BufferedImage.class, DesktopAccess::capture, desktopRequired);
        operations.register(bindings, "computer.processes.list", "List processes",
                "Observe current process IDs and accessible process details.",
                NoInput.class, ProcessSnapshot.class, input -> ComputerObservations.processes());
        operations.register(bindings, "computer.system.observe", "Observe system",
                "Read current system, memory, selected volume and optional screen information.",
                SystemRequest.class, SystemObservation.class, ComputerObservations::system);
    }

    private static String dispatchAvailability(Desktop.Action action) {
        return Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(action)
                ? null : "Desktop action unavailable: " + action;
    }
}
