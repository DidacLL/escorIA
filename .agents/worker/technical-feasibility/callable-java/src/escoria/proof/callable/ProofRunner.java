package escoria.proof.callable;

import escoria.proof.callable.api.Operation;
import escoria.proof.callable.api.OperationCall;
import escoria.proof.callable.api.Routine;
import escoria.proof.callable.builtins.DirectGenericCompareText;
import escoria.proof.callable.builtins.FailingTextChooser;
import escoria.proof.callable.builtins.LexicalCompareText;
import escoria.proof.callable.builtins.MutablePayload;
import escoria.proof.callable.builtins.MutatingOperation;
import escoria.proof.callable.builtins.OwnerInputOperation;
import escoria.proof.callable.builtins.OwnerPrompt;
import escoria.proof.callable.builtins.ParameterizedStandaloneOp;
import escoria.proof.callable.builtins.PeakCompareWaveform;
import escoria.proof.callable.builtins.RegexTextChooser;
import escoria.proof.callable.builtins.SameSignatureNonChooser;
import escoria.proof.callable.builtins.ScoringTextChooser;
import escoria.proof.callable.builtins.ThrowingOperation;
import escoria.proof.callable.builtins.TriageRequest;
import escoria.proof.callable.builtins.TriageResult;
import escoria.proof.callable.builtins.WordStatsOperation;
import escoria.proof.callable.builtins.WordStatsRequest;
import escoria.proof.callable.builtins.WordStatsResult;
import escoria.proof.callable.families.ChooseText;
import escoria.proof.callable.families.Compare;
import escoria.proof.callable.families.CompareText;
import escoria.proof.callable.families.CompareWaveform;
import escoria.proof.callable.families.ComparisonPair;
import escoria.proof.callable.families.ComparisonScore;
import escoria.proof.callable.families.TextChoiceRequest;
import escoria.proof.callable.families.Waveform;
import escoria.proof.callable.runtime.CallRecord;
import escoria.proof.callable.runtime.ExecutionObserver;
import escoria.proof.callable.runtime.OperationRegistry;
import escoria.proof.callable.runtime.RoutineGenerator;
import escoria.proof.callable.runtime.RoutineGenerator.CompilationDiagnostic;
import escoria.proof.callable.runtime.RoutineGenerator.CompilationOutcome;
import escoria.proof.callable.runtime.RoutineGenerator.LoadedRoutine;
import escoria.proof.callable.runtime.RoutineGenerator.RoutineSpec;
import java.io.IOException;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Isolated executable proof harness for escorIA Issue #24:
 * typed callable model, generic families, owner-authored Routine bodies,
 * reference selection, and actual call-boundary observation.
 */
public final class ProofRunner {
    private static final List<String> STANDARD_ROUTINE_IMPORTS = List.of(
            "escoria.proof.callable.api.*",
            "escoria.proof.callable.families.*",
            "escoria.proof.callable.builtins.*",
            "java.util.*");

    private final Path bodiesDir;
    private final Path tempRoot;
    private final List<URLClassLoader> openedLoaders = new ArrayList<>();
    private final List<String> passed = new ArrayList<>();
    private final List<String> findings = new ArrayList<>();

    public ProofRunner(Path bodiesDir, Path tempRoot) {
        this.bodiesDir = bodiesDir;
        this.tempRoot = tempRoot;
    }

    public static void main(String[] args) throws Exception {
        Path bodiesDir = args.length > 0
                ? Path.of(args[0]).toAbsolutePath().normalize()
                : Path.of("bodies").toAbsolutePath().normalize();
        if (!Files.isDirectory(bodiesDir)) {
            throw new IllegalArgumentException("Bodies directory not found: " + bodiesDir);
        }
        Path tempRoot = Files.createTempDirectory("escoria-callable-proof-");
        ProofRunner runner = new ProofRunner(bodiesDir, tempRoot);
        try {
            runner.runAll();
        } finally {
            runner.cleanup();
        }
    }

