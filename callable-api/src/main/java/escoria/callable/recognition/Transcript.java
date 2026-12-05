package escoria.callable.recognition;

import java.util.List;
import java.util.Objects;

public record Transcript(String text, List<SpeechWord> words) {
    public Transcript {
        Objects.requireNonNull(text, "text");
        words = List.copyOf(words);
    }
}
