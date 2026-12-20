package escoria.operations.evidence;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.EvidenceJudge;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/** Uses explicit numeric facts and comparisons, and recognizes a verbatim restatement. */
public class ExplicitEvidenceJudge extends Operation<EvidenceJudge.Input, EvidenceJudge.Result> implements EvidenceJudge {

    private static final String QUANTITY = "(?<value>[+-]?\\d+(?:\\.\\d+)?)\\h*(?<unit>[%\\p{L}][%\\p{L}\\p{N}/°²³-]*)?";
    private static final String KEY = "\\h*(?<key>[^:=<>!\\r\\n]+?)\\h*";
    private static final Pattern FACT = Pattern.compile("^" + KEY + "[:=]\\h*" + QUANTITY + "\\h*$");
    private static final Pattern COMPARISON = Pattern.compile(
        "^" + KEY + "(?<operator>==|!=|>=|<=|=|>|<)\\h*" + QUANTITY + "\\h*$"
    );

    public ExplicitEvidenceJudge(Core core) {
        super(core);
    }

    @Override
    public Result execute(Input input, Consumer<Result> output) {
        if (input.premise() == null || input.hypothesis() == null
            || input.premise().isBlank() || input.hypothesis().isBlank()) {
            return unresolved("A premise and hypothesis are required.");
        }

        String hypothesis = input.hypothesis().strip();
        if (input.premise().strip().equals(hypothesis)) {
            return new Result(Verdict.SUPPORTED, null, "The hypothesis repeats the premise.");
        }

        var comparison = COMPARISON.matcher(hypothesis);
        if (!comparison.matches()) {
            return unresolved("Expected a numeric comparison such as duration <= 30 min.");
        }

        String key = normalizeKey(comparison.group("key"));
        String unit = comparison.group("unit");
        BigDecimal observed = null;
        for (String line : input.premise().lines().toList()) {
            var fact = FACT.matcher(line);
            if (!fact.matches() || !key.equals(normalizeKey(fact.group("key")))) {
                continue;
            }
            if (!Objects.equals(unit, fact.group("unit"))) {
                return unresolved("The evidence and comparison use different units.");
            }
            var value = new BigDecimal(fact.group("value"));
            if (observed != null && observed.compareTo(value) != 0) {
                return unresolved("The premise supplies conflicting values for this field.");
            }
            observed = value;
        }
        if (observed == null) {
            return unresolved("The premise does not establish a numeric value for this field.");
        }

        BigDecimal bound = new BigDecimal(comparison.group("value"));
        int order = observed.compareTo(bound);
        String operator = comparison.group("operator");
        boolean supported = switch (operator) {
            case "=", "==" -> order == 0;
            case "!=" -> order != 0;
            case ">" -> order > 0;
            case ">=" -> order >= 0;
            case "<" -> order < 0;
            case "<=" -> order <= 0;
            default -> throw new IllegalStateException("Unsupported relation: " + operator);
        };
        return new Result(supported ? Verdict.SUPPORTED : Verdict.CONTRADICTED, null,
            "The premise gives " + key + " = " + observed.toPlainString() + (unit == null ? "" : " " + unit) + ".");
    }

    /** Indicates that this method owns the interpretation of a structured numeric hypothesis. */
    public static boolean handlesComparison(String hypothesis) {
        return hypothesis != null && COMPARISON.matcher(hypothesis.strip()).matches();
    }

    private static Result unresolved(String explanation) {
        return new Result(Verdict.UNRESOLVED, null, explanation);
    }

    private static String normalizeKey(String key) {
        return key.strip().toLowerCase(Locale.ROOT).replaceAll("\\h+", " ");
    }
}
