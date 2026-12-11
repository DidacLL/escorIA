package escoria.core.text;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import escoria.callable.semantic.ChoiceResult;
import escoria.callable.semantic.CriterionChoiceRequest;
import escoria.callable.semantic.TextCandidate;
import escoria.callable.text.ReformulationRequest;
import escoria.callable.text.ReformulationResult;
import escoria.core.semantic.LexicalTokens;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;

public final class LanguageComputations {
    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;
    private static final String LABELS = "ABCDEFGH";
    private static final char UNRESOLVED = 'U';
    private static final int GENERATION_TOKENS = 192;
    private static final String CHOOSE = "Choose the single option that meets the criterion using the descriptions. "
            + "Choose U if the answer is unclear, missing, or multiple options meet it. "
            + "For a comparative criterion, choose the uniquely best option.";

    private LanguageComputations() {}

    public static ChoiceResult choose(CriterionChoiceRequest input, LocalLlama resource, double minimumLead)
            throws IOException, InterruptedException {
        var candidates = input.candidates();
        validateModelText(input.criterion());
        LexicalTokens.validateCandidates(input.criterion(), candidates);
        candidates.forEach(candidate -> validateModelText(candidate.text()));
        if (candidates.isEmpty()) return new ChoiceResult(Optional.empty());
        if (candidates.size() > LABELS.length()) {
            throw new IllegalArgumentException("Criterion likelihood accepts at most " + LABELS.length() + " candidates");
        }
        String labels = LABELS.substring(0, candidates.size()) + UNRESOLVED;
        return resource.run(llama -> {
            String options = options(input.criterion(), candidates);
            char choice = winner(llama, CHOOSE + options + "\nU. Unresolved.", labels, minimumLead);
            if (choice == UNRESOLVED) return new ChoiceResult(Optional.empty());

            // Re-label the same alternatives so an unstable order-based decision does not resolve a reference.
            if (candidates.size() > 1) {
                char reversed = winner(llama, CHOOSE + options(input.criterion(), candidates.reversed())
                        + "\nU. Unresolved.", labels, minimumLead);
                if (reversed == UNRESOLVED || LABELS.indexOf(choice) + LABELS.indexOf(reversed) != candidates.size() - 1) {
                    return new ChoiceResult(Optional.empty());
                }
            }
            return new ChoiceResult(Optional.of(candidates.get(LABELS.indexOf(choice)).id()));
        });
    }

    private static String options(String criterion, List<TextCandidate> candidates) {
        var text = new StringBuilder("\nCriterion: ").append(criterion);
        for (int i = 0; i < candidates.size(); i++) {
            text.append('\n').append(LABELS.charAt(i)).append(". ").append(candidates.get(i).text());
        }
        return text.toString();
    }

    private static char winner(LocalLlama llama, String input, String labels, double minimumLead)
            throws IOException, InterruptedException {
        // This is the verified Qwen ChatML completion boundary. Labels only exist within this computation.
        String prompt = "<|im_start|>system\nSelect one label.<|im_end|>\n<|im_start|>user\n" + input
                + "<|im_end|>\n<|im_start|>assistant\n<think>\n\n</think>\n\nLabel:";
        var prefix = tokenize(llama, prompt);
        if (prefix.size() + 1 >= llama.contextTokens()) throw new IllegalArgumentException("Criterion exceeds model context");
        var tokens = new ArrayList<Integer>();
        var seen = new HashSet<Integer>();
        for (int i = 0; i < labels.length(); i++) {
            var full = tokenize(llama, prompt + " " + labels.charAt(i));
            if (full.size() != prefix.size() + 1 || !full.subList(0, prefix.size()).equals(prefix)
                    || !seen.add(full.getLast())) {
                throw new IOException("Model tokenizer cannot represent the private decision labels at the completion boundary");
            }
            tokens.add(full.getLast());
        }
        var body = JSON.objectNode().put("n_predict", 1).put("temperature", 0)
                .put("post_sampling_probs", false).put("cache_prompt", false);
        var promptNode = body.putArray("prompt");
        prefix.forEach(promptNode::add);
        var scores = scores(llama.post("completion", body.put("n_probs", 1024)), seen);
        if (scores.size() != tokens.size()) {
            scores = scores(llama.post("completion", body.put("n_probs", 16384)), seen);
        }
        if (scores.size() != tokens.size()) throw new IOException("Backend omitted assigned decision-token probabilities");

        int best = 0;
        double bestScore = Double.NEGATIVE_INFINITY;
        double runnerUpScore = Double.NEGATIVE_INFINITY;
        for (int index = 0; index < tokens.size(); index++) {
            double value = scores.get(tokens.get(index));
            if (value > bestScore) {
                runnerUpScore = bestScore;
                bestScore = value;
                best = index;
            } else {
                runnerUpScore = Math.max(runnerUpScore, value);
            }
        }
        return bestScore - runnerUpScore >= minimumLead ? labels.charAt(best) : UNRESOLVED;
    }