    private void runAll() throws Exception {
        System.out.println("=== escorIA Issue #24 Callable Proof ===");
        System.out.println("Java: " + System.getProperty("java.version")
                + " (" + System.getProperty("java.vm.name") + " " + System.getProperty("java.vm.version") + ")");
        System.out.println("OS:   " + System.getProperty("os.name")
                + " " + System.getProperty("os.version") + " (" + System.getProperty("os.arch") + ")");
        System.out.println("Bodies: " + bodiesDir);
        System.out.println();

        // Shared logging sink for verifying java.util.logging integration
        Logger logger = Logger.getLogger("escoria.proof.callable.observer");
        logger.setUseParentHandlers(false);
        logger.setLevel(Level.ALL);
        List<LogRecord> logRecords = new CopyOnWriteArrayList<>();
        Handler memoryHandler = new Handler() {
            @Override
            public void publish(LogRecord record) {
                logRecords.add(record);
            }

            @Override
            public void flush() {}

            @Override
            public void close() {}
        };
        logger.addHandler(memoryHandler);

        OperationRegistry registry = new OperationRegistry();
        ExecutionObserver observer = new ExecutionObserver(registry, registry::idOf, logger);
        RoutineGenerator generator = new RoutineGenerator();

        // Register built-ins
        registry.register("word-stats", new WordStatsOperation(observer));
        registry.register("regex-text", new RegexTextChooser(observer));
        registry.register("scoring-text", new ScoringTextChooser(observer));
        registry.register("failing-text", new FailingTextChooser(observer));
        registry.register("non-chooser-same-sig", new SameSignatureNonChooser(observer));
        registry.register("compare-text-lexical", new LexicalCompareText(observer));
        registry.register("compare-text-direct-generic", new DirectGenericCompareText(observer));
        registry.register("compare-waveform-peak", new PeakCompareWaveform(observer));
        registry.register(
                "ask-owner-choice",
                new OwnerInputOperation(
                        observer,
                        new escoria.proof.callable.builtins.OwnerPromptBridge() {
                            @Override
                            public <A> A requestOwner(String prompt, Class<A> answerType) {
                                return answerType.cast("quarterly-budget-2026.csv");
                            }
                        }));
        MutatingOperation mutatingOpInstance = new MutatingOperation(observer);
        registry.register("mutating-op", mutatingOpInstance);
        registry.register("throwing-op", new ThrowingOperation(observer));
        registry.register("param-standalone", new ParameterizedStandaloneOp(observer));

        // Compile and register owner-authored Routines from verbatim .body files
        LoadedRoutine fallbackChooser = loadRoutine(
                generator,
                observer,
                "routine-fallback-chooser",
                "Routine_fallback_chooser",
                "TextChoiceRequest",
                "Optional<String>",
                "ChooseText",
                ChooseText.class,
                "fallback-chooser.body");
        registry.register("routine-fallback-chooser", fallbackChooser.instance());

        LoadedRoutine compareTextRoutine = loadRoutine(
                generator,
                observer,
                "routine-compare-text",
                "Routine_compare_text",
                "ComparisonPair<String>",
                "ComparisonScore",
                "CompareText",
                CompareText.class,
                "compare-text-routine.body");
        registry.register("routine-compare-text", compareTextRoutine.instance());

        LoadedRoutine outerTriage = loadRoutine(
                generator,
                observer,
                "routine-outer-triage",
                "Routine_outer_triage",
                "TriageRequest",
                "TriageResult",
                null,
                null,
                "outer-triage.body");
        registry.register("routine-outer-triage", outerTriage.instance());

        LoadedRoutine ownerThreadRoutine = loadRoutine(
                generator,
                observer,
                "routine-owner-thread",
                "Routine_owner_thread",
                "WordStatsRequest",
                "WordStatsResult",
                null,
                null,
                "owner-thread-routine.body");
        registry.register("routine-owner-thread", ownerThreadRoutine.instance());

        // Execute proof sections
        testP1StandaloneOperation(registry, observer, logRecords);
        testP2FamilyConformanceVsSignatureMatch(registry, observer);
        testP3RoutineLoadingAndIdentity(fallbackChooser, compareTextRoutine, outerTriage);
        testP4ReferenceSelectionAndFailures(registry, observer);
        testP5GenericsAndTypeErasure(registry, observer, generator);
        testP6ObservationIdentityMutationExceptionsConcurrencyAndThreads(
                registry, observer, logRecords, mutatingOpInstance);
        testP7OwnerBodyErgonomicsAndBoundaryProbes(registry, observer, generator);

        System.out.println();
        System.out.println("=== SUMMARY ===");
        System.out.println("Passed checks: " + passed.size());
        for (String p : passed) {
            System.out.println("  [PASS] " + p);
        }
        System.out.println();
        System.out.println("Concrete design findings evidenced (" + findings.size() + "):");
        for (int i = 0; i < findings.size(); i++) {
            System.out.println("  [F" + (i + 1) + "] " + findings.get(i));
        }
    }

    private LoadedRoutine loadRoutine(
            RoutineGenerator generator,
            ExecutionObserver observer,
            String stableId,
            String className,
            String inputExpr,
            String outputExpr,
            String familyExpr,
            Class<?> expectedFamily,
            String bodyFile) throws Exception {
        String body = Files.readString(bodiesDir.resolve(bodyFile), StandardCharsets.UTF_8);
        RoutineSpec spec = new RoutineSpec(
                stableId,
                "escoria.proof.callable.generated",
                className,
                inputExpr,
                outputExpr,
                familyExpr,
                STANDARD_ROUTINE_IMPORTS,
                body);
        LoadedRoutine loaded = generator.compileAndLoad(
                spec, expectedFamily, observer, tempRoot.resolve(className));
        openedLoaders.add(loaded.classLoader());
        return loaded;
    }

