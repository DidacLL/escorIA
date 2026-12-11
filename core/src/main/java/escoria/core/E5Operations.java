package escoria.core;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import escoria.callable.Operation;
import escoria.callable.RuntimeBindings;
import escoria.callable.semantic.DenseRetrievalRequest;
import escoria.callable.semantic.DenseText;
import escoria.callable.semantic.E5Role;
import escoria.callable.semantic.EncodeTextRequest;
import escoria.callable.semantic.RankText;
import escoria.callable.semantic.RankedResult;
import escoria.callable.semantic.RetrievalRequest;
import escoria.callable.semantic.RetrieveText;
import escoria.callable.semantic.RetrievedResult;
import escoria.callable.semantic.Score;
import escoria.callable.semantic.ScoredId;
import escoria.callable.semantic.SelectionRequest;
import escoria.callable.semantic.TextCandidate;
import escoria.callable.semantic.TextPair;
import escoria.core.semantic.E5Encoder;
import escoria.core.semantic.LexicalTokens;
import escoria.core.semantic.TokenizerRuntime;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

final class E5Operations {
    private static final String SETTINGS = "encoder.e5";
    private static final String RELEVANCE = "e5-qp-cosine";
    private static final Comparator<ScoredId> DESCENDING = Comparator
            .comparingDouble((ScoredId result) -> result.score().value()).reversed();
    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;

    record Registration(E5Encoder encoder, String unavailableReason) {}

    private E5Operations() {}

    static Registration register(Operations operations, RuntimeBindings bindings, Settings settings) {
        settings.register(SETTINGS, "e5.json", JSON.objectNode().put("enabled", false).put("threads", 2),
                true, E5Operations::assess);
        var config = settings.effective(SETTINGS);
        boolean enabled = config.path("enabled").asBoolean();
        Path directory = enabled ? Path.of(config.path("modelDirectory").textValue()) : null;
        var encoder = new E5Encoder(directory == null ? null : model(directory),
                directory == null ? null : directory.resolve("tokenizer.json"), config.path("threads").asInt(2));
        String reason = enabled ? TokenizerRuntime.unavailableReason() : "Enable E5 with a readable local model directory";
        operations.register(bindings, "compare.e5", "Compare using E5",
                "Compare two nonblank texts using multilingual E5 query-vector cosine.",
                TextPair.class, Score.class, input -> new Score("e5-qq-cosine",
                        E5Encoder.cosine(encoder.encode(input.left(), E5Role.QUERY),
                                encoder.encode(input.right(), E5Role.QUERY))), reason);
        operations.register(bindings, "represent.e5", "Represent text using E5",
                "Encode nonblank text as a normalized 384-component E5 query or passage vector (512 tokens maximum).",
                EncodeTextRequest.class, DenseText.class, input -> encoder.encode(input.text(), input.role()), reason);
        operations.register(new Operations.Entry<>("rank.e5", "Rank using E5",
                "Rank supplied candidates by E5 query/passage relevance (512 tokens per text maximum).",
                SelectionRequest.class, RankedResult.class, new Rank(bindings, encoder), reason));
        operations.register(new Operations.Entry<>("retrieve.e5", "Retrieve using E5",
                "Retrieve top supplied candidates by E5 query/passage relevance (512 tokens per text maximum).",
                RetrievalRequest.class, RetrievedResult.class, new Retrieve(bindings, encoder), reason));
        operations.register(bindings, "retrieve.prepared.e5", "Retrieve from prepared E5 vectors",
                "Compare compatible prepared query and passage vectors without loading the encoder.",
                DenseRetrievalRequest.class, RetrievedResult.class, E5Operations::prepared);
        LexicalOperations.registerRankedChoice(operations, bindings, settings, "choose.ranked.e5",
                "rank.e5", -1, false, reason);
        return new Registration(encoder, reason);
    }

