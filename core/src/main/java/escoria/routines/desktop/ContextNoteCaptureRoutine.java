package escoria.routines.desktop;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Routine;
import escoria.protocol.InputHint;
import escoria.routines.knowledge.KnowledgeRememberRoutine;
import escoria.toolkit.DesktopSelection;
import escoria.toolkit.DesktopText;
import escoria.toolkit.ForegroundApplication;

import java.awt.GraphicsEnvironment;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Contextual desktop assistance Routine that captures supplied text or the owner's active
 * desktop text selection together with active window/process metadata and stores it via
 * {@link KnowledgeRememberRoutine}.
 *
 * <p>Its input fields ({@code text}, {@code windowHandle}, {@code processId}, {@code windowTitle},
 * {@code processName}) align directly with Companion prompt/interaction payloads and hotkey/window
 * Trigger payloads, so it can be bound through {@code EventTrigger} or {@code HotkeyTrigger}
 * without glue code.
 */
@Describe(
    title = "Capture Context Note",
    category = "Desktop Assistance",
    value = "Captures supplied text or the current desktop selection with active window provenance into a personal knowledge area."
)
public class ContextNoteCaptureRoutine
        extends Routine<ContextNoteCaptureRoutine.Input, ContextNoteCaptureRoutine.Result> {

    private static final Logger logger = Logger.getLogger(ContextNoteCaptureRoutine.class.getName());

    @Describe("Optional note text and desktop window metadata (missing fields are sampled from the active desktop when available).")
    public record Input(
        @Describe(value = "Optional knowledge area name (defaults to 'personal').", inputHint = InputHint.SHORT_TEXT)
        String area,
        @Describe("Optional text to capture; when omitted, reads the active desktop text selection.")
        String text,
        @Describe(value = "Optional note title (auto-derived from captured text when omitted).", inputHint = InputHint.SHORT_TEXT)
        String title,
        @Describe("Optional native window handle supplied by a Trigger or Companion.")
        Long windowHandle,
        @Describe("Optional process ID supplied by a Trigger or Companion.")
        Long processId,
        @Describe(value = "Optional window title supplied by a Trigger or Companion.", inputHint = InputHint.SHORT_TEXT)
        String windowTitle,
        @Describe(value = "Optional process/application name supplied by a Trigger or Companion.", inputHint = InputHint.SHORT_TEXT)
        String processName,
        @Describe("Optional toggle to display a brief desktop overlay confirmation when interactive.")
        Boolean showOverlay
    ) {
        public Input(String text) {
            this(null, text, null, null, null, null, null, Boolean.FALSE);
        }
    }

    @Describe("Captured note details including resolved desktop provenance.")
    public record Result(
        long id,
        String area,
        String title,
        String capturedText,
        String sourceApp,
        String windowTitle,
        boolean created
    ) {}

    public ContextNoteCaptureRoutine(Core core) {
        super(core);
    }

    @Override
    protected Result execute(Input input, Consumer<Result> output) {
        Input effective = input == null
            ? new Input(null, null, null, null, null, null, null, Boolean.FALSE)
            : input;

        String capturedText = trimToNull(effective.text());
        String resolvedWindowTitle = trimToNull(effective.windowTitle());
        String resolvedProcessName = trimToNull(effective.processName());
        Long resolvedHandle = effective.windowHandle();
        Long resolvedPid = effective.processId();

        if (capturedText == null) {
            Optional<DesktopSelection.Selection> selection = sampleSelection(
                resolvedHandle, resolvedPid, resolvedWindowTitle, resolvedProcessName);
            if (selection.isPresent()) {
                capturedText = trimToNull(selection.get().text());
                var origin = selection.get().origin();
                if (resolvedWindowTitle == null) resolvedWindowTitle = trimToNull(origin.windowTitle());
                if (resolvedProcessName == null) resolvedProcessName = trimToNull(origin.processName());
                if (resolvedPid == null && origin.processId() > 0) resolvedPid = origin.processId();
            }
        }

        if (capturedText == null) {
            throw new IllegalArgumentException(
                "No text supplied and no readable desktop selection was available.");
        }

        if (resolvedProcessName == null) {
            resolvedProcessName = resolveProcessName(resolvedPid);
        }

        String source = formatSource(resolvedProcessName, resolvedWindowTitle);
        var tags = new ArrayList<String>();
        if (resolvedProcessName != null) {
            tags.add(resolvedProcessName);
        }

        KnowledgeRememberRoutine.Result saved = core.run(
            KnowledgeRememberRoutine.class,
            new KnowledgeRememberRoutine.Input(
                effective.area(),
                effective.title(),
                capturedText,
                source,
                List.copyOf(tags)
            )
        ).await();

        if (Boolean.TRUE.equals(effective.showOverlay()) && !GraphicsEnvironment.isHeadless()) {
            try {
                DesktopText.showText("Saved note: " + saved.title(), Duration.ofSeconds(2));
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            } catch (IOException | RuntimeException ignored) {
                logger.log(Level.FINE, "Could not show desktop confirmation overlay.", ignored);
            }
        }

        return new Result(
            saved.id(),
            saved.area(),
            saved.title(),
            capturedText,
            resolvedProcessName == null ? "" : resolvedProcessName,
            resolvedWindowTitle == null ? "" : resolvedWindowTitle,
            saved.created()
        );
    }

    private static Optional<DesktopSelection.Selection> sampleSelection(
        Long windowHandle, Long processId, String windowTitle, String processName
    ) {
        Optional<DesktopSelection> desktop = DesktopSelection.system();
        if (desktop.isEmpty()) {
            return Optional.empty();
        }
        try {
            if (windowHandle != null && windowHandle != 0L) {
                var origin = new DesktopSelection.Origin(
                    windowHandle,
                    processId == null ? 0L : processId,
                    windowTitle,
                    processName
                );
                Optional<DesktopSelection.Selection> targeted = desktop.get().fromOrigin(origin);
                if (targeted.isPresent()) {
                    return targeted;
                }
            }
            return desktop.get().recoverSelection(ProcessHandle.current().pid());
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        } catch (IOException | RuntimeException unavailable) {
            logger.log(Level.FINE, "Desktop selection unavailable during capture.", unavailable);
            return Optional.empty();
        }
    }

    private static String resolveProcessName(Long pid) {
        Long effectivePid = pid;
        if (effectivePid == null || effectivePid <= 0) {
            var fg = ForegroundApplication.system().flatMap(app -> {
                var opt = app.processId();
                return opt.isPresent() ? Optional.of(opt.getAsLong()) : Optional.empty();
            });
            if (fg.isPresent()) {
                effectivePid = fg.get();
            }
        }
        if (effectivePid == null || effectivePid <= 0) {
            return null;
        }
        return ProcessHandle.of(effectivePid)
            .flatMap(handle -> handle.info().command())
            .map(cmd -> {
                try {
                    Path name = Path.of(cmd).getFileName();
                    return name == null ? cmd : name.toString();
                } catch (RuntimeException invalid) {
                    return cmd;
                }
            })
            .orElse(null);
    }

    private static String formatSource(String processName, String windowTitle) {
        if (processName != null && windowTitle != null) {
            return processName + " — " + windowTitle;
        }
        if (windowTitle != null) return windowTitle;
        if (processName != null) return processName;
        return "";
    }

    private static String trimToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.strip();
    }
}
