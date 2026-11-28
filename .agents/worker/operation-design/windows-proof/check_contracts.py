"""Compile the documented public declarations against the existing PR #19 callable API."""
from pathlib import Path
import re
import subprocess
import tempfile

proof = Path(__file__).resolve().parent
root = proof.parents[3]
api = root / ".agents/worker/technical-feasibility/callable-java/src/escoria/proof/callable/api"
ops = root / "documentation/design/operations"
header = """package proof.contracts;
import escoria.proof.callable.api.OperationCall;
import java.util.*;
import java.math.*;
import java.time.*;
import java.nio.file.Path;
import java.net.URI;
import java.awt.image.BufferedImage;
"""
with tempfile.TemporaryDirectory() as work:
    folder = Path(work)
    files = list(api.glob("*.java"))
    seen = set()
    for doc in sorted(ops.glob("*.md")):
        for block in re.findall(r"^~~~java\n(.*?)\n~~~", doc.read_text(encoding="utf-8"), re.M | re.S):
            if not re.match(r"(public )?(enum|record|interface) ", block):
                continue
            declarations = re.split(r"(?=^(?:public )?(?:enum|record|interface) )", block, flags=re.M)
            for decl in filter(None, declarations):
                name = re.match(r"(?:public )?(?:enum|record|interface) (\w+)", decl)[1]
                if name in seen:
                    raise ValueError(f"Duplicate public type {name} in {doc.name}")
                seen.add(name)
                path = folder / (name + ".java")
                path.write_text(header + "public " + decl.removeprefix("public "), encoding="utf-8")
                files.append(path)
    witness = folder / "Composition.java"
    witness.write_text(header + """
class Composition {
    static TextPart snapshot(DocumentPart part, String id) {
        return new TextPart(id, part.text());
    }
    static EvidenceResult recognize(PageImage page, String snapshotId,
                                    RecognizeImageText ocr, ExtractEvidence extract) throws Exception {
        var result = ocr.call(new OcrInput(page.image(), List.of("ca"), OcrLayout.AUTO, 10000000));
        return extract.call(new EvidenceRequest(List.of(new TextPart(snapshotId, result.text())), "total", 1));
    }
    static Optional<ApplicationRef> choose(ApplicationCatalog catalog, String query, ChooseText chooser)
            throws Exception {
        var entries = catalog.entries();
        var candidates = new ArrayList<TextCandidate>();
        for (int i = 0; i < entries.size(); i++) {
            candidates.add(new TextCandidate(Integer.toString(i), entries.get(i).displayName(), List.of()));
        }
        return chooser.call(new SelectionRequest(query, candidates)).selectedId()
                .map(id -> entries.get(Integer.parseInt(id)).ref());
    }
    static ChoiceResult chooseByCriterion(escoria.proof.callable.api.OperationLookup ops,
                                          CriterionChoiceRequest input) throws Exception {
        return ops.require("choose.criterion.qwen", CriterionChoiceRequest.class, ChoiceResult.class).call(input);
    }
    static EvidenceVerdict judgeEvidence(escoria.proof.callable.api.OperationLookup ops,
                                         EvidenceClaim input) throws Exception {
        return ops.require("judge.support.qwen", EvidenceClaim.class, EvidenceVerdict.class).call(input);
    }
    static WeightedMatch match(escoria.proof.callable.api.OperationLookup ops,
                               WeightedMatchRequest request) throws Exception {
        return ops.require("match.weighted", WeightedMatchRequest.class, WeightedMatch.class).call(request);
    }
    public static void main(String[] args) throws Exception {
        var part = new DocumentPart(new SourceRef(Path.of("fixture.pdf").toAbsolutePath(), 2), "page two");
        var observed = snapshot(part, "v1/p2");
        if (!observed.text().equals(part.text()) || !observed.sourceId().equals("v1/p2")) throw new AssertionError();
        var raster = new BufferedImage(4, 4, BufferedImage.TYPE_INT_RGB);
        var page = new PageImage(part.source(), 144, raster);
        var evidence = recognize(page, "v1/p2", input -> {
            if (input.image() != raster) throw new AssertionError();
            return new OcrResult("total 12", 4, 4, List.of());
        }, request -> {
            var input = request.sources().get(0);
            return new EvidenceResult(List.of(new TextSpan(input.sourceId(), 0, 5, input.text().substring(0,5))));
        });
        if (!evidence.spans().get(0).equals(new TextSpan("v1/p2",0,5,"total"))) throw new AssertionError();
        var a = new ApplicationEntry(new ApplicationRef("fixture","A"),"Editor");
        var b = new ApplicationEntry(new ApplicationRef("fixture","B"),"Editor");
        var catalog = new ApplicationCatalog(List.of(a,b), List.of());
        if (!choose(catalog, "fixture", q -> new ChoiceResult(Optional.of(q.candidates().get(1).id())))
                .orElseThrow().equals(b.ref())) throw new AssertionError();
        if (choose(catalog,"absent",q -> new ChoiceResult(Optional.empty())).isPresent()) throw new AssertionError();
        System.out.println("snapshot, raster/evidence, duplicate display name and absent choice passed");
    }
}
""", encoding="utf-8")
    subprocess.run(["javac","-encoding","UTF-8","-d",str(folder),*map(str,files),str(witness)],check=True)
    subprocess.run(["java","-cp",str(folder),"proof.contracts.Composition"],check=True)
    print(f"{len(seen)} public Operation declarations compiled")
