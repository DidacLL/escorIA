package escoria.core;

import escoria.callable.Operation;
import escoria.callable.OperationCall;
import escoria.callable.OperationLookup;
import escoria.callable.RuntimeBindings;
import escoria.callable.NoInput;
import escoria.callable.computer.*;
import escoria.callable.learning.*;
import escoria.callable.recognition.*;
import escoria.callable.semantic.*;
import escoria.core.computer.ApplicationOperations;
import escoria.core.computer.ComputerOperations;
import escoria.core.computer.RunProgram;
import escoria.core.learning.ClassificationOperations;
import escoria.core.learning.StructuralOperations;
import escoria.core.recognition.*;
import escoria.core.semantic.*;
import escoria.callable.text.*;
import escoria.core.text.*;

import java.io.IOException;
import escoria.callable.files.*;
import escoria.core.files.DocumentOperations;
import escoria.core.files.FileOperations;
import escoria.core.files.FileProperties;
import escoria.core.files.MyersLineEdits;
import escoria.core.learning.NumericalOperations;

import java.awt.Desktop;
import java.awt.image.BufferedImage;
import java.net.URI;
import java.nio.file.Path;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

final class Operations implements OperationLookup, AutoCloseable {
    record Entry<I, O>(String id, String name, String description, Class<I> inputType,
                       Class<O> outputType, Operation<I, O> operation, Supplier<String> availability) {
        Entry(String id, String name, String description, Class<I> inputType,
              Class<O> outputType, Operation<I, O> operation) {
            this(id, name, description, inputType, outputType, operation, null);
        }

        boolean available() {
            return unavailableReason() == null;
        }

        String unavailableReason() {
            return availability == null ? null : availability.get();
        }

        O call(Object input) throws Exception {
            return operation.call(inputType.cast(input));
        }
    }

    private final Map<String, Entry<?, ?>> byId = new LinkedHashMap<>();
    private final Map<Operation<?, ?>, Entry<?, ?>> byInstance = new IdentityHashMap<>();
    private final Settings settings;
    private final E5Encoder encoder;
    private final NliJudgment nli;
    private final LogitChoice logits;

