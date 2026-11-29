"""Verify Stage 1 Operation contracts, multi-package Java 25 compilation, compositions, settings pages, and markdown anchors."""
from pathlib import Path
import re
import subprocess
import tempfile

repo = Path(__file__).resolve().parents[4]
ops_dir = repo / "documentation/design/operations"
docs_dir = repo / "documentation"

PACKAGE_MAP = {
    "files-documents.md": "escoria.callable.files",
    "computer-interaction.md": "escoria.callable.computer",
    "semantic-selection.md": "escoria.callable.semantic",
    "text-transformation.md": "escoria.callable.text",
    "learning-structural.md": "escoria.callable.learning",
    "recognition.md": "escoria.callable.recognition",
}

EXPECTED_FAMILIES = {
    "IdentifyLineEdits", "RankText", "RetrieveText", "ChooseText",
    "ExtractEvidence", "SummarizeText", "ReformulateText",
    "ClassifyExamples", "RecognizeImageText", "TranscribeSpeech",
}

EXPECTED_SETTINGS_PAGES = {
    "computer-applications",
    "choose.ranked.lexical", "choose.ranked.e5",
    "classify.examples.nearest", "classify.examples.nb",
    "encoder.e5", "generator.qwen",
    "recognition.ocr.tesseract", "recognition.speech.vosk",
    "summary.stopwords",
    "decimal-limits", "matching-limits", "allocation-limits",
}

EXPECTED_OPERATION_IDS = {
    # Files and documents (11)
    "files.discover", "files.properties", "files.read-text", "files.read-bytes",
    "files.write-text", "files.write-bytes", "files.copy", "files.move",
    "documents.text", "documents.render-pdf-page", "text.line-edits.myers",
    # Computer and owner interaction (13)
    "computer.apps.discover", "computer.apps.launch", "computer.file.open", "computer.uri.open",
    "computer.program.run", "computer.clipboard.read", "computer.clipboard.write",
    "computer.image.read", "computer.screen.capture", "computer.processes.list",
    "computer.system.observe", "owner.ask", "owner.choose",
    # Semantic selection (18)
    "compare.exact", "compare.edit", "compare.tokens", "compare.e5",
    "represent.lexical", "represent.e5",
    "retrieve.lexical", "retrieve.e5", "retrieve.prepared.lexical", "retrieve.prepared.e5",
    "rank.lexical", "rank.e5",
    "choose.alias", "choose.ranked.lexical", "choose.ranked.e5", "choose.criterion.qwen",
    "judge.text-condition", "judge.support.qwen",
    # Text transformation (7)
    "text.extract.regex", "text.extract.literal", "text.extract.qwen",
    "text.summarize.extractive", "text.summarize.qwen",
    "text.reformulate.lines", "text.reformulate.qwen",
    # Learning and structural (11)
    "classify.examples.nearest", "classify.examples.nb", "classify.nb.fit", "classify.nb.fitted",
    "estimate.mean", "estimate.median", "estimate.mean.update", "estimate.mean.prepared",
    "match.keys", "match.weighted", "allocate.feasible.search",
    # Recognition (2)
    "recognition.ocr.tesseract", "recognition.speech.vosk",
}


def github_slug(heading: str) -> str:
    text = heading.strip().lstrip("#").strip()
    text = re.sub(r"`([^`]*)`", r"\1", text)
    text = re.sub(r"\[([^\]]+)\]\([^)]+\)", r"\1", text)
    text = text.lower()
    text = re.sub(r"[^\w\- ]", "", text, flags=re.UNICODE)
    return text.replace(" ", "-")


def check_links_and_anchors() -> int:
    checked = 0
    md_files = list(docs_dir.rglob("*.md"))
    anchors_cache: dict[Path, set[str]] = {}
    for md in md_files:
        text = md.read_text(encoding="utf-8")
        anchors = {github_slug(m.group(0)) for m in re.finditer(r"^#{1,6}\s+.+$", text, re.M)}
        anchors_cache[md.resolve()] = anchors

    for md in md_files:
        text = md.read_text(encoding="utf-8")
        for m in re.finditer(r"\[[^\]]+\]\((?!https?://|mailto:|#)([^)]+)\)", text):
            raw = m.group(1)
            path_part, _, frag = raw.partition("#")
            target = (md.parent / path_part).resolve()
            if md.parent == ops_dir or ops_dir in target.parents or target == ops_dir:
                if not target.exists():
                    raise AssertionError(f"Broken link in {md.relative_to(repo)}: {raw}")
                if frag:
                    valid = anchors_cache.get(target)
                    if valid is None and target.suffix == ".md":
                        t_txt = target.read_text(encoding="utf-8")
                        valid = {github_slug(h.group(0)) for h in re.finditer(r"^#{1,6}\s+.+$", t_txt, re.M)}
                    if valid is not None and frag not in valid:
                        raise AssertionError(
                            f"Broken anchor in {md.relative_to(repo)}: {raw} (available: {sorted(valid)})"
                        )
                checked += 1
    return checked


