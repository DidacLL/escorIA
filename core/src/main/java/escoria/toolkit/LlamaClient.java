package escoria.toolkit;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Minimal HTTP client for a local {@code llama.cpp} server ({@code llama-server}) configured via
 * {@code llama.url} in {@link ModelConfig}.
 */
public final class LlamaClient {

    private static final ObjectMapper JSON = JsonMapper.builder().build();
    private static final HttpClient HTTP = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(3))
        .build();

    private LlamaClient() {}

    public static String baseUrl() {
        return baseUrlFor("llama.url", "http://127.0.0.1:8080");
    }

    public static String baseUrlFor(String configKey, String fallback) {
        String url = ModelConfig.get(configKey, fallback);
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    /** Quick local probe against {@code /health}; returns {@code true} if the server responds 2xx. */
    public static boolean isReachable() {
        return isReachable(baseUrl());
    }

    public static boolean isReachable(String baseUrl) {
        try {
            var request = HttpRequest.newBuilder(URI.create(baseUrl + "/health"))
                .timeout(Duration.ofMillis(600))
                .GET()
                .build();
            var response = HTTP.send(request, HttpResponse.BodyHandlers.discarding());
            return response.statusCode() >= 200 && response.statusCode() < 300;
        } catch (Exception ignored) {
            return false;
        }
    }

    /** Computes dense embeddings via {@code /v1/embeddings} on any embedding GGUF served by {@code llama-server}. */
    public static List<float[]> embeddings(String baseUrl, List<String> inputs)
        throws IOException, InterruptedException {

        var payload = Map.of("input", inputs);
        int timeoutSeconds = Math.max(5, ModelConfig.getInt("llama.timeout.seconds", 60));
        var request = HttpRequest.newBuilder(URI.create(baseUrl + "/v1/embeddings"))
            .timeout(Duration.ofSeconds(timeoutSeconds))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(payload)))
            .build();

        var response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IOException("llama-server embeddings HTTP " + response.statusCode() + ": " + response.body());
        }
        JsonNode data = JSON.readTree(response.body()).path("data");
        var vectors = new java.util.ArrayList<float[]>(data.size());
        for (JsonNode item : data) {
            JsonNode emb = item.path("embedding");
            float[] vec = new float[emb.size()];
            for (int i = 0; i < emb.size(); i++) {
                vec[i] = (float) emb.get(i).asDouble();
            }
            vectors.add(vec);
        }
        return vectors;
    }

    /** Scores documents against a query via {@code /v1/rerank} on any reranker GGUF served by {@code llama-server}. */
    public static double[] rerank(String baseUrl, String query, List<String> documents)
        throws IOException, InterruptedException {

        var payload = Map.of("query", query, "documents", documents);
        int timeoutSeconds = Math.max(5, ModelConfig.getInt("llama.timeout.seconds", 60));
        var request = HttpRequest.newBuilder(URI.create(baseUrl + "/v1/rerank"))
            .timeout(Duration.ofSeconds(timeoutSeconds))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(payload)))
            .build();

        var response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IOException("llama-server rerank HTTP " + response.statusCode() + ": " + response.body());
        }
        double[] scores = new double[documents.size()];
        JsonNode results = JSON.readTree(response.body()).path("results");
        for (JsonNode item : results) {
            int idx = item.path("index").asInt(-1);
            if (idx >= 0 && idx < scores.length) {
                scores[idx] = item.path("relevance_score").asDouble(0.0);
            }
        }
        return scores;
    }

    /** Sends a chat completion request to {@code /v1/chat/completions} and returns the assistant text. */
    public static String chat(
        String systemPrompt, String userPrompt, double temperature, int maxTokens
    ) throws IOException, InterruptedException {

        var messages = new java.util.ArrayList<Map<String, String>>();
        if (systemPrompt != null && !systemPrompt.isBlank()) {
            messages.add(Map.of("role", "system", "content", systemPrompt));
        }
        messages.add(Map.of("role", "user", "content", userPrompt));

        var payload = new LinkedHashMap<String, Object>();
        payload.put("messages", messages);
        payload.put("temperature", temperature);
        if (maxTokens > 0) {
            payload.put("max_tokens", maxTokens);
        }

        int timeoutSeconds = Math.max(5, ModelConfig.getInt("llama.timeout.seconds", 60));
        var request = HttpRequest.newBuilder(URI.create(baseUrl() + "/v1/chat/completions"))
            .timeout(Duration.ofSeconds(timeoutSeconds))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(payload)))
            .build();

        var response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IOException("llama-server HTTP " + response.statusCode() + ": " + response.body());
        }
        JsonNode root = JSON.readTree(response.body());
        JsonNode choices = root.path("choices");
        if (!choices.isArray() || choices.isEmpty()) {
            throw new IOException("Empty choices from llama-server: " + response.body());
        }
        return choices.get(0).path("message").path("content").asString("");
    }
}