    Operations(RuntimeBindings bindings, Settings settings, OwnerInteractions interactions) {
        this.settings = settings;
        encoder = E5Encoder.register(settings);
        nli = NliJudgment.register(bindings, settings);
        logits = LogitChoice.register(bindings, settings);
        register(new Entry<>("files.properties", "File properties",
                "Read the kind, size and timestamps of a local path.",
                Path.class, FileInfo.class, new FileProperties(bindings)));
        register(new Entry<>("files.discover", "Discover files", "Walk a directory within caller-selected bounds.",
                DiscoverFilesInput.class, DiscoverFilesResult.class, new FileOperations.Discover(bindings)));
        register(new Entry<>("files.read-text", "Read text", "Decode a file using the specified character set.",
                ReadTextInput.class, String.class, new FileOperations.ReadText(bindings)));
        register(new Entry<>("files.read-bytes", "Read bytes", "Read the bytes of a regular file.",
                Path.class, byte[].class, new FileOperations.ReadBytes(bindings)));
        register(new Entry<>("files.write-text", "Write text", "Encode and write text using the specified character set.",
                WriteTextInput.class, Path.class, new FileOperations.WriteText(bindings)));
        register(new Entry<>("files.write-bytes", "Write bytes", "Write the supplied bytes.",
                WriteBytesInput.class, Path.class, new FileOperations.WriteBytes(bindings)));
        register(new Entry<>("files.copy", "Copy file", "Copy one regular file.",
                TransferFileInput.class, Path.class, new FileOperations.Copy(bindings)));
        register(new Entry<>("files.move", "Move file", "Move or rename one regular file.",
                TransferFileInput.class, Path.class, new FileOperations.Move(bindings)));
        register(new Entry<>("documents.text", "Acquire document text", "Read plain text, PDF or DOCX text.",
                DocumentTextInput.class, DocumentTextResult.class, new DocumentOperations.Read(bindings)));
        register(new Entry<>("documents.render-pdf-page", "Render PDF page", "Render a PDF page to an RGB raster.",
                RenderPdfPageInput.class, PageImage.class, new DocumentOperations.RenderPage(bindings)));
        register(new Entry<>("text.line-edits.myers", "Identify line edits", "Compute minimal line edits between two text versions.",
                TextVersions.class, TextEdits.class, new MyersLineEdits(bindings)));
        register(new Entry<>("owner.ask", "Ask the owner", "Ask a question and return the owner's reply.",
                OwnerQuestion.class, String.class, new OwnerAsk(bindings, interactions::requestOwner)));
        register(new Entry<>("owner.choose", "Ask the owner to choose",
                "Ask the owner to select one of the supplied alternatives.",
                OwnerChoiceRequest.class, OwnerChoice.class, new OwnerChoose(bindings)));
        register(new Entry<>("estimate.mean", "Arithmetic mean", "Mean of supplied decimal observations.",
                Observations.class, Estimate.class, new NumericalOperations.Mean(bindings)));
        register(new Entry<>("estimate.median", "Median", "Median of supplied decimal observations.",
                Observations.class, Estimate.class, new NumericalOperations.Median(bindings)));
        register(new Entry<>("estimate.mean.update", "Update mean statistics", "Add observations to retained count and sum.",
                UpdateMeanRequest.class, MeanState.class, new NumericalOperations.UpdateMean(bindings)));
        register(new Entry<>("estimate.mean.prepared", "Prepared mean", "Estimate from supplied count and sum.",
                MeanState.class, Estimate.class, new NumericalOperations.PreparedMean(bindings)));
        register(new Entry<>("rank.weighted", "Weighted ranking", "Rank alternatives by explicitly weighted numerical attributes.",
                WeightedSelectionRequest.class, RankedResult.class, new WeightedOperations.Rank(bindings)));
        register(new Entry<>("choose.weighted", "Weighted choice", "Choose the unique highest weighted score.",
                WeightedSelectionRequest.class, ChoiceResult.class, new WeightedOperations.Choose(bindings)));
        register(new Entry<>("judge.bounds", "Numerical bounds judgment", "Evaluate supplied observations against explicit inclusive bounds.",
                NumericJudgmentRequest.class, EvidenceVerdict.class, new WeightedOperations.JudgeBounds(bindings)));
        registerComputer(bindings);
        registerRecognition(bindings);
        registerSemantic(bindings);
        registerLearning(bindings);
        registerText(bindings);
    }

    private void registerComputer(RuntimeBindings bindings) {
        ApplicationOperations.registerSettings(settings);
        register(new Entry<>("computer.apps.discover", "Discover applications", "Discover configured and Windows Shell applications.",
                NoInput.class, ApplicationCatalog.class, new ApplicationOperations.Discover(bindings, settings)));
        register(new Entry<>("computer.apps.launch", "Launch application", "Dispatch the supplied application identity.",
                ApplicationRef.class, LaunchReceipt.class, new ApplicationOperations.Launch(bindings, settings)));
        register(new Entry<>("computer.file.open", "Open file", "Open a local file in its associated application.",
                Path.class, DispatchReceipt.class, new ComputerOperations.OpenFile(bindings),
                () -> ComputerOperations.desktopUnavailable(Desktop.Action.OPEN)));
        register(new Entry<>("computer.uri.open", "Open URI", "Open an absolute URI using the desktop.",
                URI.class, DispatchReceipt.class, new ComputerOperations.OpenUri(bindings),
                () -> ComputerOperations.desktopUnavailable(Desktop.Action.BROWSE)));
        register(new Entry<>("computer.program.run", "Run program", "Run the supplied executable and collect its outcome.",
                ProgramRequest.class, ProgramResult.class, new RunProgram(bindings)));
        register(new Entry<>("computer.clipboard.read", "Read clipboard", "Read text from the system clipboard.",
                NoInput.class, ClipboardText.class, new ComputerOperations.ReadClipboard(bindings),
                ComputerOperations::displayUnavailable));
        register(new Entry<>("computer.clipboard.write", "Write clipboard", "Set system clipboard text.",
                String.class, ClipboardWriteReceipt.class, new ComputerOperations.WriteClipboard(bindings),
                ComputerOperations::displayUnavailable));
        register(new Entry<>("computer.image.read", "Read image", "Decode a local image using an installed reader.",
                Path.class, BufferedImage.class, new ComputerOperations.ReadImage(bindings)));
        register(new Entry<>("computer.screen.capture", "Capture region", "Capture the supplied physical screen region.",
                ScreenRegion.class, BufferedImage.class, new ComputerOperations.CaptureScreen(bindings),
                ComputerOperations::displayUnavailable));
        register(new Entry<>("computer.processes.list", "Observe processes", "List the processes visible to this core.",
                NoInput.class, ProcessSnapshot.class, new ComputerOperations.ListProcesses(bindings)));
        register(new Entry<>("computer.system.observe", "Observe system", "Read available system resources.",
                SystemRequest.class, SystemObservation.class, new ComputerOperations.ObserveSystem(bindings)));
    }

