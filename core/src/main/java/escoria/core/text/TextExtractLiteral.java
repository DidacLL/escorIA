package escoria.core.text;

import escoria.callable.Operation;
import escoria.callable.RuntimeBindings;
import escoria.callable.text.EvidenceRequest;
import escoria.callable.text.EvidenceResult;
import escoria.callable.text.ExtractEvidence;

import java.util.regex.Pattern;

/** Unicode case-insensitive literal phrase evidence extraction. */
final class TextExtractLiteral extends Operation<EvidenceRequest, EvidenceResult> implements ExtractEvidence {
    TextExtractLiteral(RuntimeBindings bindings) {
        super(bindings);
    }

    @Override
    protected EvidenceResult execute(EvidenceRequest input) {
        TextValidation.requireInput(input, "request");
        TextValidation.validateSources(input.sources());
        TextValidation.requireNonBlankUnicode(input.criterion(), "criterion");
        TextValidation.requirePositive(input.maxMatches(), "maxMatches");

        Pattern pattern = Pattern.compile(
                Pattern.quote(input.criterion()),
                Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
        return TextExtractRegex.extractMatches(input.sources(), pattern, 0, input.maxMatches());
    }
}