    private void testP1StandaloneOperation(
            OperationRegistry registry,
            ExecutionObserver observer,
            List<LogRecord> logRecords) throws Exception {
        observer.clearRecords();
        logRecords.clear();

        OperationCall<WordStatsRequest, WordStatsResult> op =
                registry.require("word-stats", WordStatsRequest.class, WordStatsResult.class);
        WordStatsResult result = observer.runExecution(
                "exec-p1", () -> op.call(new WordStatsRequest("local personal assistant")));

        check(result.wordCount() == 3 && result.longestWord().equals("assistant"),
                "Standalone word-stats returned unexpected result: " + result);

        List<CallRecord> recs = observer.recordsForExecution("exec-p1");
        check(recs.size() == 1, "Expected 1 call record, got " + recs.size());
        CallRecord rec = recs.getFirst();
        check(rec.parentCallId() == null, "Root call must have null parentCallId");
        check(rec.operationId().equals("word-stats"), "Expected operationId word-stats");
        check(rec.effects().equals(List.of("analyzed 3 words")), "Expected explicit effect");
        check(rec.elapsedNanos() >= 0, "Elapsed nanos must be non-negative");
        check(!logRecords.isEmpty(), "Expected java.util.logging record on call exit");

        expectThrows(IllegalArgumentException.class,
                () -> registry.require("word-stats", String.class, WordStatsResult.class));
        expectThrows(IllegalArgumentException.class,
                () -> registry.require("word-stats", WordStatsRequest.class, String.class));
        expectThrows(IllegalArgumentException.class,
                () -> registry.require("word-stats", Object.class, Object.class));

        pass("P1: Standalone reifiable Operation lookup, typed call, mismatch/Object rejection, and JUL observation");
    }

    private void testP2FamilyConformanceVsSignatureMatch(
            OperationRegistry registry, ExecutionObserver observer) throws Exception {
        ChooseText regex = registry.require("regex-text", ChooseText.class);
        ChooseText scoring = registry.require("scoring-text", ChooseText.class);

        Optional<String> miss = observer.runExecution(
                "exec-p2-miss",
                () -> regex.call(new TextChoiceRequest(List.of("notes.txt", "todo.md"), "invoice")));
        check(miss.isEmpty(), "No-match must return Optional.empty() as ordinary outcome");

        Optional<String> hit = observer.runExecution(
                "exec-p2-hit",
                () -> scoring.call(new TextChoiceRequest(
                        List.of("notes.txt", "quarterly-budget-2026.csv"), "budget 2026")));
        check(hit.equals(Optional.of("quarterly-budget-2026.csv")),
                "Scoring chooser returned unexpected winner: " + hit);

        // Same <TextChoiceRequest, Optional<String>> signature without implementing ChooseText MUST fail
        expectThrows(IllegalArgumentException.class,
                () -> registry.require("non-chooser-same-sig", ChooseText.class));

        pass("P2: Family conformance vs matching-signature-only rejection and ordinary no-answer outcome");
    }

    private void testP3RoutineLoadingAndIdentity(
            LoadedRoutine fallbackChooser,
            LoadedRoutine compareTextRoutine,
            LoadedRoutine outerTriage) {
        check(Routine.class.isInstance(fallbackChooser.instance()), "Fallback must be Routine");
        check(ChooseText.class.isInstance(fallbackChooser.instance()),
                "Child URLClassLoader Routine must share parent ChooseText type");
        check(CompareText.class.isInstance(compareTextRoutine.instance()),
                "Child URLClassLoader Routine must share parent CompareText type");
        check(Routine.class.isInstance(outerTriage.instance()), "Outer triage must be standalone Routine");
        check(!ChooseText.class.isInstance(outerTriage.instance()),
                "Standalone Routine must not implement ChooseText");
        check(fallbackChooser.loadedClass().getClassLoader() != Operation.class.getClassLoader(),
                "Routine should load in a child URLClassLoader");
        check(fallbackChooser.loadedClass().getClassLoader().getParent()
                        == Operation.class.getClassLoader(),
                "Child loader parent must be application class loader");

        pass("P3: Verbatim owner execute() bodies compiled via jdk.compiler 25 and loaded via child URLClassLoader");
    }