    private void registerRecognition(RuntimeBindings bindings) {
        RecognitionSettings.register(settings, RecognitionSettings.bundledVoskLibrary());
        var ocr = new TesseractOcr(bindings, settings);
        var vosk = new VoskSpeech(bindings, settings);
        register(new Entry<>("recognition.ocr.tesseract", "Recognize image text", "Recognize text and pixel bounds with Tesseract.",
                OcrInput.class, OcrResult.class, ocr,
                ocr::unavailableReason));
        register(new Entry<>("recognition.speech.vosk", "Transcribe recording", "Recognize speech and word times with Vosk.",
                TranscribeInput.class, Transcript.class, vosk,
                vosk::unavailableReason));
    }

    private void registerSemantic(RuntimeBindings bindings) {
        var semantic = new SemanticSettings(settings);
        var lexicalPolicy = semantic.rankedPolicy(SemanticSettings.LEXICAL_POLICY);
        var choicePolicy = semantic.rankedPolicy(SemanticSettings.E5_POLICY);
        register(new Entry<>("compare.e5", "Compare encoded text", "Compare encoded queries by cosine.",
                TextPair.class, Score.class, new EncoderOperations.Compare(bindings, encoder), encoder::unavailableReason));
        register(new Entry<>("represent.e5", "Encode text", "Produce a reusable dense text representation.",
                EncodeTextRequest.class, DenseText.class, new EncoderOperations.Represent(bindings, encoder), encoder::unavailableReason));
        register(new Entry<>("rank.e5", "Encoder ranking", "Rank original candidates using query and passage vectors.",
                SelectionRequest.class, RankedResult.class, new EncoderOperations.Rank(bindings, encoder), encoder::unavailableReason));
        register(new Entry<>("retrieve.e5", "Encoder retrieval", "Retrieve semantic matches using the configured encoder.",
                RetrievalRequest.class, RetrievedResult.class, new EncoderOperations.Retrieve(bindings, encoder), encoder::unavailableReason));
        register(new Entry<>("choose.ranked.e5", "Choose by encoder ranking", "Resolve a semantic ranking with configured thresholds.",
                SelectionRequest.class, ChoiceResult.class, new SemanticOperations.ChooseRanked(bindings, "rank.e5", choicePolicy),
                () -> choicePolicy == null ? "Invalid encoder ranking policy" : encoder.unavailableReason()));
        register(new Entry<>("judge.evidence.nli", "Entailment judgment", "Judge evidence with a compatible entailment graph.",
                EvidenceClaim.class, EvidenceVerdict.class, nli, nli::unavailableReason));
        register(new Entry<>("choose.criterion.logits", "Criterion choice by label scores", "Score private choice labels in one forward pass.",
                CriterionChoiceRequest.class, ChoiceResult.class, logits, logits::unavailableReason));
        var chooseCompletion = new LocalCompletion(settings, "choose.criterion.constrained");
        var judgeCompletion = new LocalCompletion(settings, "judge.evidence.constrained");
        register(new Entry<>("compare.exact", "Exact text comparison", "Compare original text for exact equality.",
                TextPair.class, Score.class, SemanticOperations.Compare.exact(bindings)));
        register(new Entry<>("compare.edit", "Edit similarity", "Compare normalized text by edit distance.",
                TextPair.class, Score.class, SemanticOperations.Compare.edit(bindings)));
        register(new Entry<>("compare.tokens", "Token similarity", "Compare normalized distinct tokens.",
                TextPair.class, Score.class, SemanticOperations.Compare.tokens(bindings)));
        register(new Entry<>("represent.lexical", "Lexical representation", "Produce a reusable sparse lexical representation.",
                TextInput.class, SparseText.class, new SemanticOperations.RepresentLexical(bindings)));
        register(new Entry<>("rank.lexical", "Lexical ranking", "Rank original items by lexical overlap.",
                SelectionRequest.class, RankedResult.class, new SemanticOperations.RankLexical(bindings)));
        register(new Entry<>("retrieve.lexical", "Lexical retrieval", "Retrieve items with positive lexical relevance.",
                RetrievalRequest.class, RetrievedResult.class, new SemanticOperations.RetrieveLexical(bindings)));
        register(new Entry<>("retrieve.prepared.lexical", "Prepared lexical retrieval", "Retrieve using supplied lexical representations.",
                SparseRetrievalRequest.class, RetrievedResult.class, new SemanticOperations.RetrieveSparse(bindings)));
        register(new Entry<>("retrieve.prepared.e5", "Prepared dense retrieval", "Retrieve using compatible supplied dense representations.",
                DenseRetrievalRequest.class, RetrievedResult.class, new SemanticOperations.RetrieveDense(bindings)));
        register(new Entry<>("choose.alias", "Choose by alias", "Resolve an unambiguous exact normalized name or alias.",
                SelectionRequest.class, ChoiceResult.class, new SemanticOperations.ChooseAlias(bindings)));
        register(new Entry<>("choose.ranked.lexical", "Choose by lexical ranking", "Resolve a unique lexical leader subject to configured thresholds.",
                SelectionRequest.class, ChoiceResult.class, new SemanticOperations.ChooseRanked(bindings, "rank.lexical", lexicalPolicy),
                () -> lexicalPolicy == null ? "Invalid lexical ranking policy" : null));
        register(new Entry<>("judge.text-condition", "Judge text condition", "Test a literal or regex condition against supplied text.",
                JudgeRequest.class, Judgment.class, new SemanticOperations.JudgeText(bindings)));
        register(new Entry<>("choose.criterion.rules", "Rule-based criterion choice", "Apply configured selection rules to the original candidates.",
                CriterionChoiceRequest.class, ChoiceResult.class, new RuleOperations.Choose(bindings, semantic),
                () -> semantic.configuredRuleFile(SemanticSettings.CHOICE_RULES) == null ? "Configure a choice rule file" : null));
        register(new Entry<>("judge.evidence.rules", "Rule-based evidence judgment", "Apply configured predicates for support or contradiction.",
                EvidenceClaim.class, EvidenceVerdict.class, new RuleOperations.Judge(bindings, semantic),
                () -> semantic.configuredRuleFile(SemanticSettings.JUDGMENT_RULES) == null ? "Configure an evidence rule file" : null));
        register(new Entry<>("choose.criterion.constrained", "Constrained criterion choice", "Use constrained decoding to choose from supplied candidates.",
                CriterionChoiceRequest.class, ChoiceResult.class, new DecisionOperations.ChooseConstrained(bindings, chooseCompletion),
                chooseCompletion::unavailableReason));
        register(new Entry<>("judge.evidence.constrained", "Constrained evidence judgment", "Use constrained decoding to judge a supplied claim.",
                EvidenceClaim.class, EvidenceVerdict.class, new DecisionOperations.JudgeConstrained(bindings, judgeCompletion),
                judgeCompletion::unavailableReason));
    }