def check_settings_pages() -> None:
    app_tech = (docs_dir / "design/APPLICATION-TECHNICAL.md").read_text(encoding="utf-8")
    all_ops_text = "\n".join(p.read_text(encoding="utf-8") for p in sorted(ops_dir.glob("*.md")))
    for page in sorted(EXPECTED_SETTINGS_PAGES):
        if f"`{page}`" not in app_tech:
            raise AssertionError(f"Settings page {page} missing in APPLICATION-TECHNICAL.md")
        if f"`{page}`" not in all_ops_text:
            raise AssertionError(f"Settings page {page} missing in operations specifications")


def compile_multi_package_contracts() -> tuple[int, int]:
    with tempfile.TemporaryDirectory() as tmp:
        src = Path(tmp) / "src"
        out = Path(tmp) / "out"
        out.mkdir(parents=True)

        base_pkg = src / "escoria/callable"
        base_pkg.mkdir(parents=True)

        core_api = {
            "OperationCall.java": """package escoria.callable;
public interface OperationCall<I, O> { O call(I input) throws Exception; }
""",
            "CheckedWork.java": """package escoria.callable;
@FunctionalInterface
public interface CheckedWork<O> { O run() throws Exception; }
""",
            "OperationLookup.java": """package escoria.callable;
public interface OperationLookup {
    <F extends OperationCall<?, ?>> F require(String id, Class<F> contract);
    <I, O> OperationCall<I, O> require(String id, Class<I> inputType, Class<O> outputType);
    <F extends OperationCall<?, ?>> F preferred(Class<F> contract);
}
""",
            "RuntimeBindings.java": """package escoria.callable;
public interface RuntimeBindings {
    OperationLookup operations();
    <I, O> O observe(Operation<I, O> operation, I input, CheckedWork<O> body) throws Exception;
    void reportEffect(String description);
}
""",
            "Operation.java": """package escoria.callable;
public abstract class Operation<I, O> implements OperationCall<I, O> {
    private final RuntimeBindings bindings;
    protected Operation(RuntimeBindings bindings) { this.bindings = bindings; }
    @Override public final O call(I input) throws Exception { return bindings.observe(this, input, () -> execute(input)); }
    protected abstract O execute(I input) throws Exception;
    protected final OperationLookup operations() { return bindings.operations(); }
    protected final void reportEffect(String description) { bindings.reportEffect(description); }
}
""",
            "Routine.java": """package escoria.callable;
public abstract class Routine<I, O> extends Operation<I, O> {
    protected Routine(RuntimeBindings bindings) { super(bindings); }
}
""",
        }
        java_files: list[Path] = []
        for fname, content in core_api.items():
            p = base_pkg / fname
            p.write_text(content, encoding="utf-8")
            java_files.append(p)

        seen_names: set[str] = set()
        found_families: set[str] = set()
        for doc_name, pkg in PACKAGE_MAP.items():
            doc_text = (ops_dir / doc_name).read_text(encoding="utf-8")
            for block in re.findall(r"^~~~java\n(.*?)\n~~~", doc_text, re.M | re.S):
                if not re.match(r"public (enum|record|interface) ", block):
                    if re.match(r"(enum|record|interface) ", block):
                        raise AssertionError(f"Non-public declaration in {doc_name}:\n{block}")
                    continue
                decls = re.split(r"(?=^public (?:enum|record|interface) )", block, flags=re.M)
                for decl in filter(None, decls):
                    m = re.match(r"public (enum|record|interface) (\w+)", decl)
                    assert m is not None
                    kind, name = m.group(1), m.group(2)
                    if name in seen_names:
                        raise AssertionError(f"Duplicate public simple name: {name}")
                    seen_names.add(name)
                    if kind == "interface":
                        found_families.add(name)
                    target_pkg = "escoria.callable" if name == "NoInput" else pkg
                    pkg_dir = src / target_pkg.replace(".", "/")
                    pkg_dir.mkdir(parents=True, exist_ok=True)
                    header = (
                        f"package {target_pkg};\n"
                        "import escoria.callable.OperationCall;\n"
                        "import java.util.*;\n"
                        "import java.math.*;\n"
                        "import java.time.*;\n"
                        "import java.nio.file.Path;\n"
                        "import java.net.URI;\n"
                        "import java.awt.image.BufferedImage;\n"
                    )
                    f = pkg_dir / f"{name}.java"
                    f.write_text(header + decl + "\n", encoding="utf-8")
                    java_files.append(f)

        if found_families != EXPECTED_FAMILIES:
            raise AssertionError(f"Family mismatch: {found_families} != {EXPECTED_FAMILIES}")

        routine_dir = src / "escoria/routines"
        routine_dir.mkdir(parents=True)
        routine_file = routine_dir / "CrossPackageWitness.java"
        routine_file.write_text("""package escoria.routines;
import escoria.callable.*;
import escoria.callable.files.*;
import escoria.callable.computer.*;
import escoria.callable.semantic.*;
import escoria.callable.text.*;
import escoria.callable.learning.*;
import escoria.callable.recognition.*;
import java.util.*;
import java.math.*;
import java.time.*;
import java.nio.file.Path;
import java.net.URI;
import java.awt.image.BufferedImage;

public final class CrossPackageWitness extends Routine<SelectionRequest, ChoiceResult> implements ChooseText {
    public CrossPackageWitness(RuntimeBindings bindings) { super(bindings); }

    @Override
    protected ChoiceResult execute(SelectionRequest input) throws Exception {
        return operations().preferred(ChooseText.class).call(input);
    }

    static ReformulationResult pdfOcrExtractFormat(OperationLookup ops, Path pdf) throws Exception {
        var docs = ops.require("documents.text", DocumentTextInput.class, DocumentTextResult.class)
                .call(new DocumentTextInput(pdf, DocumentFormat.PDF, null, 100_000));
        var ocr = ops.require("recognition.ocr.tesseract", RecognizeImageText.class);
        var parts = new ArrayList<TextPart>();
        for (var part : docs.parts()) {
            String txt = part.text();
            if (txt.isBlank()) {
                var page = ops.require("documents.render-pdf-page", RenderPdfPageInput.class, PageImage.class)
                        .call(new RenderPdfPageInput(part.source().path(), part.source().pageNumber(), 200, 10_000_000L));
                txt = ocr.call(new OcrInput(page.image(), List.of("ca"), OcrLayout.AUTO, 10_000_000L)).text();
            }
            parts.add(new TextPart("p" + part.source().pageNumber(), txt));
        }
        var spans = ops.require("text.extract.regex", PatternExtractionRequest.class, EvidenceResult.class)
                .call(new PatternExtractionRequest(parts, "Due: ([0-9-]+)", 1, 10));
        String joined = String.join("\\n", spans.spans().stream().map(TextSpan::text).toList());
        return ops.require("text.reformulate.lines", LineFormatRequest.class, ReformulationResult.class)
                .call(new LineFormatRequest(joined, LineForm.BULLETS));
    }

    static Optional<LaunchReceipt> discoverChooseLaunch(OperationLookup ops) throws Exception {
        var cat = ops.require("computer.apps.discover", NoInput.class, ApplicationCatalog.class).call(new NoInput());
        var labels = cat.entries().stream().map(e -> e.displayName() + " [" + e.ref().identity() + "]").toList();
        var ownerPick = ops.require("owner.choose", OwnerChoiceRequest.class, OwnerChoice.class)
                .call(new OwnerChoiceRequest("Open which?", labels));
        if (ownerPick.selectedIndex().isEmpty()) return Optional.empty();
        var ref = cat.entries().get(ownerPick.selectedIndex().getAsInt()).ref();
        return Optional.of(ops.require("computer.apps.launch", ApplicationRef.class, LaunchReceipt.class).call(ref));
    }

    static AllocationResult classifyEstimateMatchAllocate(OperationLookup ops, List<LabeledText> examples) throws Exception {
        var model = ops.require("classify.nb.fit", FitNbRequest.class, NbModel.class).call(new FitNbRequest(examples));
        var cls = ops.require("classify.nb.fitted", ClassifyNbRequest.class, Classification.class)
                .call(new ClassifyNbRequest("invoice", model));
        var state = ops.require("estimate.mean.update", UpdateMeanRequest.class, MeanState.class)
                .call(new UpdateMeanRequest(new MeanState(0, BigDecimal.ZERO), List.of(BigDecimal.TEN)));
        var est = ops.require("estimate.mean.prepared", MeanState.class, Estimate.class).call(state);
        var score = ops.require("compare.tokens", TextPair.class, Score.class).call(new TextPair("a", "a"));
        var wm = ops.require("match.weighted", WeightedMatchRequest.class, WeightedMatch.class)
                .call(new WeightedMatchRequest(List.of("L1"), List.of("R1"),
                        List.of(new PairEvidence("L1", "R1", Math.max(1, (int) Math.round(score.value() * 1_000_000))))));
        var diff = ops.preferred(IdentifyLineEdits.class).call(new TextVersions(List.of("a"), List.of("b")));
        var tr = ops.preferred(TranscribeSpeech.class)
                .call(new TranscribeInput(Path.of("sample.wav").toAbsolutePath(), "ca", 60));
        var sum = ops.preferred(SummarizeText.class)
                .call(new SummaryRequest(List.of(new TextPart("s1", tr.text())), "", "ca", 200));
        if (cls == null || est == null || wm == null || diff == null || sum == null) throw new AssertionError();
        return ops.require("allocate.feasible.search", AllocationRequest.class, AllocationResult.class)
                .call(new AllocationRequest(List.of(new AllocationItem("i1", 2, List.of("d1"))),
                        List.of(new AllocationDestination("d1", 4)), 100, 1000));
    }

    public static void main(String[] args) throws Exception {
        var bindings = new RuntimeBindings() {
            @Override public OperationLookup operations() {
                return new OperationLookup() {
                    @Override public <F extends OperationCall<?, ?>> F require(String id, Class<F> contract) {
                        throw new UnsupportedOperationException(id);
                    }
                    @Override public <I, O> OperationCall<I, O> require(String id, Class<I> i, Class<O> o) {
                        throw new UnsupportedOperationException(id);
                    }
                    @Override @SuppressWarnings("unchecked")
                    public <F extends OperationCall<?, ?>> F preferred(Class<F> contract) {
                        if (contract == ChooseText.class) {
                            return (F) (ChooseText) req -> new ChoiceResult(
                                    req.candidates().isEmpty() ? Optional.empty() : Optional.of(req.candidates().get(0).id()));
                        }
                        throw new UnsupportedOperationException(contract.getName());
                    }
                };
            }
            @Override public <I, O> O observe(Operation<I, O> op, I in, CheckedWork<O> body) throws Exception {
                return body.run();
            }
            @Override public void reportEffect(String description) {}
        };
        var witness = new CrossPackageWitness(bindings);
        var res = witness.call(new SelectionRequest("editor",
                List.of(new TextCandidate("app-1", "My editor", List.of("editor")))));
        if (!res.selectedId().equals(Optional.of("app-1"))) throw new AssertionError();
    }
}
""", encoding="utf-8")
        java_files.append(routine_file)

        subprocess.run(["javac", "-Xlint:all,-serial", "-Werror", "-encoding", "UTF-8", "-d", str(out), *map(str, java_files)], check=True)
        subprocess.run(["java", "-cp", str(out), "escoria.routines.CrossPackageWitness"], check=True)
        return len(seen_names), len(found_families)


if __name__ == "__main__":
    links = check_links_and_anchors()
    check_settings_pages()
    all_ops_text = "\n".join((ops_dir / name).read_text(encoding="utf-8") for name in PACKAGE_MAP)
    for op_id in sorted(EXPECTED_OPERATION_IDS):
        if op_id not in all_ops_text:
            raise AssertionError(f"Missing Operation ID in specifications: {op_id}")
    decls, families = compile_multi_package_contracts()
    print(
        f"Verified {len(EXPECTED_OPERATION_IDS)} Operation IDs, {decls} public declarations across 7 packages, "
        f"{families} families, 13 settings pages, and {links} links/anchors."
    )