    private void testP4ReferenceSelectionAndFailures(
            OperationRegistry registry, ExecutionObserver observer) throws Exception {
        // Single eligible implementation -> preferred() works without explicit saved preference
        CompareWaveform singleWave = registry.preferred(CompareWaveform.class);
        ComparisonScore waveScore = observer.runExecution(
                "exec-p4-single",
                () -> singleWave.call(new ComparisonPair<>(
                        new Waveform(new double[] {0.2, 0.8}),
                        new Waveform(new double[] {-0.8, 0.1}))));
        check(Math.abs(waveScore.score() - 1.0) < 1e-9, "Expected equal peak waveform score 1.0");

        // Multiple eligible ChooseText implementations with NO preference -> must fail (no invented ranking)
        registry.setPreference(ChooseText.class, null);
        expectThrows(IllegalStateException.class, () -> registry.preferred(ChooseText.class));

        // Preference pointing to built-in
        registry.setPreference(ChooseText.class, "scoring-text");
        check(registry.idOf((Operation<?, ?>) registry.preferred(ChooseText.class)).equals("scoring-text"),
                "Preferred should resolve built-in scoring-text");

        // Preference switched to Routine (interchangeability!)
        registry.setPreference(ChooseText.class, "routine-fallback-chooser");
        check(registry.idOf((Operation<?, ?>) registry.preferred(ChooseText.class))
                        .equals("routine-fallback-chooser"),
                "Preferred should resolve compatible Routine interchangeably");

        // Preference pointing to a removed ID -> MUST fail, NO silent fallback
        registry.register("temp-chooser", new RegexTextChooser(observer));
        registry.setPreference(ChooseText.class, "temp-chooser");
        registry.unregister("temp-chooser");
        expectThrows(NoSuchElementException.class, () -> registry.preferred(ChooseText.class));
        expectThrows(NoSuchElementException.class, () -> registry.require("temp-chooser", ChooseText.class));

        // Execution-time transient resource failure -> propagates exact IOException, NO silent fallback
        registry.setPreference(ChooseText.class, "failing-text");
        observer.clearRecords();
        IOException ioEx = expectThrows(
                IOException.class,
                () -> observer.runExecution(
                        "exec-p4-fail",
                        () -> registry.preferred(ChooseText.class)
                                .call(new TextChoiceRequest(List.of("a.txt"), "x"))));
        check(ioEx.getMessage().contains("simulated model weights unavailable"),
                "Unexpected failure message: " + ioEx.getMessage());
        List<CallRecord> failRecs = observer.recordsForExecution("exec-p4-fail");
        check(failRecs.size() == 1 && !failRecs.getFirst().succeeded()
                        && failRecs.getFirst().failureType().equals(IOException.class.getName()),
                "Failure must be recorded on the single failing call without silent fallback");

        // Restore valid preference for subsequent tests
        registry.setPreference(ChooseText.class, "routine-fallback-chooser");

        pass("P4: Reference selection (single default, multi ambiguity, built-in/Routine preference, removed-ref & runtime failure without fallback)");
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private void testP5GenericsAndTypeErasure(
            OperationRegistry registry,
            ExecutionObserver observer,
            RoutineGenerator generator) throws Exception {
        // P5a: Concrete typed subinterfaces (CompareText vs CompareWaveform)
        CompareText builtInCmp = registry.require("compare-text-lexical", CompareText.class);
        CompareText routineCmp = registry.require("routine-compare-text", CompareText.class);
        ComparisonScore s1 = observer.runExecution(
                "exec-p5a-1",
                () -> builtInCmp.call(new ComparisonPair<>("Hello World", "hello world")));
        ComparisonScore s2 = observer.runExecution(
                "exec-p5a-2",
                () -> routineCmp.call(new ComparisonPair<>("  Hello World ", "hello world")));
        check(Math.abs(s1.score() - 1.0) < 1e-9 && Math.abs(s2.score() - 1.0) < 1e-9,
                "CompareText built-in and Routine should both score 1.0");
        expectThrows(IllegalArgumentException.class,
                () -> registry.require("compare-waveform-peak", CompareText.class));

        // P5b: Raw generic family lookup hazard (Compare.class)
        registry.setRejectRawParameterizedContracts(false);
        try {
            Compare rawWaveform = registry.require("compare-waveform-peak", Compare.class);
            ClassCastException cce = expectThrows(
                    ClassCastException.class,
                    () -> observer.runExecution(
                            "exec-p5b-cce",
                            () -> rawWaveform.call(new ComparisonPair<>("not-a-waveform", "text"))));
            findings.add("Raw generic family lookup (Compare.class) passes Class.isInstance due to erasure and throws "
                    + cce.getClass().getSimpleName() + " at call time (" + cce.getMessage()
                    + "); rejecting contract.getTypeParameters().length > 0 blocks it at lookup.");
        } finally {
            registry.setRejectRawParameterizedContracts(true);
        }
        expectThrows(IllegalArgumentException.class,
                () -> registry.require("compare-waveform-peak", Compare.class));

        // P5c: Nominal typing hazard: DirectGenericCompareText implements Compare<String> but NOT CompareText
        expectThrows(IllegalArgumentException.class,
                () -> registry.require("compare-text-direct-generic", CompareText.class));
        findings.add("Nominal subinterface typing: a class implementing Compare<String> directly without implementing "
                + "concrete subinterface CompareText is rejected by require(id, CompareText.class) because "
                + "CompareText.class.isInstance(op) is false.");

        // P5d: Parameterized standalone lookup — runtime check AND live javac 25 compilation probe
        expectThrows(IllegalArgumentException.class,
                () -> registry.require("param-standalone", List.class, Optional.class));

        RoutineSpec erasureProbe = new RoutineSpec(
                "probe-erasure",
                "escoria.proof.callable.probes",
                "Probe_ParameterizedLookup",
                "String",
                "String",
                null,
                STANDARD_ROUTINE_IMPORTS,
                """
                OperationCall<List<String>, Optional<String>> call =
                        operations().require("param-standalone", List.class, Optional.class);
                return call.call(List.of(input)).orElse("");
                """);
        CompilationOutcome erasureOutcome =
                generator.compileRoutine(erasureProbe, tempRoot.resolve("probe-erasure"));
        check(!erasureOutcome.success(),
                "javac 25 must reject assigning require(id, List.class, Optional.class) to OperationCall<List<String>, Optional<String>>");
        String firstErr = erasureOutcome.diagnostics().stream()
                .filter(d -> d.kind() == javax.tools.Diagnostic.Kind.ERROR)
                .map(CompilationDiagnostic::message)
                .findFirst()
                .orElse("<no error>");
        System.out.println("  [javac probe P5d] Parameterized require(...) rejected as expected: "
                + firstErr.replace('\n', ' '));
        findings.add("Parameterized standalone lookup require(id, Class<I>, Class<O>) cannot express List<String>/Optional<String> "
                + "in javac 25 (" + firstErr.lines().findFirst().orElse("")
                + "); standalone Operations with parameterized I/O need either a reifiable record wrapper or a concrete typed interface.");

        pass("P5: Generic family specialization, raw-Class erasure hazard, nominal subinterface check, and javac 25 parameterized lookup probe");
    }

    private void testP6ObservationIdentityMutationExceptionsConcurrencyAndThreads(
            OperationRegistry registry,
            ExecutionObserver observer,
            List<LogRecord> logRecords,
            MutatingOperation mutatingOpInstance) throws Exception {
        // P6a: 3-level nested Routine-to-Routine call tree
        observer.clearRecords();
        logRecords.clear();
        registry.setPreference(ChooseText.class, "routine-fallback-chooser");

        OperationCall<TriageRequest, TriageResult> triage =
                registry.require("routine-outer-triage", TriageRequest.class, TriageResult.class);
        TriageResult triageResult = observer.runExecution(
                "exec-p6a-nested",
                () -> triage.call(new TriageRequest(
                        List.of("notes.txt", "quarterly-budget-2026.csv"),
                        "budget-report",
                        "quarterly-budget-2026.csv")));
        check(triageResult.chosen().equals("quarterly-budget-2026.csv")
                        && Math.abs(triageResult.similarityScore() - 1.0) < 1e-9,
                "Unexpected nested triage result: " + triageResult);

        List<CallRecord> tree = observer.recordsForExecution("exec-p6a-nested");
        // Expected 7 calls:
        // 1. routine-outer-triage (root)
        //   2. routine-fallback-chooser (parent = 1)
        //     3. regex-text (parent = 2, returns Optional.empty)
        //     4. word-stats (parent = 2, reports effect)
        //     5. ask-owner-choice (parent = 2, reports effect)
        //   6. routine-compare-text (parent = 1)
        //     7. compare-text-lexical (parent = 6)
        check(tree.size() == 7, "Expected 7 nested calls in tree, got " + tree.size() + ": " + tree);
        Map<String, CallRecord> byOp = tree.stream()
                .collect(Collectors.toMap(CallRecord::operationId, r -> r));
        CallRecord root = byOp.get("routine-outer-triage");
        CallRecord fallback = byOp.get("routine-fallback-chooser");
        CallRecord regex = byOp.get("regex-text");
        CallRecord stats = byOp.get("word-stats");
        CallRecord ownerAsk = byOp.get("ask-owner-choice");
        CallRecord cmpRoutine = byOp.get("routine-compare-text");
        CallRecord cmpLex = byOp.get("compare-text-lexical");

        check(root.parentCallId() == null, "Root parent must be null");
        check(root.callId() == fallback.parentCallId(), "fallback parent must be outer triage");
        check(fallback.callId() == regex.parentCallId(), "regex parent must be fallback");
        check(fallback.callId() == stats.parentCallId(), "word-stats parent must be fallback");
        check(fallback.callId() == ownerAsk.parentCallId(), "ask-owner-choice parent must be fallback");
        check(root.callId() == cmpRoutine.parentCallId(), "routine-compare-text parent must be outer triage");
        check(cmpRoutine.callId() == cmpLex.parentCallId(), "compare-text-lexical parent must be routine-compare-text");

        // Verify effects stayed scoped strictly to the call that emitted them
        check(root.effects().equals(List.of("triaged candidate 'quarterly-budget-2026.csv'")),
                "Root effects mismatch: " + root.effects());
        check(fallback.effects().size() == 1 && fallback.effects().getFirst().startsWith("regex missed;"),
                "Fallback effects mismatch: " + fallback.effects());
        check(stats.effects().equals(List.of("analyzed 2 words")), "Stats effects mismatch: " + stats.effects());
        check(ownerAsk.effects().equals(List.of("received owner reply")),
                "Owner ask effects mismatch: " + ownerAsk.effects());
        check(regex.effects().isEmpty() && cmpRoutine.effects().isEmpty() && cmpLex.effects().isEmpty(),
                "Non-emitting calls must have empty effects");
        check(logRecords.size() == 7, "Expected 7 JUL log entries, got " + logRecords.size());

        // P6b: Live object reference identity & pre-mutation snapshot capture
        observer.clearRecords();
        OperationCall<MutablePayload, MutablePayload> mutOp =
                registry.require("mutating-op", MutablePayload.class, MutablePayload.class);
        MutablePayload payload = new MutablePayload(List.of("a", "b"));
        MutablePayload returned = observer.runExecution("exec-p6b-mut", () -> mutOp.call(payload));
        // Caller mutates returned payload AFTER call exits
        returned.items().add("mutated-by-caller");

        CallRecord mutRec = observer.recordsForExecution("exec-p6b-mut").getFirst();
        check(returned == mutatingOpInstance.lastReturned(),
                "Live output object reference identity (==) must be preserved across call boundary");
        check(payload.items().contains("mutated-inside-execute"),
                "Live input object identity was preserved into execute()");
        check(mutRec.inputSnapshot().equals("MutablePayload[a, b]"),
                "Entry input snapshot was corrupted by in-execute mutation: " + mutRec.inputSnapshot());
        check(mutRec.outputSnapshot().equals("MutablePayload[captured-size:2]"),
                "Exit output snapshot was corrupted by post-return caller mutation: " + mutRec.outputSnapshot());

        // P6c: Exact Exception / RuntimeException / Error propagation + pooled-thread ThreadLocal cleanup
        observer.clearRecords();
        OperationCall<String, String> throwing =
                registry.require("throwing-op", String.class, String.class);
        try (ExecutorService singlePool = Executors.newSingleThreadExecutor()) {
            Throwable t1 = singlePool.submit(() -> {
                try {
                    observer.runExecution("exec-p6c-checked", () -> throwing.call("checked"));
                    return null;
                } catch (Throwable t) {
                    return t;
                }
            }).get();
            check(t1 == ThrowingOperation.CHECKED, "Checked IOException identity must be preserved");

            Throwable t2 = singlePool.submit(() -> {
                try {
                    observer.runExecution("exec-p6c-runtime", () -> throwing.call("runtime"));
                    return null;
                } catch (Throwable t) {
                    return t;
                }
            }).get();
            check(t2 == ThrowingOperation.RUNTIME, "RuntimeException identity must be preserved");

            Throwable t3 = singlePool.submit(() -> {
                try {
                    observer.runExecution("exec-p6c-error", () -> throwing.call("error"));
                    return null;
                } catch (Throwable t) {
                    return t;
                }
            }).get();
            check(t3 == ThrowingOperation.ERROR, "java.lang.Error identity must be preserved");

            // Subsequent clean execution on the SAME pooled thread must have null parentCallId
            String cleanOut = singlePool.submit(() ->
                    observer.runExecution("exec-p6c-clean", () -> throwing.call("clean"))).get();
            check(cleanOut.equals("ok:clean"), "Subsequent call on pooled thread failed");
        }
        check(observer.recordsForExecution("exec-p6c-checked").getFirst().failureType()
                        .equals(IOException.class.getName()),
                "Checked exception not recorded");
        check(observer.recordsForExecution("exec-p6c-error").getFirst().failureType()
                        .equals(AssertionError.class.getName()),
                "Error not recorded");
        CallRecord cleanRec = observer.recordsForExecution("exec-p6c-clean").getFirst();
        check(cleanRec.succeeded() && cleanRec.parentCallId() == null,
                "Pooled thread leaked stale ThreadLocal scope after prior Error/Exception");

        // P6d: Concurrent overlapping executions on platform threads AND Java 25 virtual threads
        observer.clearRecords();
        CountDownLatch ready = new CountDownLatch(4);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<TriageResult>> futures = new ArrayList<>();
        try (ExecutorService platformExec = Executors.newFixedThreadPool(2);
             ExecutorService virtualExec = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < 4; i++) {
                final String execId = (i < 2 ? "exec-platform-" : "exec-virtual-") + i;
                final ExecutorService targetExec = i < 2 ? platformExec : virtualExec;
                futures.add(targetExec.submit(() -> {
                    ready.countDown();
                    go.await();
                    return observer.runExecution(
                            execId,
                            () -> triage.call(new TriageRequest(
                                    List.of("notes.txt", "quarterly-budget-2026.csv"),
                                    "budget-report",
                                    "quarterly-budget-2026.csv")));
                }));
            }
            ready.await();
            go.countDown();
            for (Future<TriageResult> f : futures) {
                check(f.get().chosen().equals("quarterly-budget-2026.csv"),
                        "Concurrent execution returned wrong result");
            }
        }
        for (String execId : List.of("exec-platform-0", "exec-platform-1", "exec-virtual-2", "exec-virtual-3")) {
            List<CallRecord> execRecs = observer.recordsForExecution(execId);
            check(execRecs.size() == 7, "Concurrent " + execId + " expected 7 calls, got " + execRecs.size());
            boolean expectVirtual = execId.startsWith("exec-virtual-");
            check(execRecs.stream().allMatch(r -> r.virtualThread() == expectVirtual),
                    "Virtual-thread flag mismatch for " + execId);
            long roots = execRecs.stream().filter(r -> r.parentCallId() == null).count();
            check(roots == 1, "Concurrent " + execId + " must have exactly 1 root call");
            var idsInExec = execRecs.stream().map(CallRecord::callId).collect(Collectors.toSet());
            check(execRecs.stream().allMatch(r -> r.parentCallId() == null || idsInExec.contains(r.parentCallId())),
                    "Cross-execution parentCallId contamination detected in " + execId);
        }

        // P6e: Owner-created child thread (PR #15 audit B2)
        observer.clearRecords();
        OperationCall<WordStatsRequest, WordStatsResult> threadRoutine =
                registry.require("routine-owner-thread", WordStatsRequest.class, WordStatsResult.class);
        WordStatsResult threadResult = observer.runExecution(
                "exec-p6e-owner-thread",
                () -> threadRoutine.call(new WordStatsRequest("spawned thread call")));
        check(threadResult.wordCount() == 3, "Owner-spawned thread routine returned wrong stats");
        List<CallRecord> boundRecs = observer.recordsForExecution("exec-p6e-owner-thread");
        List<CallRecord> unboundRecs = observer.recordsForExecution(ExecutionObserver.UNBOUND_EXECUTION_ID);
        check(boundRecs.size() == 1 && boundRecs.getFirst().operationId().equals("routine-owner-thread"),
                "Expected 1 bound outer record");
        check(unboundRecs.size() == 1
                        && unboundRecs.getFirst().operationId().equals("word-stats")
                        && unboundRecs.getFirst().parentCallId() == null
                        && unboundRecs.getFirst().threadName().equals("owner-spawned-worker"),
                "Call on owner-created thread must still be recorded without NPE or silent drop: " + unboundRecs);
        findings.add("Audit B2 verified: a ThreadLocal call scope still records Operation calls made from "
                + "owner-spawned threads (under an explicit unbound execution marker with parentCallId=null) "
                + "instead of dropping them or throwing NPE, provided the observer tolerates null execution context.");

        pass("P6: 3-level nested call tree, pre-mutation snapshots, Exception/Error propagation, pooled cleanup, platform+virtual concurrency, and owner-thread recording");
    }

