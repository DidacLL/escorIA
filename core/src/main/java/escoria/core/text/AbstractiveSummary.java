package escoria.core.text;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import escoria.callable.Operation;
import escoria.callable.RuntimeBindings;
import escoria.callable.text.ReformulateText;
import escoria.callable.text.ReformulationRequest;
import escoria.callable.text.SummarizeText;
import escoria.callable.text.SummaryRequest;
import escoria.callable.text.SummaryResult;
import escoria.core.Settings;

import java.util.List;

public final class AbstractiveSummary extends Operation<SummaryRequest, SummaryResult> implements SummarizeText {
    private static final String GROUP = "text.summarize.abstractive";
    private static final String EXTRACTIVE = "text.summarize.extractive";
    private final Settings settings;

    public AbstractiveSummary(RuntimeBindings bindings, Settings settings) {
        super(bindings);
        this.settings = settings;
        var defaults = JsonNodeFactory.instance.objectNode().putNull("purpose").put("materialChars", 1024);
        settings.register(GROUP, GROUP + ".json", defaults, false, AbstractiveSummary::assess);
    }

    private static Settings.Assessment assess(JsonNode saved) {
        var purpose = saved.path("purpose");
        var budget = saved.path("materialChars");
        if ((purpose.isNull() || purpose.isTextual() && !purpose.textValue().isBlank())
                && budget.isIntegralNumber() && budget.canConvertToInt() && budget.intValue() > 0) {
            return new Settings.Assessment(saved, List.of());
        }
        return new Settings.Assessment(JsonNodeFactory.instance.nullNode(),
                List.of("Expected a wording purpose or null and a positive materialChars"));
    }

    public String unavailableReason() {
        var config = settings.assessed(GROUP);
        if (!config.problems().isEmpty()) return String.join(", ", config.problems());
        if (!config.effective().path("purpose").isTextual()) return "Configure a purpose for expressing the selected material";
        try {
            operations().require(EXTRACTIVE, SummarizeText.class);
            operations().preferred(ReformulateText.class);
            return null;
        } catch (IllegalArgumentException unavailable) {
            return unavailable.getMessage();
        }
    }

    @Override
    protected SummaryResult execute(SummaryRequest input) throws Exception {
        if (input.maxChars() <= 0) throw new IllegalArgumentException("Expected a positive result bound");
        var config = settings.effective(GROUP);
        var purpose = config.path("purpose");
        if (!purpose.isTextual()) throw new IllegalArgumentException("No valid summary wording purpose configured");
        var selected = operations().require(EXTRACTIVE, SummarizeText.class).call(
                new SummaryRequest(input.sources(), input.focus(), input.languageTag(), config.get("materialChars").intValue()));
        if (selected.text().isEmpty()) return new SummaryResult("", List.of());

        var wording = operations().preferred(ReformulateText.class).call(
                new ReformulationRequest(selected.text(), purpose.textValue(), input.languageTag(), input.maxChars())).text();
        TextOperations.validateText(wording);
        if (wording.length() > input.maxChars()) throw new IllegalStateException("Summary wording exceeds the requested character bound");
        var excerpts = selected.excerpts().stream().filter(span -> wording.contains(span.text())).toList();
        return new SummaryResult(wording, excerpts);
    }
}
