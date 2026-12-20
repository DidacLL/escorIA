package escoria.operations.extraction;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.TextExtract;

import java.text.Normalizer;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/** Answers a field query from explicit label-and-value lines in documents and notes. */
public class LabeledFieldExtract extends Operation<TextExtract.Input, TextExtract.Result> implements TextExtract {

    private static final Pattern QUESTION = Pattern.compile("(?i)^what\\h+is\\h+(?:the\\h+)?(.+)\\?$");
    private static final Pattern FIELD = Pattern.compile("^\\h*(?:[-*]\\h+)?([^:\\r\\n]+):\\h*(.*)$", Pattern.MULTILINE);

    public LabeledFieldExtract(Core core) {
        super(core);
    }

    @Override
    public Result execute(Input input, Consumer<Result> output) {
        if (input.context() == null || input.question() == null) {
            return absent();
        }

        String label = requestedLabel(input.question());
        if (label.isEmpty()) {
            return absent();
        }

        Result answer = absent();
        var field = FIELD.matcher(input.context());
        while (field.find()) {
            if (!label.equals(normalize(field.group(1)))) {
                continue;
            }

            String value = field.group(2).stripTrailing();
            if (value.isBlank()) {
                continue;
            }
            if (answer.found() && !answer.answer().equals(value)) {
                return absent();
            }
            if (!answer.found()) {
                int start = field.start(2);
                answer = new Result(value, start, start + value.length(), 1.0, true);
            }
        }
        return answer;
    }

    /** Identifies explicitly labeled material, including when several values make the answer ambiguous. */
    public static boolean hasLabel(Input input) {
        if (input.context() == null || input.question() == null) {
            return false;
        }
        String label = requestedLabel(input.question());
        if (label.isEmpty()) {
            return false;
        }
        var field = FIELD.matcher(input.context());
        while (field.find()) {
            if (label.equals(normalize(field.group(1)))) {
                return true;
            }
        }
        return false;
    }

    private static String requestedLabel(String query) {
        query = query.strip();
        var question = QUESTION.matcher(query);
        return normalize(question.matches() ? question.group(1) : query);
    }

    private static Result absent() {
        return new Result("", -1, -1, 0.0, false);
    }

    private static String normalize(String label) {
        return Normalizer.normalize(label.strip(), Normalizer.Form.NFC)
            .toLowerCase(Locale.ROOT).replaceAll("\\h+", " ");
    }
}