    private void registerLearning(RuntimeBindings bindings) {
        ClassificationOperations.registerSettings(settings);
        register(new Entry<>("classify.examples.nearest", "Classify by nearest example", "Select a label by maximum lexical similarity.",
                ClassifyExamplesRequest.class, Classification.class, new ClassificationOperations.Nearest(bindings, settings),
                () -> invalidSettings(ClassificationOperations.NEAREST)));
        register(new Entry<>("classify.examples.nb", "Classify by naive Bayes", "Fit and classify with multinomial naive Bayes.",
                ClassifyExamplesRequest.class, Classification.class, new ClassificationOperations.FromExamples(bindings, settings),
                () -> invalidSettings(ClassificationOperations.NB)));
        register(new Entry<>("classify.nb.fit", "Fit naive Bayes", "Produce reusable per-label document and token counts.",
                FitNbRequest.class, NbModel.class, new ClassificationOperations.Fit(bindings)));
        register(new Entry<>("classify.nb.fitted", "Classify with fitted counts", "Classify using supplied multinomial counts.",
                ClassifyNbRequest.class, Classification.class, new ClassificationOperations.Fitted(bindings, settings),
                () -> invalidSettings(ClassificationOperations.NB)));
        register(new Entry<>("match.keys", "Match keys", "Match keys that occur exactly once on each side.",
                MatchKeysRequest.class, Correspondences.class, new StructuralOperations.MatchKeys(bindings)));
        register(new Entry<>("match.weighted", "Match weighted pairs", "Maximize total supplied weight in a one-to-one assignment.",
                WeightedMatchRequest.class, WeightedMatch.class, new StructuralOperations.MatchWeighted(bindings)));
        register(new Entry<>("allocate.feasible.search", "Find feasible allocation", "Search for a feasible placement within the supplied budget.",
                AllocationRequest.class, AllocationResult.class, new StructuralOperations.Allocate(bindings)));
    }

