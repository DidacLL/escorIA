package escoria.core.text;

import escoria.callable.Operation;
import escoria.callable.RuntimeBindings;
import escoria.callable.text.EvidenceRequest;
import escoria.callable.text.EvidenceResult;
import escoria.callable.text.ExtractEvidence;
import escoria.callable.text.TextPart;
import escoria.callable.text.TextSpan;

import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;

/** Quotes original sentences around the exact answer occurrence located by extractive QA. */
public final class ContextualQuotation extends Operation<EvidenceRequest, EvidenceResult> implements ExtractEvidence {
    public ContextualQuotation(RuntimeBindings bindings) {
        super(bindings);
    }

    @Override
    protected EvidenceResult execute(EvidenceRequest input) throws Exception {
        var answers = operations().require("text.extract.qa", ExtractEvidence.class).call(input);
        if (answers.spans().isEmpty()) return answers;

        var bySource = new HashMap<String, List<TextSpan>>();
        for (var answer : answers.spans()) {
            bySource.computeIfAbsent(answer.sourceId(), ignored -> new ArrayList<>()).add(answer);
        }

        var result = new ArrayList<TextSpan>();
        var sentences = BreakIterator.getSentenceInstance(Locale.ROOT);
        for (var source : input.sources()) {
            var located = bySource.remove(source.sourceId());
            if (located == null) continue;
            sentences.setText(source.text());
            var quotations = new TreeSet<>(TextOperations.OFFSETS);
            for (var answer : located) {
                quotations.add(enclose(source, answer, sentences));
            }
            result.addAll(quotations);
        }
        if (!bySource.isEmpty() || result.size() > input.maxMatches()) {
            throw new IllegalStateException("Extractive QA returned spans outside the requested sources or result bound");
        }
        return new EvidenceResult(result);
    }

    private static TextSpan enclose(TextPart source, TextSpan answer, BreakIterator sentences) {
        var text = source.text();
        int from = answer.start();
        int to = answer.end();
        if (from < 0 || from >= to || to > text.length()
                || !TextOperations.boundary(text, from) || !TextOperations.boundary(text, to)
                || answer.text().length() != to - from
                || !text.regionMatches(from, answer.text(), 0, to - from)) {
            throw new IllegalStateException("Extractive QA returned a span that differs from its original source");
        }
        int start = sentences.isBoundary(from) ? from : sentences.preceding(from);
        int end = sentences.isBoundary(to) ? to : sentences.following(to);
        // Keep the entire answer, including any whitespace it contains.
        while (start < from && Character.isWhitespace(text.codePointAt(start))) {
            start += Character.charCount(text.codePointAt(start));
        }
        while (end > to && Character.isWhitespace(text.codePointBefore(end))) {
            end -= Character.charCount(text.codePointBefore(end));
        }
        return TextOperations.span(source, start, end);
    }
}