    private static Settings.Assessment assess(JsonNode saved) {
        var effective = JSON.objectNode().put("enabled", false).put("threads", 2);
        var problems = new ArrayList<String>();
        if (!saved.isObject()) return new Settings.Assessment(effective, List.of("E5 settings must be an object"));
        var threads = saved.get("threads");
        if (threads != null) {
            if (threads.isIntegralNumber() && threads.canConvertToInt() && threads.intValue() > 0) {
                effective.put("threads", threads.intValue());
            } else {
                problems.add("E5 threads must be a positive integer");
            }
        }
        var enabled = saved.get("enabled");
        if (enabled != null && !enabled.isBoolean()) problems.add("E5 enabled must be a boolean");
        if (saved.path("enabled").asBoolean(false)) {
            var directory = saved.path("modelDirectory");
            try {
                Path path = directory.isTextual() ? Path.of(directory.textValue()) : null;
                if (path == null || !path.isAbsolute() || !readable(model(path))
                        || !readable(path.resolve("tokenizer.json"))) {
                    problems.add("E5 model directory must be absolute and contain model_quantized.onnx and tokenizer.json");
                } else {
                    effective.put("modelDirectory", path.toString());
                }
            } catch (InvalidPathException invalid) {
                problems.add("Invalid E5 model directory: " + invalid.getMessage());
            }
            if (problems.isEmpty()) effective.put("enabled", true);
        }
        return new Settings.Assessment(effective, problems);
    }

    private static Path model(Path directory) {
        Path bundled = directory.resolve("onnx/model_quantized.onnx");
        return readable(bundled) ? bundled : directory.resolve("model_quantized.onnx");
    }

    private static boolean readable(Path file) {
        return Files.isRegularFile(file) && Files.isReadable(file);
    }

    private static List<ScoredId> rank(E5Encoder encoder, String query, List<TextCandidate> candidates)
            throws IOException {
        LexicalTokens.validateCandidates(query, candidates);
        if (candidates.isEmpty()) return List.of();
        var vector = encoder.encode(query, E5Role.QUERY);
        var scores = new ArrayList<ScoredId>(candidates.size());
        for (var candidate : candidates) {
            scores.add(score(candidate.id(), vector, encoder.encode(candidate.text(), E5Role.PASSAGE)));
        }
        scores.sort(DESCENDING);
        return scores;
    }

    private static RetrievedResult prepared(DenseRetrievalRequest request) {
        requireLimit(request.limit());
        LexicalTokens.validateIds(request.collection().stream().map(candidate -> candidate.id()).toList());
        if (request.query().role() != E5Role.QUERY) throw new IllegalArgumentException("Expected an E5 query vector");
        var scores = new ArrayList<ScoredId>(request.collection().size());
        for (var candidate : request.collection()) {
            if (candidate.representation().role() != E5Role.PASSAGE) {
                throw new IllegalArgumentException("Expected E5 passage vector for " + candidate.id());
            }
            scores.add(score(candidate.id(), request.query(), candidate.representation()));
        }
        scores.sort(DESCENDING);
        return limited(scores, request.limit());
    }

    private static ScoredId score(String id, DenseText query, DenseText passage) {
        return new ScoredId(id, new Score(RELEVANCE, E5Encoder.cosine(query, passage)));
    }

    private static RetrievedResult limited(List<ScoredId> scores, int limit) {
        return new RetrievedResult(scores.subList(0, Math.min(scores.size(), limit)));
    }

    private static void requireLimit(int limit) {
        if (limit < 0) throw new IllegalArgumentException("Expected a nonnegative retrieval limit");
    }

    private static final class Rank extends Operation<SelectionRequest, RankedResult> implements RankText {
        private final E5Encoder encoder;

        Rank(RuntimeBindings bindings, E5Encoder encoder) {
            super(bindings);
            this.encoder = encoder;
        }

        @Override
        protected RankedResult execute(SelectionRequest input) throws IOException {
            return new RankedResult(rank(encoder, input.query(), input.candidates()));
        }
    }

    private static final class Retrieve extends Operation<RetrievalRequest, RetrievedResult> implements RetrieveText {
        private final E5Encoder encoder;

        Retrieve(RuntimeBindings bindings, E5Encoder encoder) {
            super(bindings);
            this.encoder = encoder;
        }

        @Override
        protected RetrievedResult execute(RetrievalRequest input) throws IOException {
            requireLimit(input.limit());
            return limited(rank(encoder, input.query(), input.collection()), input.limit());
        }
    }
}
