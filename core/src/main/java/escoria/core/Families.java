package escoria.core;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import escoria.callable.Operation;
import escoria.callable.OperationCall;
import escoria.callable.files.IdentifyLineEdits;
import escoria.callable.files.TextEdits;
import escoria.callable.files.TextVersions;
import escoria.callable.learning.Classification;
import escoria.callable.learning.ClassifyExamples;
import escoria.callable.learning.ClassifyExamplesRequest;
import escoria.callable.recognition.OcrInput;
import escoria.callable.recognition.OcrResult;
import escoria.callable.recognition.RecognizeImageText;
import escoria.callable.recognition.TranscribeInput;
import escoria.callable.recognition.TranscribeSpeech;
import escoria.callable.recognition.Transcript;
import escoria.callable.semantic.ChoiceResult;
import escoria.callable.semantic.ChooseByCriterion;
import escoria.callable.semantic.CriterionChoiceRequest;
import escoria.callable.semantic.EvidenceClaim;
import escoria.callable.semantic.EvidenceVerdict;
import escoria.callable.semantic.JudgeEvidence;
import escoria.callable.semantic.ChooseText;
import escoria.callable.semantic.RankText;
import escoria.callable.semantic.RankedResult;
import escoria.callable.semantic.RetrievalRequest;
import escoria.callable.semantic.RetrieveText;
import escoria.callable.semantic.RetrievedResult;
import escoria.callable.semantic.SelectionRequest;
import escoria.callable.text.EvidenceRequest;
import escoria.callable.text.EvidenceResult;
import escoria.callable.text.ExtractEvidence;
import escoria.callable.text.ReformulateText;
import escoria.callable.text.ReformulationRequest;
import escoria.callable.text.ReformulationResult;
import escoria.callable.text.SummarizeText;
import escoria.callable.text.SummaryRequest;
import escoria.callable.text.SummaryResult;

import java.util.Collection;
import java.util.List;
import java.util.Set;

final class Families {
    record Signature<I, O>(Class<? extends OperationCall<I, O>> family,
                                   Class<I> inputType, Class<O> outputType) {}

    private static final List<Signature<?, ?>> SIGNATURES = List.of(
            new Signature<>(IdentifyLineEdits.class, TextVersions.class, TextEdits.class),
            new Signature<>(ClassifyExamples.class, ClassifyExamplesRequest.class, Classification.class),
            new Signature<>(RecognizeImageText.class, OcrInput.class, OcrResult.class),
            new Signature<>(TranscribeSpeech.class, TranscribeInput.class, Transcript.class),
            new Signature<>(RankText.class, SelectionRequest.class, RankedResult.class),
            new Signature<>(RetrieveText.class, RetrievalRequest.class, RetrievedResult.class),
            new Signature<>(ChooseText.class, SelectionRequest.class, ChoiceResult.class),
            new Signature<>(ChooseByCriterion.class, CriterionChoiceRequest.class, ChoiceResult.class),
            new Signature<>(JudgeEvidence.class, EvidenceClaim.class, EvidenceVerdict.class),
            new Signature<>(ExtractEvidence.class, EvidenceRequest.class, EvidenceResult.class),
            new Signature<>(SummarizeText.class, SummaryRequest.class, SummaryResult.class),
            new Signature<>(ReformulateText.class, ReformulationRequest.class, ReformulationResult.class));

    private Families() {}

    static Signature<?, ?> resolve(String name) {
        return SIGNATURES.stream().filter(signature -> signature.family().getName().equals(name))
                .findFirst().orElseThrow(() -> new IllegalArgumentException("Unknown Operation family: " + name));
    }

    static Signature<?, ?> forOperation(Operation<?, ?> operation) {
        Signature<?, ?> memberOf = null;
        for (var signature : SIGNATURES) {
            if (signature.family().isInstance(operation)) {
                if (memberOf != null) {
                    throw new IllegalArgumentException("Operation implements multiple families: " + operation.getClass().getName());
                }
                memberOf = signature;
            }
        }
        return memberOf;
    }

    static ArrayNode describe(Collection<Operations.Entry<?, ?>> registrations, Set<String> availableIds,
                              Settings settings) {
        var result = JsonNodeFactory.instance.arrayNode();
        var preferences = settings.preferencesForListing();
        for (var signature : SIGNATURES) {
            var family = result.addObject();
            family.put("family", signature.family().getName());
            family.put("inputType", signature.inputType().getName());
            family.put("outputType", signature.outputType().getName());
            var ids = family.putArray("availableIds");
            for (var entry : registrations) {
                if (availableIds.contains(entry.id()) && signature.family().isInstance(entry.operation())) {
                    ids.add(entry.id());
                }
            }
            family.put("preferredId", preferences.path(signature.family().getName()).textValue());
        }
        return result;
    }
}
