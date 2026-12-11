package escoria.callable;

import escoria.callable.computer.ApplicationCatalog;
import escoria.callable.computer.ApplicationEntry;
import escoria.callable.computer.ApplicationRef;
import escoria.callable.files.PageImage;
import escoria.callable.files.SourceRef;
import escoria.callable.learning.Classification;
import escoria.callable.learning.ClassifyExamples;
import escoria.callable.learning.ClassifyExamplesRequest;
import escoria.callable.learning.ClassifyNbRequest;
import escoria.callable.learning.FitNbRequest;
import escoria.callable.learning.NbModel;
import escoria.callable.recognition.OcrInput;
import escoria.callable.recognition.OcrLayout;
import escoria.callable.recognition.OcrResult;
import escoria.callable.recognition.RecognizeImageText;
import escoria.callable.semantic.ChoiceResult;
import escoria.callable.semantic.ChooseByCriterion;
import escoria.callable.semantic.CriterionChoiceRequest;
import escoria.callable.semantic.EvidenceClaim;
import escoria.callable.semantic.EvidenceVerdict;
import escoria.callable.semantic.JudgeEvidence;
import escoria.callable.semantic.NumericBounds;
import escoria.callable.semantic.NumericJudgmentRequest;
import escoria.callable.semantic.WeightedCandidate;
import escoria.callable.semantic.WeightedSelectionRequest;
import escoria.callable.semantic.ChooseText;
import escoria.callable.semantic.DenseText;
import escoria.callable.semantic.E5Role;
import escoria.callable.semantic.SelectionRequest;
import escoria.callable.semantic.TextCandidate;
import escoria.callable.text.DictionaryExtractionRequest;
import escoria.callable.text.DictionaryRewriteRequest;
import escoria.callable.text.FieldExtractionRequest;
import escoria.callable.text.LiteralExtractionRequest;
import escoria.callable.text.TemplateRequest;
import escoria.callable.text.EvidenceRequest;
import escoria.callable.text.EvidenceResult;
import escoria.callable.text.ExtractEvidence;
import escoria.callable.text.TextPart;
import escoria.callable.text.TextSpan;

import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

final class TypedCompositions {

    static final class FitThenClassify extends Routine<ClassifyExamplesRequest, Classification>
            implements ClassifyExamples {
        FitThenClassify(RuntimeBindings bindings) {
            super(bindings);
        }

        @Override
        protected Classification execute(ClassifyExamplesRequest input) throws Exception {
            var model = operations().require("classify.nb.fit", FitNbRequest.class, NbModel.class)
                    .call(new FitNbRequest(input.examples()));
            return operations().require("classify.nb.fitted", ClassifyNbRequest.class, Classification.class)
                    .call(new ClassifyNbRequest(input.text(), model));
        }
    }

    static EvidenceResult extractFromPage(PageImage page, String sourceId,
                                          RecognizeImageText ocr, ExtractEvidence extract) throws Exception {
        var recognized = ocr.call(new OcrInput(page.image(), List.of("ca"), OcrLayout.AUTO));
        var source = new TextPart(sourceId, recognized.text());
        return extract.call(new EvidenceRequest(List.of(source), "total", 1));
    }

    static Optional<ApplicationRef> chooseApplication(ApplicationCatalog catalog, String query,
                                                      ChooseText chooser) throws Exception {
        var entries = catalog.entries();
        var candidates = new ArrayList<TextCandidate>();
        for (int i = 0; i < entries.size(); i++) {
            candidates.add(new TextCandidate(Integer.toString(i), entries.get(i).displayName(), List.of()));
        }
        var choice = chooser.call(new SelectionRequest(query, candidates));
        return choice.selectedId().map(id -> entries.get(Integer.parseInt(id)).ref());
    }

    private static void verifyDenseText() {
        for (int dimension : new int[]{1, 3, 384, 768}) {
            float[] values = new float[dimension];
            values[0] = 1;
            var vector = new DenseText(E5Role.QUERY, values);
            values[0] = 0;
            vector.values()[0] = 0;
            if (vector.values().length != dimension || vector.values()[0] != 1
                    || !vector.equals(new DenseText(E5Role.QUERY, vector.values()))) {
                throw new AssertionError("Lost vector dimensions, defensive copies or value equality");
            }
        }
        for (float[] invalid : new float[][]{{}, {0}, {2}, {Float.NaN}, {Float.POSITIVE_INFINITY}}) {
            try {
                new DenseText(E5Role.QUERY, invalid);
                throw new AssertionError("Accepted invalid dense vector");
            } catch (IllegalArgumentException expected) {
                // Invalid vector is not a computational outcome.
            }
        }
    }

