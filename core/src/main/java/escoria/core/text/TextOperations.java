package escoria.core.text;

import escoria.callable.RuntimeBindings;
import escoria.callable.text.EvidenceRequest;
import escoria.callable.text.EvidenceResult;
import escoria.callable.text.LineFormatRequest;
import escoria.callable.text.PatternExtractionRequest;
import escoria.callable.text.ReformulationRequest;
import escoria.callable.text.ReformulationResult;
import escoria.callable.text.SummaryRequest;
import escoria.callable.text.SummaryResult;
import escoria.core.Operations;
import escoria.core.Settings;

import java.util.Objects;
import java.util.function.Consumer;

/** Registrar for Plan D text transformation Operations (7 Operations across 3 families). */
public final class TextOperations {
    private TextOperations() {}

    public static void register(
            Consumer<Operations.Entry<?, ?>> register,
            RuntimeBindings bindings,
            Settings settings,
            QwenLocalGenerator qwen) {
        Objects.requireNonNull(register, "register");
        Objects.requireNonNull(bindings, "bindings");
        Objects.requireNonNull(settings, "settings");
        String qwenUnavailable = qwen == null
                ? "Qwen local generator is not configured"
                : qwen.unavailabilityReason().orElse(null);

        register.accept(new Operations.Entry<>(
                "text.extract.regex",
                "Extract pattern spans",
                "Extract UTF-16 source spans matching a compiled Java regular expression and capture group.",
                PatternExtractionRequest.class,
                EvidenceResult.class,
                new TextExtractRegex(bindings)));

        register.accept(new Operations.Entry<>(
                "text.extract.literal",
                "Extract literal evidence",
                "Extract exact case-insensitive Unicode literal spans from source text parts.",
                EvidenceRequest.class,
                EvidenceResult.class,
                new TextExtractLiteral(bindings)));

        register.accept(new Operations.Entry<>(
                "text.extract.qwen",
                "Extract evidence with local Qwen",
                "Extract source-grounded candidate quotes using the optional local Qwen llama.cpp server.",
                EvidenceRequest.class,
                EvidenceResult.class,
                new TextExtractQwen(bindings, qwen),
                qwenUnavailable));

        register.accept(new Operations.Entry<>(
                "text.summarize.extractive",
                "Extractive summary",
                "Select and order complete source sentences using locale-aware BreakIterator segmentation and lexical scoring.",
                SummaryRequest.class,
                SummaryResult.class,
                new TextSummarizeExtractive(bindings, settings)));

        register.accept(new Operations.Entry<>(
                "text.summarize.qwen",
                "Summarize with local Qwen",
                "Generate a bounded same-language abstractive summary using the optional local Qwen llama.cpp server.",
                SummaryRequest.class,
                SummaryResult.class,
                new TextSummarizeQwen(bindings, qwen),
                qwenUnavailable));

        register.accept(new Operations.Entry<>(
                "text.reformulate.lines",
                "Format lines",
                "Strip blank lines and format lines as bullets, numbered items, or a single paragraph.",
                LineFormatRequest.class,
                ReformulationResult.class,
                new TextReformulateLines(bindings)));

        register.accept(new Operations.Entry<>(
                "text.reformulate.qwen",
                "Reformulate with local Qwen",
                "Rewrite supplied text in the same language within maxChars using the optional local Qwen llama.cpp server.",
                ReformulationRequest.class,
                ReformulationResult.class,
                new TextReformulateQwen(bindings, qwen),
                qwenUnavailable));
    }
}