    private void testP7OwnerBodyErgonomicsAndBoundaryProbes(
            OperationRegistry registry,
            ExecutionObserver observer,
            RoutineGenerator generator) throws Exception {
        // P7a: final call() cannot be overridden
        String overrideCallSource = """
                package escoria.proof.callable.probes;
                import escoria.proof.callable.api.*;
                public final class Probe_OverrideCall extends Routine<String, String> {
                    public Probe_OverrideCall(RuntimeBindings bindings) { super(bindings); }
                    @Override public String call(String input) { return input; }
                    @Override protected String execute(String input) { return input; }
                }
                """;
        CompilationOutcome p7a = generator.compileSource(
                "escoria.proof.callable.probes",
                "Probe_OverrideCall",
                overrideCallSource,
                1,
                tempRoot.resolve("probe-p7a"));
        check(!p7a.success(), "Overriding final Operation.call must fail compilation");
        System.out.println("  [javac probe P7a] final call override rejected: "
                + firstError(p7a));

        // P7b: protected execute() same-package vs separate-package enforcement under child URLClassLoader
        String bypassBody = """
                OperationCall<WordStatsRequest, WordStatsResult> ref =
                        operations().require("word-stats", WordStatsRequest.class, WordStatsResult.class);
                @SuppressWarnings("unchecked")
                Operation<WordStatsRequest, WordStatsResult> rawOp =
                        (Operation<WordStatsRequest, WordStatsResult>) ref;
                return rawOp.execute(input);
                """;
        // Same package name as Operation (escoria.proof.callable.api):
        // javac ACCEPTS it (compile-time package matches), but HotSpot 25 throws VerifyError when
        // loaded via child URLClassLoader because runtime package differs (JVMS 5.3)!
        RoutineSpec samePkgSpec = new RoutineSpec(
                "probe-same-pkg-bypass",
                "escoria.proof.callable.api",
                "Probe_SamePkgBypass",
                "WordStatsRequest",
                "WordStatsResult",
                null,
                List.of("escoria.proof.callable.builtins.*"),
                bypassBody);
        CompilationOutcome samePkgCompile =
                generator.compileRoutine(samePkgSpec, tempRoot.resolve("probe-p7b-samepkg-compile"));
        check(samePkgCompile.success(),
                "javac accepts same-package access to protected Operation.execute() at compile time");
        VerifyError verifyErr = expectThrows(
                VerifyError.class,
                () -> generator.compileAndLoad(
                        samePkgSpec, null, observer, tempRoot.resolve("probe-p7b-samepkg-load")));

        // Separate package (escoria.proof.callable.generated) -> REJECTED cleanly at compile time by javac 25!
        RoutineSpec sepPkgSpec = new RoutineSpec(
                "probe-sep-pkg-bypass",
                "escoria.proof.callable.generated",
                "Probe_SepPkgBypass",
                "WordStatsRequest",
                "WordStatsResult",
                null,
                STANDARD_ROUTINE_IMPORTS,
                bypassBody);
        CompilationOutcome sepPkgOutcome =
                generator.compileRoutine(sepPkgSpec, tempRoot.resolve("probe-p7b-seppkg"));
        check(!sepPkgOutcome.success(),
                "Separate-package Routine must NOT compile when calling protected Operation.execute() on another Operation");
        System.out.println("  [javac+JVM probe P7b] Same-package protected execute() compiled by javac 25, then failed "
                + "child URLClassLoader verification with VerifyError (" + verifyErr.getMessage().lines().findFirst().orElse("")
                + "); separate-package rejected at compile time: " + firstError(sepPkgOutcome));
        findings.add("Package boundary + child URLClassLoader (JVMS 5.3): placing generated Routines in the same "
                + "package name as Operation lets javac accept protected Operation.execute() (or package-private "
                + "API members) at compile time, only to fail at class-load time with VerifyError because the "
                + "child URLClassLoader defines a different runtime package. Generating Routines in a dedicated "
                + "package (and keeping built-in Operations outside Operation's package) enforces the boundary "
                + "cleanly at compile time.");

        // P7c: Diagnostic line-number offset on wrapped owner execute() body
        RoutineSpec lineOffsetSpec = new RoutineSpec(
                "probe-line-offset",
                "escoria.proof.callable.generated",
                "Probe_LineOffset",
                "String",
                "String",
                null,
                STANDARD_ROUTINE_IMPORTS,
                "String trimmed = input.trim();\nint broken = \"not-an-int\";\nreturn trimmed;\n");
        CompilationOutcome p7c =
                generator.compileRoutine(lineOffsetSpec, tempRoot.resolve("probe-p7c"));
        check(!p7c.success(), "Type error in body line 2 must fail compilation");
        CompilationDiagnostic errDiag = p7c.diagnostics().stream()
                .filter(d -> d.kind() == javax.tools.Diagnostic.Kind.ERROR)
                .findFirst()
                .orElseThrow();
        check(errDiag.bodyLine() == 2 && errDiag.generatedLine() > 2,
                "Expected bodyLine=2 with shifted generatedLine>2, got " + errDiag);
        System.out.println("  [javac probe P7c] Body line 2 reported by javac at generated line "
                + errDiag.generatedLine() + " (offset +" + (errDiag.generatedLine() - errDiag.bodyLine())
                + "): " + errDiag.message().replace('\n', ' '));
        findings.add("Diagnostic line mapping: javac reports errors against the generated compilation unit "
                + "(line " + errDiag.generatedLine() + " for owner body line " + errDiag.bodyLine()
                + "); the Routine compiler must record bodyStartLine and remap line numbers for dashboard diagnostics.");

        // P7d: Owner body declaring a helper method fails; local record + lambda succeeds (proven in P3)
        RoutineSpec nestedMethodSpec = new RoutineSpec(
                "probe-nested-method",
                "escoria.proof.callable.generated",
                "Probe_NestedMethod",
                "String",
                "String",
                null,
                STANDARD_ROUTINE_IMPORTS,
                """
                private String helper(String s) { return s.trim(); }
                return helper(input);
                """);
        CompilationOutcome p7d =
                generator.compileRoutine(nestedMethodSpec, tempRoot.resolve("probe-p7d"));
        check(!p7d.success(), "Nested private method inside execute() body must fail Java compilation");
        System.out.println("  [javac probe P7d] Nested helper method inside execute() rejected: "
                + firstError(p7d));
        findings.add("Method-body-only authoring limit: owners editing only the execute() body cannot declare "
                + "sibling helper methods (javac rejects 'private ...' inside a method); local lambdas, "
                + "local records and local classes work in Java 25 (verified in compare-text-routine.body).");

        // P7e: Missing imports vs generator-supplied imports
        RoutineSpec noImportsSpec = new RoutineSpec(
                "probe-no-imports",
                "escoria.proof.callable.generated",
                "Probe_NoImports",
                "escoria.proof.callable.families.TextChoiceRequest",
                "java.util.Optional<String>",
                "escoria.proof.callable.families.ChooseText",
                List.of("escoria.proof.callable.api.Routine", "escoria.proof.callable.api.RuntimeBindings"),
                "return Optional.of(\"x\");\n");
        CompilationOutcome p7e =
                generator.compileRoutine(noImportsSpec, tempRoot.resolve("probe-p7e"));
        check(!p7e.success(), "Unqualified Optional without generator import must fail compilation");
        System.out.println("  [javac probe P7e] Missing import for Optional rejected: " + firstError(p7e));
        findings.add("Generator import set: unqualified standard types (Optional, List) and family/record types "
                + "fail to compile unless supplied by the class generator or written fully qualified by the owner.");

        // P7f: Operation<I, O> has no built-in ID field -> observe() requires external instance->ID mapping
        observer.clearRecords();
        WordStatsOperation unregistered = new WordStatsOperation(observer);
        observer.runExecution(
                "exec-p7f-unreg", () -> unregistered.call(new WordStatsRequest("unregistered op")));
        CallRecord unregRec = observer.recordsForExecution("exec-p7f-unreg").getFirst();
        check(unregRec.operationId().startsWith("<unregistered:"),
                "Expected fallback unregistered ID when Operation is not in registry: " + unregRec.operationId());
        findings.add("Operation identity in observe(): Operation<I, O> only takes RuntimeBindings and carries no "
                + "stable ID field; a shared RuntimeBindings must rely on an instance-identity registry lookup "
                + "(which misses unregistered instances) unless each Operation receives bound identity or per-Operation bindings.");

        pass("P7: final call enforcement, protected execute() package boundary, diagnostic line offset, nested-method limit, imports, and Operation identity observation");
    }

