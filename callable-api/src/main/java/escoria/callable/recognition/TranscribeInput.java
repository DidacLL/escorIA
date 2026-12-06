package escoria.callable.recognition;

import java.nio.file.Path;
import java.util.Objects;

public record TranscribeInput(Path recording, String languageTag) {
    public TranscribeInput {
        Objects.requireNonNull(recording, "recording");
        Objects.requireNonNull(languageTag, "languageTag");
    }
}
