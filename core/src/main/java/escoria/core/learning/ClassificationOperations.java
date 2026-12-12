package escoria.core.learning;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import escoria.callable.Operation;
import escoria.callable.RuntimeBindings;
import escoria.callable.learning.*;
import escoria.core.Settings;
import escoria.core.semantic.LexicalText;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

public final class ClassificationOperations {
    public static final String NEAREST = "nearestClassification";
    public static final String NB = "naiveBayesClassification";

    private ClassificationOperations() {}

    public static void registerSettings(Settings settings) {
        var json = JsonNodeFactory.instance;
        settings.register(NEAREST, "nearest-classification.json", json.objectNode().put("minimum", 0).put("margin", 0),
                true, saved -> assess(saved, List.of("minimum", "margin"), 1));
        settings.register(NB, "naive-bayes-classification.json", json.objectNode().put("minimumLogLead", 0),
                true, saved -> assess(saved, List.of("minimumLogLead"), Double.MAX_VALUE));
    }

    private static Settings.Assessment assess(JsonNode saved, List<String> fields, double maximum) {
        if (saved.isObject() && saved.size() == fields.size() && fields.stream().allMatch(field -> {
            var value = saved.path(field);
            return value.isNumber() && value.doubleValue() >= 0 && value.doubleValue() <= maximum;
        })) return new Settings.Assessment(saved, List.of());
        return new Settings.Assessment(JsonNodeFactory.instance.nullNode(), List.of("Invalid thresholds: " + fields));
    }

    private static JsonNode thresholds(Settings settings, String group) {
        var value = settings.effective(group);
        if (!value.isObject()) throw new IllegalArgumentException("Invalid settings for " + group);
        return value;
    }

    private static void validate(LabeledText example) {
        if (example.label().isBlank() || example.text().isBlank()) {
            throw new IllegalArgumentException("Each example requires a nonblank label and text");
        }
    }

    public static final class Nearest extends Operation<ClassifyExamplesRequest, Classification> implements ClassifyExamples {
        private final Settings settings;
        public Nearest(RuntimeBindings bindings, Settings settings) { super(bindings); this.settings = settings; }

        @Override
        protected Classification execute(ClassifyExamplesRequest input) {
            var policy = thresholds(settings, NEAREST);
            var query = LexicalText.terms(input.text());
            var scores = new TreeMap<String, Double>();
            for (var example : input.examples()) {
                validate(example);
                var terms = LexicalText.terms(example.text());
                double score = query.isEmpty() || terms.isEmpty() ? 0 : LexicalText.jaccard(query, terms);
                scores.merge(example.label(), score, Math::max);
            }
            return winner(scores, Math.max(Math.nextUp(0.0), policy.get("minimum").doubleValue()),
                    policy.get("margin").doubleValue(), 1e-12);
        }
    }

    private record Counts(long documents, Map<String, Long> terms) {}

    private static NbModel fit(List<LabeledText> examples) {
        var labels = new TreeMap<String, Counts>();
        for (var example : examples) {
            validate(example);
            var previous = labels.getOrDefault(example.label(), new Counts(0, new TreeMap<>()));
            for (var token : LexicalText.tokens(example.text())) previous.terms().merge(token, 1L, Math::addExact);
            labels.put(example.label(), new Counts(Math.incrementExact(previous.documents()), previous.terms()));
        }
        var result = new ArrayList<NbLabel>();
        labels.forEach((label, counts) -> result.add(new NbLabel(label, counts.documents(), counts.terms())));
        return new NbModel(result);
    }

    private static Classification classify(String text, NbModel model, double lead) {
        var labels = new TreeMap<String, NbLabel>();
        var termTotals = new HashMap<String, Long>();
        var vocabulary = new java.util.HashSet<String>();
        long documents = 0;
        for (var label : model.labels()) {
            if (label.label().isBlank() || label.documentCount() <= 0 || labels.putIfAbsent(label.label(), label) != null) {
                throw new IllegalArgumentException("Invalid or duplicate fitted label: " + label.label());
            }
            documents = Math.addExact(documents, label.documentCount());
            long total = 0;
            for (var term : label.termCounts().entrySet()) {
                if (term.getValue() <= 0 || !LexicalText.tokens(term.getKey()).equals(List.of(term.getKey()))) {
                    throw new IllegalArgumentException("Invalid fitted term: " + term.getKey());
                }
                vocabulary.add(term.getKey());
                total = Math.addExact(total, term.getValue());
            }
            termTotals.put(label.label(), total);
        }
        var tokens = new TreeMap<String, Long>();
        for (String token : LexicalText.tokens(text)) {
            if (vocabulary.contains(token)) tokens.merge(token, 1L, Math::addExact);
        }
        if (tokens.isEmpty()) return new Classification(Optional.empty());

        var scores = new TreeMap<String, Double>();
        for (var label : labels.values()) {
            double score = Math.log(label.documentCount()) - Math.log(documents);
            double denominator = Math.log((double) termTotals.get(label.label()) + vocabulary.size());
            for (var token : tokens.entrySet()) {
                score += token.getValue() * (Math.log((double) label.termCounts().getOrDefault(token.getKey(), 0L) + 1)
                        - denominator);
            }
            if (!Double.isFinite(score)) throw new ArithmeticException("Nonfinite score for " + label.label());
            scores.put(label.label(), score);
        }
        return winner(scores, Double.NEGATIVE_INFINITY, lead, 1e-9);
    }

    private static Classification winner(Map<String, Double> scores, double minimum, double margin, double tie) {
        String best = null;
        double first = Double.NEGATIVE_INFINITY;
        double second = Double.NEGATIVE_INFINITY;
        for (var score : scores.entrySet()) {
            if (score.getValue() > first) {
                second = first;
                first = score.getValue();
                best = score.getKey();
            } else {
                second = Math.max(second, score.getValue());
            }
        }
        double lead = first - second;
        return new Classification(first >= minimum && lead > tie && lead >= margin
                ? Optional.ofNullable(best) : Optional.empty());
    }

    public static final class Fit extends Operation<FitNbRequest, NbModel> {
        public Fit(RuntimeBindings bindings) { super(bindings); }
        @Override protected NbModel execute(FitNbRequest input) { return fit(input.examples()); }
    }

    public static final class Fitted extends Operation<ClassifyNbRequest, Classification> {
        private final Settings settings;
        public Fitted(RuntimeBindings bindings, Settings settings) { super(bindings); this.settings = settings; }
        @Override protected Classification execute(ClassifyNbRequest input) {
            return classify(input.text(), input.model(), thresholds(settings, NB).get("minimumLogLead").doubleValue());
        }
    }

    public static final class FromExamples extends Operation<ClassifyExamplesRequest, Classification> implements ClassifyExamples {
        private final Settings settings;
        public FromExamples(RuntimeBindings bindings, Settings settings) { super(bindings); this.settings = settings; }
        @Override protected Classification execute(ClassifyExamplesRequest input) {
            return classify(input.text(), fit(input.examples()), thresholds(settings, NB).get("minimumLogLead").doubleValue());
        }
    }
}