    private static String firstError(CompilationOutcome outcome) {
        return outcome.diagnostics().stream()
                .filter(d -> d.kind() == javax.tools.Diagnostic.Kind.ERROR)
                .map(d -> "L" + d.generatedLine() + ": " + d.message().replace('\n', ' '))
                .findFirst()
                .orElse("<none>");
    }

    private void pass(String label) {
        passed.add(label);
        System.out.println("[PASS] " + label);
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError("CHECK FAILED: " + message);
        }
    }

    @FunctionalInterface
    private interface ThrowingRunnable {
        void run() throws Throwable;
    }

    private static <T extends Throwable> T expectThrows(Class<T> expected, ThrowingRunnable action) {
        try {
            action.run();
        } catch (Throwable t) {
            if (expected.isInstance(t)) {
                return expected.cast(t);
            }
            throw new AssertionError(
                    "Expected " + expected.getName() + " but caught " + t.getClass().getName()
                            + ": " + t.getMessage(),
                    t);
        }
        throw new AssertionError("Expected " + expected.getName() + " but nothing was thrown");
    }

    private void cleanup() {
        for (URLClassLoader loader : openedLoaders) {
            try {
                loader.close();
            } catch (IOException ignored) {
            }
        }
        try (Stream<Path> walk = Files.walk(tempRoot)) {
            walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException ignored) {
                }
            });
        } catch (IOException ignored) {
        }
    }
}
