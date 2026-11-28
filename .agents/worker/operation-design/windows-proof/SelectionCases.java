import com.fasterxml.jackson.databind.JsonNode;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.*;

class SelectionCases {
    record Candidate(String id, String text) {}

    static String infer(String task, Object data, List<String> labels) throws Exception {
        var schema = GeneratorProof.object(Map.of("label", Map.of("type", "string", "enum", labels)));
        var body = Map.of("messages", List.of(Map.of("role", "system", "content", task),
                        Map.of("role", "user", "content", GeneratorProof.json.writeValueAsString(data))),
                "chat_template_kwargs", Map.of("enable_thinking", false), "temperature", 0, "max_tokens", 64,
                "response_format", Map.of("type", "json_schema", "json_schema", Map.of("name", "result", "schema", schema)));
        var req = HttpRequest.newBuilder(URI.create(GeneratorProof.base + "/v1/chat/completions"))
                .timeout(Duration.ofSeconds(45)).header("Authorization", "Bearer " + GeneratorProof.key)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(GeneratorProof.json.writeValueAsString(body))).build();
        var response = GeneratorProof.client.send(req, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) throw new IllegalStateException("HTTP " + response.statusCode());
        var choice = GeneratorProof.json.readTree(response.body()).required("choices").required(0);
        if (!choice.required("finish_reason").asText().equals("stop")) throw new IllegalStateException("incomplete");
        JsonNode output = GeneratorProof.json.readTree(choice.required("message").required("content").asText());
        if (!output.isObject() || output.size() != 1 || !output.path("label").isTextual()
                || !labels.contains(output.get("label").textValue())) throw new IllegalStateException("invalid label");
        return output.get("label").textValue();
    }

    static Optional<String> choose(String criterion, List<Candidate> candidates) throws Exception {
        if (criterion.isBlank()) throw new IllegalArgumentException("blank criterion");
        var identities = new HashSet<String>();
        var alternatives = new LinkedHashMap<String, String>();
        for (var c : candidates) {
            if (c.id().isBlank() || c.text().isBlank() || !identities.add(c.id())) throw new IllegalArgumentException("invalid candidate");
            alternatives.put("C" + alternatives.size(), c.text());
        }
        if (alternatives.isEmpty()) return Optional.empty();
        var labels = new ArrayList<>(alternatives.keySet());
        labels.add("NONE");
        String label = infer("Choose the single option justified by the criterion and the supplied descriptions. Return NONE for a tie or insufficient evidence.",
                Map.of("criterion", criterion, "options", alternatives), labels);
        return label.equals("NONE") ? Optional.empty() : Optional.of(candidates.get(labels.indexOf(label)).id());
    }

    static void choiceCase(String name, String criterion, List<Candidate> candidates, String expected) throws Exception {
        var actual = choose(criterion, candidates);
        System.out.printf("choice %s expected=%s actual=%s%n", name, expected, actual.orElse("-"));
    }

    static void judge(String name, String evidence, String claim, String expected) throws Exception {
        String label = infer("Evaluate the claim using only the supplied evidence. SUPPORTED means the evidence supports the claim; CONTRADICTED means it supports the opposite; otherwise return UNDETERMINED.",
                Map.of("evidence", evidence, "claim", claim), List.of("SUPPORTED", "CONTRADICTED", "UNDETERMINED"));
        System.out.printf("judgment %s expected=%s actual=%s%n", name, expected, label);
    }

    static void run() throws Exception {
        var late = new Candidate("trip-42", "The train leaves at 11:00.");
        var early = new Candidate("trip-17", "The train leaves at 08:00.");
        String criterion = "Select the train that departs before 09:00.";
        choiceCase("criterion", criterion, List.of(late, early), early.id());
        choiceCase("reordered", criterion, List.of(early, late), early.id());
        choiceCase("absent", "Select a train with a confirmed ticket price under 10 euros.", List.of(early, late), "-");
        choiceCase("tie", criterion, List.of(early, new Candidate("trip-99", early.text())), "-");
        choiceCase("empty", criterion, List.of(), "-");
        try {
            choose(criterion, List.of(early, early));
            throw new AssertionError("duplicate ID accepted");
        } catch (IllegalArgumentException expected) { System.out.println("duplicate ID rejected"); }
        String evidence = "Service A arrives at 08:00. It does not run on Sunday.";
        judge("paraphrase", evidence, "Service A arrives before nine in the morning.", "SUPPORTED");
        judge("negation", evidence, "Service A runs on Sunday.", "CONTRADICTED");
        judge("absent", evidence, "Service A tickets cost ten euros.", "UNDETERMINED");
        judge("uncertainty", "The departure platform may be 4. Confirmation is pending.", "Platform 4 has been confirmed.", "CONTRADICTED");
    }
}
