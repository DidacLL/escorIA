package escoria.dashboard;

import escoria.protocol.CoreClient;
import escoria.protocol.FamilyDTO;
import escoria.protocol.FieldDTO;
import escoria.protocol.LocalProtocol;
import escoria.protocol.OperationDTO;
import escoria.protocol.Request;
import escoria.protocol.Response;
import escoria.protocol.RunDTO;
import escoria.protocol.RunRequest;
import escoria.protocol.TypeDTO;
import javafx.application.Platform;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.io.EOFException;
import java.io.IOException;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OperationInputRedirectTest {

    private static final ObjectMapper JSON = JsonMapper.builder().build();

    @BeforeAll
    static void initJavaFx() {
        try {
            Platform.startup(() -> {});
        } catch (IllegalStateException alreadyStarted) {
            // Toolkit already initialized in this JVM.
        } catch (UnsupportedOperationException noDisplay) {
            // Headless CI runners (e.g. ubuntu-latest without Xvfb/DISPLAY) cannot open a JavaFX display.
            Assumptions.abort("JavaFX display unavailable in headless environment: " + noDisplay.getMessage());
        }
    }

    private static <T> T onFxThread(Supplier<T> action) {
        if (Platform.isFxApplicationThread()) {
            return action.get();
        }
        var future = new CompletableFuture<T>();
        Platform.runLater(() -> {
            try {
                future.complete(action.get());
            } catch (Throwable t) {
                future.completeExceptionally(t);
            }
        });
        try {
            return future.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException(e);
        } catch (ExecutionException e) {
            throw new RuntimeException(e.getCause());
        }
    }

    private static TypeDTO scalar(String name) {
        return new TypeDTO(name, "", null, null, null);
    }

    private static TypeDTO listOf(TypeDTO element) {
        return new TypeDTO("java.util.List<" + element.name() + ">", "", element, null, null);
    }

    private static TypeDTO arrayOf(String arrayName, TypeDTO element) {
        return new TypeDTO(arrayName, "", element, null, null);
    }

    private static TypeDTO enumType(String name, List<String> values) {
        return new TypeDTO(name, "", null, null, values);
    }

    private static TypeDTO recordType(String name, List<FieldDTO> fields) {
        return new TypeDTO(name, "", null, fields, null);
    }

    private static List<OperationDTO> redirectedOperationDTOs() {
        TypeDTO stringType = scalar("java.lang.String");
        TypeDTO intType = scalar("int");
        TypeDTO doubleType = scalar("double");
        TypeDTO booleanType = scalar("boolean");
        TypeDTO floatArrayType = arrayOf("float[]", scalar("float"));

        TypeDTO extractionTarget = recordType("escoria.families.Extract.ExtractionTarget", List.of(
                new FieldDTO("fieldName", "", stringType),
                new FieldDTO("description", "", stringType),
                new FieldDTO("patternHint", "", stringType)
        ));
        TypeDTO typedValue = recordType("escoria.operations.evidence.StructuredPredicateEvaluate.TypedValue", List.of(
                new FieldDTO("kind", "", enumType("Kind", List.of("NUMBER", "TEXT", "BOOLEAN", "TEMPORAL"))),
                new FieldDTO("numberValue", "", scalar("java.lang.Double")),
                new FieldDTO("unit", "", stringType),
                new FieldDTO("textValue", "", stringType),
                new FieldDTO("booleanValue", "", scalar("java.lang.Boolean")),
                new FieldDTO("temporalValue", "", stringType)
        ));
        TypeDTO predicateSpec = recordType("escoria.operations.evidence.StructuredPredicateEvaluate.PredicateSpec", List.of(
                new FieldDTO("factKey", "", stringType),
                new FieldDTO("operator", "", enumType("Operator", List.of("EQ", "NE", "LT", "LE", "GT", "GE", "IN", "CONTAINS"))),
                new FieldDTO("target", "", typedValue),
                new FieldDTO("values", "", listOf(typedValue))
        ));
        TypeDTO factType = recordType("escoria.operations.evidence.StructuredPredicateEvaluate.Fact", List.of(
                new FieldDTO("key", "", stringType),
                new FieldDTO("value", "", typedValue)
        ));
        TypeDTO claimType = recordType("escoria.families.EvidenceEvaluate.Claim", List.of(
                new FieldDTO("statement", "", stringType),
                new FieldDTO("structuredPredicate", "", predicateSpec),
                new FieldDTO("extractionTarget", "", extractionTarget)
        ));
        TypeDTO labeledText = recordType("escoria.operations.classification.NaiveBayesFit.LabeledText", List.of(
                new FieldDTO("text", "", stringType),
                new FieldDTO("label", "", stringType)
        ));
        TypeDTO pairWeight = recordType("escoria.families.PairAssignment.PairWeight", List.of(
                new FieldDTO("left", "", stringType),
                new FieldDTO("right", "", stringType),
                new FieldDTO("weight", "", doubleType)
        ));
        TypeDTO optionType = recordType("escoria.families.OptionResolve.Option", List.of(
                new FieldDTO("id", "", stringType),
                new FieldDTO("name", "", stringType),
                new FieldDTO("aliases", "", listOf(stringType))
        ));

        return List.of(
                new OperationDTO("escoria.operations.ranking.LexicalIndexPrepare", "escoria.operations.ranking.LexicalIndexPrepare", "", recordType("LexicalIndexPrepare.Input", List.of(
                                new FieldDTO("collectionName", "", stringType),
                                new FieldDTO("items", "", listOf(stringType)))),
                        stringType, List.of()),
                new OperationDTO("escoria.operations.ranking.OnnxVectorPrepare", "escoria.operations.ranking.OnnxVectorPrepare", "", recordType("OnnxVectorPrepare.Input", List.of(
                                new FieldDTO("collectionName", "", stringType),
                                new FieldDTO("items", "", listOf(stringType)),
                                new FieldDTO("role", "", enumType("Role", List.of("QUERY", "PASSAGE"))))),
                        stringType, List.of()),
                new OperationDTO("escoria.operations.classification.NaiveBayesFit", "escoria.operations.classification.NaiveBayesFit", "", recordType("NaiveBayesFit.Input", List.of(
                                new FieldDTO("modelName", "", stringType),
                                new FieldDTO("examples", "", listOf(labeledText)))),
                        stringType, List.of()),
                new OperationDTO("escoria.operations.classification.VectorCentroidFit", "escoria.operations.classification.VectorCentroidFit", "", recordType("VectorCentroidFit.Input", List.of(
                                new FieldDTO("modelName", "", stringType),
                                new FieldDTO("vectorCollectionName", "", stringType),
                                new FieldDTO("labels", "", listOf(stringType)))),
                        stringType, List.of()),
                new OperationDTO("escoria.operations.numeric.NumericBaselineFit", "escoria.operations.numeric.NumericBaselineFit", "", recordType("NumericBaselineFit.Input", List.of(
                                new FieldDTO("baselineName", "", stringType),
                                new FieldDTO("values", "", listOf(scalar("java.lang.Double"))),
                                new FieldDTO("append", "", booleanType))),
                        stringType, List.of()),
                new OperationDTO("escoria.operations.similarity.VectorSimilarity", "escoria.operations.similarity.VectorSimilarity", "", recordType("VectorSimilarity.Input", List.of(
                                new FieldDTO("left", "", floatArrayType),
                                new FieldDTO("right", "", floatArrayType))),
                        stringType, List.of()),
                new OperationDTO("escoria.operations.ranking.LexicalRank", "escoria.operations.ranking.LexicalRank", "", recordType("Rank.Input", List.of(
                                new FieldDTO("query", "", stringType),
                                new FieldDTO("candidates", "", listOf(stringType)),
                                new FieldDTO("topK", "", intType))),
                        stringType, List.of("escoria.families.Rank")),
                new OperationDTO("escoria.operations.ranking.PreparedLexicalRank", "escoria.operations.ranking.PreparedLexicalRank", "", recordType("PreparedRank.Input", List.of(
                                new FieldDTO("query", "", stringType),
                                new FieldDTO("collectionName", "", stringType),
                                new FieldDTO("topK", "", intType))),
                        stringType, List.of("escoria.families.PreparedRank")),
                new OperationDTO("escoria.routines.reference.SimilarityOptionResolveRoutine", "escoria.routines.reference.SimilarityOptionResolveRoutine", "", recordType("OptionResolve.Input", List.of(
                                new FieldDTO("reference", "", stringType),
                                new FieldDTO("options", "", listOf(optionType)))),
                        stringType, List.of("escoria.families.OptionResolve")),
                new OperationDTO("escoria.operations.classification.InlineNaiveBayesClassify", "escoria.operations.classification.InlineNaiveBayesClassify", "", recordType("Classify.Input", List.of(
                                new FieldDTO("text", "", stringType),
                                new FieldDTO("examples", "", listOf(labeledText)))),
                        stringType, List.of("escoria.families.Classify")),
                new OperationDTO("escoria.operations.classification.FittedNaiveBayesClassify", "escoria.operations.classification.FittedNaiveBayesClassify", "", recordType("PreparedClassify.Input", List.of(
                                new FieldDTO("text", "", stringType),
                                new FieldDTO("modelName", "", stringType))),
                        stringType, List.of("escoria.families.PreparedClassify")),
                new OperationDTO("escoria.routines.clustering.SimilarityGraphClusterRoutine", "escoria.routines.clustering.SimilarityGraphClusterRoutine", "", recordType("Cluster.Input", List.of(
                                new FieldDTO("items", "", listOf(stringType)),
                                new FieldDTO("maxClusters", "", intType),
                                new FieldDTO("similarityThreshold", "", doubleType))),
                        stringType, List.of("escoria.families.Cluster")),
                new OperationDTO("escoria.operations.clustering.VectorKMeansCluster", "escoria.operations.clustering.VectorKMeansCluster", "", recordType("VectorKMeansCluster.Input", List.of(
                                new FieldDTO("vectorCollectionName", "", stringType),
                                new FieldDTO("k", "", intType))),
                        stringType, List.of()),
                new OperationDTO("escoria.operations.matching.WeightedMatch", "escoria.operations.matching.WeightedMatch", "", recordType("PairAssignment.Input", List.of(
                                new FieldDTO("leftItems", "", listOf(stringType)),
                                new FieldDTO("rightItems", "", listOf(stringType)),
                                new FieldDTO("weights", "", listOf(pairWeight)))),
                        stringType, List.of("escoria.families.PairAssignment")),
                new OperationDTO("escoria.routines.extraction.LocateAndExtractRoutine", "escoria.routines.extraction.LocateAndExtractRoutine", "", recordType("Extract.Input", List.of(
                                new FieldDTO("sourceText", "", stringType),
                                new FieldDTO("target", "", extractionTarget))),
                        stringType, List.of("escoria.families.Extract")),
                new OperationDTO("escoria.operations.evidence.StructuredPredicateEvaluate", "escoria.operations.evidence.StructuredPredicateEvaluate", "", recordType("StructuredPredicateEvaluate.Input", List.of(
                                new FieldDTO("facts", "", listOf(factType)),
                                new FieldDTO("predicate", "", predicateSpec))),
                        stringType, List.of()),
                new OperationDTO("escoria.routines.evidence.ExtractAndEvaluateRoutine", "escoria.routines.evidence.ExtractAndEvaluateRoutine", "", recordType("EvidenceEvaluate.Input", List.of(
                                new FieldDTO("sourceText", "", stringType),
                                new FieldDTO("claim", "", claimType))),
                        stringType, List.of("escoria.families.EvidenceEvaluate"))
        );
    }

    @Test
    void operationInputSupportsAllRedirectedContractsAndRejectsMapFields() {
        onFxThread(() -> {
            var widget = new OperationInput();
            for (OperationDTO op : redirectedOperationDTOs()) {
                widget.show(op.inputType());
                assertTrue(widget.isSupported(),
                        () -> "Expected OperationInput to support " + op.className());
            }

            // Verify Map fields are intentionally rejected by OperationInput.
            TypeDTO unsupportedMap = recordType("BadMapInput", List.of(
                    new FieldDTO("facts", "", scalar("java.util.Map<java.lang.String, java.lang.String>"))
            ));
            widget.show(unsupportedMap);
            assertFalse(widget.isSupported());

            // Verify draft capture/restore round-trip for shared family input types.
            TypeDTO extractInput = redirectedOperationDTOs().stream()
                    .filter(op -> op.className().equals("escoria.routines.extraction.LocateAndExtractRoutine"))
                    .findFirst().orElseThrow().inputType();
            widget.show(extractInput);
            widget.restoreDraft(Map.of(
                    "sourceText", "maxLoad: 55 kg",
                    "target", Map.of("fieldName", "maxLoad", "description", "Limit", "patternHint", "")
            ));
            Object value = widget.getValue();
            assertNotNull(value);
            @SuppressWarnings("unchecked")
            var mapVal = (Map<String, Object>) value;
            assertEquals("maxLoad: 55 kg", mapVal.get("sourceText"));
            return null;
        });
    }

    @Test
    void recordedInputRoundTripsMultilineTextAndAnAbsentNumber() {
        var type = recordType("Example", List.of(
            new FieldDTO("text", "", scalar("java.lang.String")),
            new FieldDTO("page", "", scalar("java.lang.Integer")),
            new FieldDTO("items", "", listOf(scalar("java.lang.String")))
        ));
        var recorded = JSON.createObjectNode();
        recorded.put("text", "one\r\n\r\ntwo");
        recorded.putNull("page");
        recorded.putArray("items").add("").add("three");

        assertThrows(IllegalArgumentException.class, () ->
            OperationInput.recordedDraft(type, JSON.readTree("{\"text\": \"incomplete\"}")));
        onFxThread(() -> {
            var input = new OperationInput();
            input.show(type);
            input.restoreDraft(OperationInput.recordedDraft(type, recorded));
            assertEquals(recorded, JSON.valueToTree(input.getValue()));
            return null;
        });
    }

    @Test
    void coreClientLoopbackExecutesDiscoveredColdAndPreparedRuns() throws Exception {
        var ops = redirectedOperationDTOs();
        var coldRunId = UUID.randomUUID();
        var prepRunId = UUID.randomUUID();
        var now = Instant.now();

        Path sock = Path.of(System.getProperty("java.io.tmpdir"))
            .resolve("escoria-redir-" + UUID.randomUUID().toString().substring(0, 8) + ".sock");
        Files.deleteIfExists(sock);
        try (var server = ServerSocketChannel.open(StandardProtocolFamily.UNIX)) {
            server.bind(UnixDomainSocketAddress.of(sock));
            Thread worker = new Thread(() -> {
                try (SocketChannel clientSocket = server.accept()) {
                    while (clientSocket.isOpen()) {
                        Request req;
                        try {
                            req = LocalProtocol.read(clientSocket, Request.class);
                        } catch (EOFException eof) {
                            break;
                        }
                        Response resp = switch (req.method()) {
                            case "getOperations" -> new Response(JSON.valueToTree(ops), null);
                            case "getFamilies" -> new Response(JSON.valueToTree(List.of(
                                    new FamilyDTO("escoria.families.Rank", "Rank.Input", "Rank.Result"),
                                    new FamilyDTO("escoria.families.PreparedRank", "PreparedRank.Input", "PreparedRank.Result")
                            )), null);
                            case "run" -> {
                                RunRequest runReq = JSON.treeToValue(req.arguments(), RunRequest.class);
                                UUID id = runReq.operationClass().contains("Prepared") ? prepRunId : coldRunId;
                                yield new Response(JSON.valueToTree(id), null);
                            }
                            case "getRun" -> {
                                UUID id = JSON.treeToValue(req.arguments(), UUID.class);
                                String opClass = id.equals(prepRunId)
                                        ? "escoria.operations.ranking.PreparedLexicalRank"
                                        : "escoria.operations.ranking.LexicalRank";
                                JsonNode output = JSON.valueToTree(Map.of(
                                        "matches", List.of(Map.of("index", 0, "text", "invoice overdue", "score", 0.9))));
                                yield new Response(JSON.valueToTree(new RunDTO(
                                        id, "dashboard", opClass, null, List.of(), output, now, now, null, null)), null);
                            }
                            default -> new Response(null, "Unknown method");
                        };
                        LocalProtocol.write(clientSocket, resp);
                    }
                } catch (IOException ignored) {
                    // Server closed on test teardown.
                }
            }, "dashboard-ipc-test");
            worker.setDaemon(true);
            worker.start();

            var client = new CoreClient();
            client.connect(sock);
            try {
                List<OperationDTO> fetchedOps = client.getOperations();
                assertEquals(ops.size(), fetchedOps.size());

                onFxThread(() -> {
                    var widget = new OperationInput();
                    for (OperationDTO op : fetchedOps) {
                        widget.show(op.inputType());
                        assertTrue(widget.isSupported());
                    }
                    return null;
                });

                UUID submittedCold = client.run(
                        "escoria.operations.ranking.LexicalRank",
                        Map.of("query", "invoice", "candidates", List.of("invoice overdue"), "topK", 1),
                        "dashboard");
                UUID submittedPrep = client.run(
                        "escoria.operations.ranking.PreparedLexicalRank",
                        Map.of("query", "invoice", "collectionName", "invoices", "topK", 1),
                        "dashboard");

                RunDTO coldDto = client.getRun(submittedCold);
                RunDTO prepDto = client.getRun(submittedPrep);
                assertNull(coldDto.exception());
                assertNull(prepDto.exception());
                assertEquals(coldDto.output(), prepDto.output());
            } finally {
                client.disconnect();
            }
        } finally {
            Files.deleteIfExists(sock);
        }
    }
}
