package escoria.core;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import escoria.callable.Operation;
import escoria.callable.RuntimeBindings;
import escoria.callable.text.ReformulateText;
import escoria.callable.text.ReformulationRequest;
import escoria.callable.text.ReformulationResult;
import escoria.core.text.ExtractiveText;

import java.util.ArrayList;
import java.util.IllformedLocaleException;
import java.util.List;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

final class RuleReformulation extends Operation<ReformulationRequest, ReformulationResult>
        implements ReformulateText {
    private static final String ID = "text.reformulate.rules";
    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;
    private final Settings settings;

    private RuleReformulation(RuntimeBindings bindings, Settings settings) {
        super(bindings);
        this.settings = settings;
    }

    static void register(Operations operations, RuntimeBindings bindings, Settings settings) {
        settings.register(ID, "reformulation-rules.json", JSON.objectNode().set("rulesByLanguage", JSON.objectNode()),
                false, RuleReformulation::assess);
        operations.register(new Operations.Entry<>(ID, "Reformulate with wording rules",
                "Apply the owner's ordered Java regex replacements for the requested language and purpose.",
                ReformulationRequest.class, ReformulationResult.class, new RuleReformulation(bindings, settings)));
    }

    @Override
    protected ReformulationResult execute(ReformulationRequest input) {
        ExtractiveText.validateText(input.text());
        ExtractiveText.validateText(input.purpose());
        if (input.purpose().isBlank()) throw new IllegalArgumentException("Expected a reformulation purpose");
        String language = ExtractiveText.language(input.languageTag()).toLanguageTag();
        if (input.maxChars() <= 0) throw new IllegalArgumentException("maxChars must be positive");
        if (input.text().isBlank()) return new ReformulationResult("");

        String text = input.text();
        var edits = settings.effective(ID).path("rulesByLanguage").path(language).path(input.purpose());
        for (var edit : edits) {
            text = Pattern.compile(edit.get("pattern").textValue()).matcher(text)
                    .replaceAll(edit.get("replacement").textValue());
        }
        ExtractiveText.validateText(text);
        if (text.isBlank() || text.equals(input.text()) || text.length() > input.maxChars()) {
            return new ReformulationResult("");
        }
        return new ReformulationResult(text);
    }

    private static Settings.Assessment assess(JsonNode saved) {
        var effective = JSON.objectNode();
        var validated = effective.putObject("rulesByLanguage");
        var languages = saved.path("rulesByLanguage");
        if (!languages.isObject()) {
            return new Settings.Assessment(effective, List.of("Expected an object for rulesByLanguage"));
        }

        var problems = new ArrayList<String>();
        for (var language : languages.properties()) {
            try {
                String tag = ExtractiveText.language(language.getKey()).toLanguageTag();
                if (validated.has(tag)) {
                    problems.add("Duplicate language tag after normalization: " + tag);
                } else if (!language.getValue().isObject()) {
                    problems.add("Expected an object of purposes for " + tag);
                } else {
                    var purposes = validated.putObject(tag);
                    for (var purpose : language.getValue().properties()) {
                        try {
                            if (purpose.getKey().isBlank()) throw new IllegalArgumentException("Expected a purpose");
                            validateEdits(purpose.getValue());
                            purposes.set(purpose.getKey(), purpose.getValue());
                        } catch (IllegalArgumentException invalid) {
                            problems.add(tag + " / " + purpose.getKey() + ": " + invalid.getMessage());
                        }
                    }
                }
            } catch (IllformedLocaleException invalid) {
                problems.add("Invalid language tag " + language.getKey() + ": " + invalid.getMessage());
            }
        }
        return new Settings.Assessment(effective, problems);
    }

    private static void validateEdits(JsonNode edits) throws PatternSyntaxException {
        if (!edits.isArray()) throw new IllegalArgumentException("Expected an ordered array of replacements");
        for (var edit : edits) {
            if (!edit.path("pattern").isTextual() || !edit.path("replacement").isTextual()) {
                throw new IllegalArgumentException("Each edit requires a pattern and replacement string");
            }
            Pattern.compile(edit.get("pattern").textValue());
        }
    }
}
