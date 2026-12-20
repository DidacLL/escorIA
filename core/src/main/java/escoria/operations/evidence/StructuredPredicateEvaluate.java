package escoria.operations.evidence;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Operation;
import escoria.families.EvidenceEvaluate;
import escoria.toolkit.TextProcessing;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deterministic typed evaluation of structured facts against a {@link PredicateSpec}.
 *
 * <p>Performs zero prose parsing during evaluation; incompatible kinds, missing facts,
 * mismatched or partially absent units, and unsupported kind/operator combinations return
 * {@link EvidenceEvaluate.Verdict#UNRESOLVED}.
 */
@Describe(title = "Evaluate Structured Predicate", value = "Deterministically evaluates typed facts (numbers with units, booleans, dates, text) against a structured predicate.")
public class StructuredPredicateEvaluate
    extends Operation<StructuredPredicateEvaluate.Input, StructuredPredicateEvaluate.Result> {

    private static final Pattern NUMBER_SUFFIX_UNIT = Pattern.compile(
        "^([+-]?(?:\\d{1,3}(?:,\\d{3})+|\\d+)(?:\\.\\d+)?)\\s*(.*)$"
    );
    private static final Pattern CURRENCY_PREFIX_NUMBER = Pattern.compile(
        "^([$€£¥])\\s*([+-]?(?:\\d{1,3}(?:,\\d{3})+|\\d+)(?:\\.\\d+)?)$"
    );
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    public enum Kind { NUMBER, TEXT, BOOLEAN, TEMPORAL }

    public record TypedValue(
        Kind kind,
        Double numberValue,
        String unit,
        String textValue,
        Boolean booleanValue,
        String temporalValue
    ) {
        public static TypedValue number(double value, String unit) {
            if (!Double.isFinite(value)) {
                throw new IllegalArgumentException("Number value must be finite.");
            }
            String cleanUnit = (unit == null || unit.isBlank()) ? null : unit.strip();
            return new TypedValue(Kind.NUMBER, value, cleanUnit, null, null, null);
        }

        public static TypedValue text(String value) {
            if (value == null) {
                throw new IllegalArgumentException("Text value must not be null.");
            }
            return new TypedValue(Kind.TEXT, null, null, value, null, null);
        }

        public static TypedValue bool(boolean value) {
            return new TypedValue(Kind.BOOLEAN, null, null, null, value, null);
        }

        public static TypedValue temporal(String isoTemporal) {
            if (isoTemporal == null || isoTemporal.isBlank()) {
                throw new IllegalArgumentException("Temporal value must not be blank.");
            }
            return new TypedValue(Kind.TEMPORAL, null, null, null, null, isoTemporal.strip());
        }

        public static TypedValue parse(String raw, Kind hint, String defaultUnit) {
            if (raw == null || raw.isBlank() || hint == null) {
                throw new IllegalArgumentException("Raw value and kind hint are required.");
            }
            String trimmed = raw.strip();
            return switch (hint) {
                case TEXT -> text(trimmed);
                case BOOLEAN -> switch (trimmed.toLowerCase(Locale.ROOT)) {
                    case "true", "yes" -> bool(true);
                    case "false", "no" -> bool(false);
                    default -> throw new IllegalArgumentException("Invalid boolean value: " + raw);
                };
                case TEMPORAL -> {
                    ParsedTemporal parsed = parseTemporal(trimmed);
                    if (parsed == null) {
                        throw new IllegalArgumentException("Invalid ISO-8601 temporal value: " + raw);
                    }
                    yield temporal(parsed.instant != null ? parsed.instant.toString() : parsed.localDate.toString());
                }
                case NUMBER -> parseNumber(trimmed, defaultUnit);
            };
        }

        private static TypedValue parseNumber(String trimmed, String defaultUnit) {
            Matcher prefixMatcher = CURRENCY_PREFIX_NUMBER.matcher(trimmed);
            if (prefixMatcher.matches()) {
                String unit = prefixMatcher.group(1);
                double number = parseFiniteDouble(prefixMatcher.group(2));
                return number(number, unit);
            }

            Matcher suffixMatcher = NUMBER_SUFFIX_UNIT.matcher(trimmed);
            if (!suffixMatcher.matches()) {
                throw new IllegalArgumentException("Invalid numeric value: " + trimmed);
            }
            double number = parseFiniteDouble(suffixMatcher.group(1));
            String extractedUnit = suffixMatcher.group(2);
            String resolvedUnit = (extractedUnit != null && !extractedUnit.isBlank())
                ? extractedUnit.strip()
                : ((defaultUnit != null && !defaultUnit.isBlank()) ? defaultUnit.strip() : null);
            return number(number, resolvedUnit);
        }

        private static double parseFiniteDouble(String token) {
            double value = Double.parseDouble(token.replace(",", ""));
            if (!Double.isFinite(value)) {
                throw new IllegalArgumentException("Numeric value must be finite: " + token);
            }
            return value;
        }
    }

    public enum Operator { EQ, NE, LT, LE, GT, GE, IN, CONTAINS }

    public record PredicateSpec(
        String factKey,
        Operator operator,
        TypedValue target,
        List<TypedValue> values
    ) {}

    public record Fact(String key, TypedValue value) {}

    public record Input(List<Fact> facts, PredicateSpec predicate) {
        public static Input of(Map<String, TypedValue> facts, PredicateSpec predicate) {
            if (facts == null || facts.isEmpty()) {
                return new Input(List.of(), predicate);
            }
            List<Fact> factList = facts.entrySet().stream()
                .map(entry -> new Fact(entry.getKey(), entry.getValue()))
                .toList();
            return new Input(factList, predicate);
        }
    }

    public record Result(EvidenceEvaluate.Verdict verdict, String explanation) {}

    private record ParsedTemporal(Instant instant, LocalDate localDate) {
        boolean sameGranularity(ParsedTemporal other) {
            return (this.instant != null) == (other.instant != null);
        }

        int compareTo(ParsedTemporal other) {
            return instant != null
                ? instant.compareTo(other.instant)
                : localDate.compareTo(other.localDate);
        }
    }

    public StructuredPredicateEvaluate(Core core) {
        super(core);
    }

    @Override
    protected Result execute(Input input, Consumer<Result> output) {
        Objects.requireNonNull(input, "input");
        PredicateSpec predicate = input.predicate();
        if (predicate == null || predicate.factKey() == null || predicate.factKey().isBlank()
            || predicate.operator() == null) {
            return unresolved("Missing predicate specification.");
        }
        if (input.facts() == null) {
            return unresolved("No facts provided for key '" + predicate.factKey() + "'.");
        }

        TypedValue factValue = null;
        boolean foundFact = false;
        for (Fact fact : input.facts()) {
            if (fact != null && predicate.factKey().equals(fact.key())) {
                if (foundFact) {
                    return unresolved("Ambiguous duplicate fact for key '" + predicate.factKey() + "'.");
                }
                factValue = fact.value();
                foundFact = true;
            }
        }
        if (!foundFact || factValue == null || factValue.kind() == null) {
            return unresolved("Missing or null fact for key '" + predicate.factKey() + "'.");
        }

        if (predicate.operator() == Operator.IN) {
            return evaluateIn(predicate.factKey(), factValue, predicate.values());
        }

        TypedValue target = predicate.target();
        if (target == null || target.kind() == null) {
            return unresolved("Missing target value for predicate on '" + predicate.factKey() + "'.");
        }
        if (factValue.kind() != target.kind()) {
            return unresolved("Incompatible kinds: fact is " + factValue.kind()
                + " but target is " + target.kind() + ".");
        }

        return switch (factValue.kind()) {
            case NUMBER -> evaluateNumber(predicate.factKey(), predicate.operator(), factValue, target);
            case TEXT -> evaluateText(predicate.factKey(), predicate.operator(), factValue, target);
            case BOOLEAN -> evaluateBoolean(predicate.factKey(), predicate.operator(), factValue, target);
            case TEMPORAL -> evaluateTemporal(predicate.factKey(), predicate.operator(), factValue, target);
        };
    }

    private static Result evaluateIn(String key, TypedValue fact, List<TypedValue> candidates) {
        if (candidates == null || candidates.isEmpty()) {
            return unresolved("Missing candidate list for IN predicate on '" + key + "'.");
        }
        boolean matched = false;
        for (TypedValue candidate : candidates) {
            if (candidate == null || candidate.kind() == null) {
                return unresolved("Candidate list for IN contains null value.");
            }
            if (candidate.kind() != fact.kind()) {
                return unresolved("Incompatible kind in IN candidate list: "
                    + candidate.kind() + " vs " + fact.kind() + ".");
            }
            Result single = switch (fact.kind()) {
                case NUMBER -> evaluateNumber(key, Operator.EQ, fact, candidate);
                case TEXT -> evaluateText(key, Operator.EQ, fact, candidate);
                case BOOLEAN -> evaluateBoolean(key, Operator.EQ, fact, candidate);
                case TEMPORAL -> evaluateTemporal(key, Operator.EQ, fact, candidate);
            };
            if (single.verdict() == EvidenceEvaluate.Verdict.UNRESOLVED) {
                return single;
            }
            if (single.verdict() == EvidenceEvaluate.Verdict.SUPPORTED) {
                matched = true;
            }
        }
        return matched
            ? supported("Fact '" + key + "' matched IN candidate set.")
            : contradicted("Fact '" + key + "' did not match IN candidate set.");
    }

    private static Result evaluateNumber(String key, Operator op, TypedValue fact, TypedValue target) {
        if (op == Operator.CONTAINS) {
            return unresolved("Operator CONTAINS is not supported for NUMBER.");
        }
        Double left = fact.numberValue();
        Double right = target.numberValue();
        if (left == null || right == null || !Double.isFinite(left) || !Double.isFinite(right)) {
            return unresolved("Numeric fact and target must be non-null finite numbers.");
        }
        String leftUnit = normalizeUnit(fact.unit());
        String rightUnit = normalizeUnit(target.unit());
        if (!Objects.equals(leftUnit, rightUnit)) {
            return unresolved("Unit mismatch for '" + key + "': '"
                + displayUnit(fact.unit()) + "' vs '" + displayUnit(target.unit()) + "'.");
        }
        int cmp = Double.compare(left + 0.0, right + 0.0);
        boolean holds = switch (op) {
            case EQ -> cmp == 0;
            case NE -> cmp != 0;
            case LT -> cmp < 0;
            case LE -> cmp <= 0;
            case GT -> cmp > 0;
            case GE -> cmp >= 0;
            default -> throw new IllegalStateException("Unexpected operator: " + op);
        };
        return verdict(holds, key + " " + op + " " + right + (rightUnit == null ? "" : " " + rightUnit));
    }

    private static Result evaluateText(String key, Operator op, TypedValue fact, TypedValue target) {
        if (op != Operator.EQ && op != Operator.NE && op != Operator.CONTAINS) {
            return unresolved("Operator " + op + " is not supported for TEXT.");
        }
        if (fact.textValue() == null || target.textValue() == null) {
            return unresolved("Text fact and target must be non-null.");
        }
        String left = normalizeText(fact.textValue());
        String right = normalizeText(target.textValue());
        if (op == Operator.CONTAINS && right.isEmpty()) {
            return unresolved("CONTAINS target must not be blank.");
        }
        boolean holds = switch (op) {
            case EQ -> left.equals(right);
            case NE -> !left.equals(right);
            case CONTAINS -> left.contains(right);
            default -> throw new IllegalStateException("Unexpected operator: " + op);
        };
        return verdict(holds, key + " " + op + " '" + target.textValue() + "'");
    }

    private static Result evaluateBoolean(String key, Operator op, TypedValue fact, TypedValue target) {
        if (op != Operator.EQ && op != Operator.NE) {
            return unresolved("Operator " + op + " is not supported for BOOLEAN.");
        }
        if (fact.booleanValue() == null || target.booleanValue() == null) {
            return unresolved("Boolean fact and target must be non-null.");
        }
        boolean holds = op == Operator.EQ
            ? fact.booleanValue().equals(target.booleanValue())
            : !fact.booleanValue().equals(target.booleanValue());
        return verdict(holds, key + " " + op + " " + target.booleanValue());
    }

    private static Result evaluateTemporal(String key, Operator op, TypedValue fact, TypedValue target) {
        if (op == Operator.CONTAINS) {
            return unresolved("Operator CONTAINS is not supported for TEMPORAL.");
        }
        ParsedTemporal left = parseTemporal(fact.temporalValue());
        ParsedTemporal right = parseTemporal(target.temporalValue());
        if (left == null || right == null) {
            return unresolved("Invalid temporal value for '" + key + "'.");
        }
        if (!left.sameGranularity(right)) {
            return unresolved("Temporal granularity mismatch for '" + key + "' (date vs instant).");
        }
        int cmp = left.compareTo(right);
        boolean holds = switch (op) {
            case EQ -> cmp == 0;
            case NE -> cmp != 0;
            case LT -> cmp < 0;
            case LE -> cmp <= 0;
            case GT -> cmp > 0;
            case GE -> cmp >= 0;
            default -> throw new IllegalStateException("Unexpected operator: " + op);
        };
        return verdict(holds, key + " " + op + " " + target.temporalValue());
    }

    private static ParsedTemporal parseTemporal(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.strip();
        try {
            return new ParsedTemporal(Instant.parse(trimmed), null);
        } catch (DateTimeParseException ignored) {
            // Try offset datetime or local date below.
        }
        try {
            return new ParsedTemporal(OffsetDateTime.parse(trimmed).toInstant(), null);
        } catch (DateTimeParseException ignored) {
            // Try local date below.
        }
        try {
            return new ParsedTemporal(null, LocalDate.parse(trimmed));
        } catch (DateTimeParseException ignored) {
            return null;
        }
    }

    private static String normalizeUnit(String unit) {
        if (unit == null || unit.isBlank()) {
            return null;
        }
        return unit.strip().toLowerCase(Locale.ROOT);
    }

    private static String displayUnit(String unit) {
        return (unit == null || unit.isBlank()) ? "<none>" : unit.strip();
    }

    private static String normalizeText(String text) {
        return WHITESPACE.matcher(TextProcessing.normalize(text).strip()).replaceAll(" ");
    }

    private static Result verdict(boolean holds, String summary) {
        return holds
            ? supported("Satisfied: " + summary)
            : contradicted("Failed: " + summary);
    }

    private static Result supported(String explanation) {
        return new Result(EvidenceEvaluate.Verdict.SUPPORTED, explanation);
    }

    private static Result contradicted(String explanation) {
        return new Result(EvidenceEvaluate.Verdict.CONTRADICTED, explanation);
    }

    private static Result unresolved(String explanation) {
        return new Result(EvidenceEvaluate.Verdict.UNRESOLVED, explanation);
    }
}
