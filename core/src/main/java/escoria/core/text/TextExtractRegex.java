package escoria.core.text;

import escoria.callable.Operation;
import escoria.callable.RuntimeBindings;
import escoria.callable.text.EvidenceResult;
import escoria.callable.text.PatternExtractionRequest;
import escoria.callable.text.TextPart;
import escoria.callable.text.TextSpan;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/** Compiled Java regex source extraction with UTF-16 span and surrogate-boundary guarantees. */
final class TextExtractRegex extends Operation<PatternExtractionRequest, EvidenceResult> {
    TextExtractRegex(RuntimeBindings bindings) {
        super(bindings);
    }

    @Override
    protected EvidenceResult execute(PatternExtractionRequest input) {
        TextValidation.requireInput(input, "request");
        TextValidation.validateSources(input.sources());
        TextValidation.requireWellFormedUnicode(input.regex(), "regex");
        TextValidation.requirePositive(input.maxMatches(), "maxMatches");

        final Pattern pattern;
        try {
            pattern = Pattern.compile(input.regex());
        } catch (PatternSyntaxException e) {
            throw new IllegalArgumentException("Invalid regex pattern: " + e.getMessage(), e);
        }

        int groupCount = pattern.matcher("").groupCount();
        if (input.captureGroup() < 0 || input.captureGroup() > groupCount) {
            throw new IllegalArgumentException(
                    "captureGroup " + input.captureGroup() + " out of range 0.." + groupCount);
        }

        return extractMatches(input.sources(), pattern, input.captureGroup(), input.maxMatches());
    }

    static EvidenceResult extractMatches(
            List<TextPart> sources, Pattern pattern, int captureGroup, int maxMatches) {
        Set<TextSpan> seen = new LinkedHashSet<>();
        Map<String, Integer> partOrder = new HashMap<>(sources.size() * 2);
        for (int partIndex = 0; partIndex < sources.size(); partIndex++) {
            TextPart part = sources.get(partIndex);
            partOrder.put(part.sourceId(), partIndex);
            if (seen.size() >= maxMatches) {
                continue;
            }
            String text = part.text();
            Matcher matcher = pattern.matcher(text);
            while (matcher.find()) {
                int start = matcher.start(captureGroup);
                int end = matcher.end(captureGroup);
                if (start < 0 || end <= start) {
                    continue;
                }
                if (!TextValidation.isSurrogateBoundary(text, start)
                        || !TextValidation.isSurrogateBoundary(text, end)) {
                    continue;
                }
                TextSpan span = new TextSpan(part.sourceId(), start, end, text.substring(start, end));
                if (seen.add(span) && seen.size() >= maxMatches) {
                    break;
                }
            }
        }
        List<TextSpan> ordered = new ArrayList<>(seen);
        ordered.sort(Comparator
                .comparingInt((TextSpan s) -> partOrder.get(s.sourceId()))
                .thenComparingInt(TextSpan::start)
                .thenComparingInt(TextSpan::end));
        return new EvidenceResult(List.copyOf(ordered));
    }
}
