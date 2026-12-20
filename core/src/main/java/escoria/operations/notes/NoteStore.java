package escoria.operations.notes;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;
import java.util.logging.Logger;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.protocol.ApplicationPaths;

/**
 * Reads or writes plain text notes directly under {@link ApplicationPaths#INFORMATION},
 * demonstrating owner-editable retained files across sessions.
 */
public class NoteStore extends Operation<NoteStore.Input, String> {

    private static final Logger logger = Logger.getLogger(NoteStore.class.getName());

    /** Operation action to perform on the named note file. */
    public enum Action { READ, WRITE }

    /**
     * Note store input.
     *
     * @param action  whether to read or write the note
     * @param name    file name relative to {@code information/}
     * @param content text to write when {@code action == WRITE} (ignored on {@code READ})
     */
    public record Input(Action action, String name, String content) {}

    public NoteStore(Core core) {
        super(core);
    }

    @Override
    public String execute(Input input, Consumer<String> output) {
        if (input == null || input.action() == null || input.name() == null || input.name().isBlank()) {
            throw new IllegalArgumentException("Action and note name are required");
        }

        Path file = ApplicationPaths.INFORMATION.resolve(input.name().strip());
        try {
            if (input.action() == Action.WRITE) {
                Files.createDirectories(file.getParent());
                String text = input.content() == null ? "" : input.content();
                Files.writeString(file, text, StandardCharsets.UTF_8);
                logger.info("Wrote note: " + file);
                return text;
            }

            if (!Files.isRegularFile(file)) {
                return "";
            }
            String text = Files.readString(file, StandardCharsets.UTF_8);
            logger.info("Read note: " + file);
            return text;
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }
}