    private void registerText(RuntimeBindings bindings) {
        ExtractiveSummary.registerSettings(settings);
        var dictionary = new TextOperations.Dictionary(bindings, settings);
        var lexicalSummary = new ExtractiveSummary(bindings, settings, null);
        var semanticSummary = new ExtractiveSummary(bindings, settings, encoder);
        var qa = new ExtractiveQa(bindings, settings);
        register(new Entry<>("text.extract.qa", "Extract answers", "Find original context spans with an extractive QA graph.",
                EvidenceRequest.class, EvidenceResult.class, qa, qa::unavailableReason));
        var abstractive = new LocalCompletion(settings, "text.summarize.abstractive");
        var generate = new LocalCompletion(settings, "text.reformulate.generate");
        register(new Entry<>("text.extract.regex", "Extract regex matches", "Find original spans using a Java regular expression.",
                PatternExtractionRequest.class, EvidenceResult.class, new TextOperations.Regex(bindings)));
        register(new Entry<>("text.extract.literal", "Extract literal matches", "Find original spans matching a literal expression.",
                LiteralExtractionRequest.class, EvidenceResult.class, new TextOperations.Literal(bindings)));
        register(new Entry<>("text.extract.dictionary", "Extract dictionary matches", "Find original spans from configured literal alternatives.",
                DictionaryExtractionRequest.class, EvidenceResult.class, dictionary, dictionary::unavailableReason));
        register(new Entry<>("text.extract.fields", "Extract labelled fields", "Find original values of explicit text fields.",
                FieldExtractionRequest.class, EvidenceResult.class, new TextOperations.Fields(bindings)));
        register(new Entry<>("text.summarize.extractive", "Lexical extractive summary", "Select whole original sentences using lexical evidence.",
                SummaryRequest.class, SummaryResult.class, lexicalSummary, lexicalSummary::unavailableReason));
        register(new Entry<>("text.summarize.e5", "Encoder extractive summary", "Select original sentences using encoder relevance.",
                SummaryRequest.class, SummaryResult.class, semanticSummary, semanticSummary::unavailableReason));
        register(new Entry<>("text.summarize.abstractive", "Abstractive summary", "Generate a same-language summary within the requested bound.",
                SummaryRequest.class, SummaryResult.class, new GenerativeText.Abstractive(bindings, abstractive), abstractive::unavailableReason));
        register(new Entry<>("text.reformulate.lines", "Format lines", "Format nonblank lines as a list or paragraph.",
                LineFormatRequest.class, ReformulationResult.class, new TextOperations.Lines(bindings)));
        register(new Entry<>("text.reformulate.dictionary", "Rewrite by dictionary", "Make single-pass literal replacements.",
                DictionaryRewriteRequest.class, ReformulationResult.class, new TextOperations.Rewrite(bindings)));
        register(new Entry<>("text.reformulate.template", "Fill template", "Substitute literal named placeholders.",
                TemplateRequest.class, ReformulationResult.class, new TextOperations.Template(bindings)));
        register(new Entry<>("text.reformulate.generate", "Generate reformulation", "Generate a same-language rewrite.",
                ReformulationRequest.class, ReformulationResult.class, new GenerativeText.Generate(bindings, generate), generate::unavailableReason));
    }

