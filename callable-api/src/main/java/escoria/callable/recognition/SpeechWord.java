package escoria.callable.recognition;

import java.util.Objects;

public record SpeechWord(String text, double startSeconds, double endSeconds, Double confidence) {
    public SpeechWord {
        Objects.requireNonNull(text, "text");
    }
}