    private static HashMap<Integer, Double> scores(JsonNode body, HashSet<Integer> assigned) throws IOException {
        var alternatives = body.path("completion_probabilities").path(0).path("top_logprobs");
        if (body.path("truncated").asBoolean() || !alternatives.isArray()) {
            throw new IOException("Expected untruncated pre-sampling token probabilities");
        }
        var scores = new HashMap<Integer, Double>();
        for (var row : alternatives) {
            var id = row.path("id");
            if (!id.isIntegralNumber() || !id.canConvertToInt() || !assigned.contains(id.intValue())) continue;
            var probability = row.path("logprob");
            if (!probability.isNumber() || !Double.isFinite(probability.doubleValue())
                    || probability.doubleValue() > 0
                    || scores.putIfAbsent(id.intValue(), probability.doubleValue()) != null) {
                throw new IOException("Invalid decision-token log probability");
            }
        }
        return scores;
    }

    private static List<Integer> tokenize(LocalLlama llama, String text) throws IOException, InterruptedException {
        var result = llama.post("tokenize", JSON.objectNode().put("content", text)
                .put("add_special", true).put("parse_special", true)).path("tokens");
        if (!result.isArray() || result.isEmpty()) throw new IOException("Local tokenizer returned no token IDs");
        var tokens = new ArrayList<Integer>(result.size());
        for (var token : result) {
            if (!token.isIntegralNumber() || !token.canConvertToInt() || token.intValue() < 0) {
                throw new IOException("Invalid model token ID");
            }
            tokens.add(token.intValue());
        }
        return tokens;
    }

    public static ReformulationResult reformulate(ReformulationRequest input, LocalLlama resource)
            throws IOException, InterruptedException {
        validateModelText(input.text());
        validateModelText(input.purpose());
        ExtractiveText.language(input.languageTag());
        if (input.purpose().isBlank() || input.maxChars() <= 0) {
            throw new IllegalArgumentException("Expected a nonblank purpose and positive maximum characters");
        }
        if (input.text().isBlank()) return new ReformulationResult("");
        return resource.run(llama -> {
            var body = JSON.objectNode().put("temperature", 0).put("max_tokens", GENERATION_TOKENS).put("stream", false);
            body.putObject("chat_template_kwargs").put("enable_thinking", false);
            ArrayNode messages = body.putArray("messages");
            messages.addObject().put("role", "system").put("content",
                    "Rewrite the supplied text in the same language for the stated purpose. Preserve every fact, "
                    + "condition, negation, number, name and uncertainty. Retain the timing and tense. "
                    + "Return only the finished rewrite, up to " + input.maxChars() + " characters.");
            String data = JSON.objectNode().put("language", input.languageTag()).put("purpose", input.purpose())
                    .put("text", input.text()).toString();
            messages.addObject().put("role", "user").put("content", data);
            var template = JSON.objectNode();
            template.set("messages", messages);
            template.set("chat_template_kwargs", body.path("chat_template_kwargs"));
            var prompt = llama.post("apply-template", template).path("prompt");
            if (!prompt.isTextual()) throw new IOException("Local model did not return its formatted input");
            if (tokenize(llama, prompt.textValue()).size() + GENERATION_TOKENS >= llama.contextTokens()) {
                throw new IllegalArgumentException("Reformulation exceeds model context");
            }
            var choice = llama.post("v1/chat/completions", body).path("choices").path(0);
            var value = choice.path("message").path("content");
            if (!"stop".equals(choice.path("finish_reason").asText()) || !value.isTextual()) {
                throw new IOException("Local reformulation did not return a finished text");
            }
            String text = value.textValue().strip();
            if (text.isEmpty() || text.length() > input.maxChars()) {
                throw new IOException("Local reformulation returned no usable text within the character bound");
            }
            validateModelText(text);
            return new ReformulationResult(text);
        });
    }

    private static void validateModelText(String text) {
        ExtractiveText.validateText(text);
        if (text.contains("<|im_start|>") || text.contains("<|im_end|>")
                || text.contains("<think>") || text.contains("</think>")) {
            throw new IllegalArgumentException("Input contains a local model control marker");
        }
    }
}