    private static void verifyRecoveredDeclarations() throws Exception {
        var attributes = new HashMap<>(Map.of("time", 8.0));
        var candidate = new WeightedCandidate("train", attributes);
        var candidates = new ArrayList<>(List.of(candidate));
        var weights = new HashMap<>(Map.of("time", -1.0));
        var weighted = new WeightedSelectionRequest(candidates, weights);
        attributes.clear();
        candidates.clear();
        weights.clear();
        if (weighted.candidates().size() != 1
                || weighted.candidates().getFirst().attributes().size() != 1
                || weighted.weights().size() != 1) throw new AssertionError("Lost weighted inputs");
        var observations = new HashMap<>(Map.of("time", 8.0));
        var bounds = new HashMap<>(Map.of("time", new NumericBounds(Optional.empty(), Optional.of(9.0))));
        var numerical = new NumericJudgmentRequest(observations, bounds);
        observations.clear();
        bounds.clear();
        if (numerical.observations().size() != 1 || numerical.bounds().size() != 1)
            throw new AssertionError("Lost bounds");
        var sources = new ArrayList<>(List.of(new TextPart("p", "Due: Tuesday")));
        var literal = new LiteralExtractionRequest(sources, "Due", 1);
        var dictionary = new DictionaryExtractionRequest(sources, "deadline", 1);
        var field = new FieldExtractionRequest(sources, "Due", 1);
        sources.clear();
        if (literal.sources().size() != 1 || dictionary.sources().size() != 1 || field.sources().size() != 1)
            throw new AssertionError("Lost source parts");
        var replacements = new HashMap<>(Map.of("Tue", "Tuesday"));
        var rewrite = new DictionaryRewriteRequest("Tue", replacements);
        var template = new TemplateRequest("{{Tue}}", replacements);
        replacements.clear();
        if (rewrite.replacements().size() != 1 || template.values().size() != 1)
            throw new AssertionError("Lost replacement maps");
        ChooseByCriterion choice = input -> new ChoiceResult(Optional.of(input.candidates().getFirst().id()));
        OperationCall<CriterionChoiceRequest, ChoiceResult> typedChoice = choice;
        if (!typedChoice.call(new CriterionChoiceRequest("condition",
                List.of(new TextCandidate("x", "description", List.of())))).selectedId().orElseThrow().equals("x"))
            throw new AssertionError("Typed criterion choice");
        JudgeEvidence judge = input -> EvidenceVerdict.UNDETERMINED;
        OperationCall<EvidenceClaim, EvidenceVerdict> typedJudge = judge;
        if (typedJudge.call(new EvidenceClaim("material", "claim")) != EvidenceVerdict.UNDETERMINED)
            throw new AssertionError("Typed evidence judgment");
    }

    public static void main(String[] args) throws Exception {
        verifyDenseText();
        verifyRecoveredDeclarations();
        var source = new SourceRef(Path.of("fixture.pdf").toAbsolutePath(), 2);
        var raster = new BufferedImage(4, 4, BufferedImage.TYPE_INT_RGB);
        var page = new PageImage(source, 144, raster);
        var evidence = extractFromPage(page, "page-2", input -> {
            if (input.image() != raster) {
                throw new AssertionError("Page raster must reach OCR unchanged");
            }
            return new OcrResult("total 12", 4, 4, List.of());
        }, request -> {
            var part = request.sources().getFirst();
            return new EvidenceResult(List.of(new TextSpan(part.sourceId(), 0, 5, part.text().substring(0, 5))));
        });
        if (!evidence.spans().equals(List.of(new TextSpan("page-2", 0, 5, "total")))) {
            throw new AssertionError("Lost source text or identity in OCR to extraction composition");
        }

        var first = new ApplicationEntry(new ApplicationRef("fixture", "A"), "Editor");
        var second = new ApplicationEntry(new ApplicationRef("fixture", "B"), "Editor");
        var catalog = new ApplicationCatalog(List.of(first, second), List.of());
        ChooseText pickSecond = input -> new ChoiceResult(Optional.of(input.candidates().get(1).id()));
        if (!chooseApplication(catalog, "Editor", pickSecond).orElseThrow().equals(second.ref())) {
            throw new AssertionError("Duplicate display names must retain distinct launch references");
        }
        if (chooseApplication(catalog, "absent", input -> new ChoiceResult(Optional.empty())).isPresent()) {
            throw new AssertionError("Absent choice must stay unresolved");
        }
    }
}