    @Override
    public void close() throws IOException {
        try (encoder; nli; logits) {
            // Close the native sessions owned by the registered Operations.
        }
    }

    private String invalidSettings(String group) {
        var problems = settings.assessed(group).problems();
        return problems.isEmpty() ? null : String.join(", ", problems);
    }

    /** Registration occurs during startup, before any client can resolve a reference. */
    <I, O> void register(Entry<I, O> entry) {
        if (entry.id().isBlank() || byId.containsKey(entry.id()) || byInstance.containsKey(entry.operation())) {
            throw new IllegalArgumentException("Invalid or duplicate Operation registration: " + entry.id());
        }
        var family = Families.forOperation(entry.operation());
        if (family != null && (family.inputType() != entry.inputType() || family.outputType() != entry.outputType())) {
            throw new IllegalArgumentException("Incompatible declaration for " + family.family().getName()
                    + ": " + entry.id());
        }
        byId.put(entry.id(), entry);
        byInstance.put(entry.operation(), entry);
    }

    Collection<Entry<?, ?>> entries() {
        return byId.values();
    }

    Entry<?, ?> entryOf(Operation<?, ?> operation) {
        return byInstance.get(operation);
    }

    Entry<?, ?> resolve(String id) {
        var entry = byId.get(id);
        if (entry == null) throw new IllegalArgumentException("Unknown Operation: " + id);
        String unavailable = entry.unavailableReason();
        if (unavailable != null) {
            throw new IllegalArgumentException("Unavailable Operation " + id + ": " + unavailable);
        }
        return entry;
    }

    Entry<?, ?> select(Class<? extends OperationCall<?, ?>> family, String implementationId) {
        if (implementationId != null) return compatible(implementationId, family);

        var preference = settings.preferred(family.getName());
        if (preference != null) {
            try {
                return compatible(preference, family);
            } catch (IllegalArgumentException reason) {
                throw new IllegalArgumentException("Saved preference for " + family.getName() + ": "
                        + reason.getMessage(), reason);
            }
        }

        var members = entries().stream().filter(Entry::available)
                .filter(entry -> family.isInstance(entry.operation())).toList();
        if (members.isEmpty()) throw new IllegalArgumentException("No available member of " + family.getName());
        if (members.size() > 1) throw new IllegalArgumentException("Select an implementation of " + family.getName());
        return members.getFirst();
    }

    private Entry<?, ?> compatible(String id, Class<? extends OperationCall<?, ?>> contract) {
        var entry = resolve(id);
        if (!contract.isInstance(entry.operation())) {
            throw new IllegalArgumentException(id + " does not implement " + contract.getName());
        }
        return entry;
    }

    @Override
    public <F extends OperationCall<?, ?>> F require(String id, Class<F> contract) {
        return contract.cast(compatible(id, contract).operation());
    }

    @Override
    @SuppressWarnings("unchecked") // Both class tokens are checked against the typed registration.
    public <I, O> OperationCall<I, O> require(String id, Class<I> inputType, Class<O> outputType) {
        var entry = resolve(id);
        if (inputType != entry.inputType() || outputType != entry.outputType()) {
            throw new IllegalArgumentException("Incompatible input or output for " + id);
        }
        return (OperationCall<I, O>) entry.operation();
    }

    @Override
    public <F extends OperationCall<?, ?>> F preferred(Class<F> contract) {
        return contract.cast(select(contract, null).operation());
    }
}
