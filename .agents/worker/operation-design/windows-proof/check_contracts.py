"""Compile the Stage 1 SDD declarations in their specified Java packages."""
from pathlib import Path
import re
import subprocess
import tempfile

design = Path(__file__).resolve().parents[4] / "documentation/design"
api = "escoria.callable"
domains = {
    "files-documents": "files",
    "computer-interaction": "computer",
    "semantic-selection": "semantic",
    "text-transformation": "text",
    "learning-structural": "learning",
    "recognition": "recognition",
}
declaration = r"(?P<declaration>(?P<public>public )?(?:abstract )?(?:enum|record|interface|class) (?P<name>\w+))"
declaration_start = re.compile(r"^(?:@\w+\n)*" + declaration, re.M)


def imports(*packages):
    return "".join(f"import {package}.*;\n" for package in packages)


jdk_imports = """
import java.util.*;
import java.math.*;
import java.time.*;
import java.nio.file.Path;
import java.net.URI;
import java.awt.image.BufferedImage;
"""


def write_declarations(doc, package, output, first_block_only=False):
    for block in re.findall(r"^~~~java\n(.*?)\n~~~", doc.read_text(encoding="utf-8"), re.M | re.S):
        matches = list(declaration_start.finditer(block))
        if not matches or matches[0].start() != 0:
            continue
        for match, stop in zip(matches, [*(m.start() for m in matches[1:]), len(block)]):
            source = block[match.start():stop]
            if not match["public"]:
                position = match.start("declaration") - match.start()
                source = source[:position] + "public " + source[position:]
            path = output.joinpath(*package.split("."), match["name"] + ".java")
            if path.exists():
                raise ValueError(f"Duplicate public type {package}.{match['name']} in {doc.name}")
            path.parent.mkdir(parents=True, exist_ok=True)
            dependencies = imports(api) if package != api else ""
            path.write_text(f"package {package};\n{dependencies}{jdk_imports}{source}", encoding="utf-8")
            yield path
        if first_block_only:
            return


with tempfile.TemporaryDirectory() as work:
    folder = Path(work)
    files = list(write_declarations(design / "CALLABLES-TECHNICAL.md", api, folder, first_block_only=True))
    api_size = len(files)
    for doc, domain in domains.items():
        files.extend(write_declarations(design / "operations" / (doc + ".md"), f"{api}.{domain}", folder))
    header = "package proof.contracts;\n" + imports(api, *(f"{api}.{d}" for d in domains.values())) + jdk_imports
    witness = folder / "Composition.java"
    witness.write_text(header + """
class Composition {
    static TextPart snapshot(DocumentPart part, String id) {
        return new TextPart(id, part.text());
    }
    static EvidenceResult recognize(PageImage page, String snapshotId,
                                    RecognizeImageText ocr, ExtractEvidence extract) throws Exception {
        var result = ocr.call(new OcrInput(page.image(), List.of("ca"), OcrLayout.AUTO));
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
    static ChoiceResult chooseByCriterion(OperationLookup ops,
                                          CriterionChoiceRequest input) throws Exception {
        return ops.require("choose.criterion.qwen", CriterionChoiceRequest.class, ChoiceResult.class).call(input);
    }
    static EvidenceVerdict judgeEvidence(OperationLookup ops,
                                         EvidenceClaim input) throws Exception {
        return ops.require("judge.support.qwen", EvidenceClaim.class, EvidenceVerdict.class).call(input);
    }
    static WeightedMatch match(OperationLookup ops,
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
    print(f"{api_size} shared API declarations and {len(files) - api_size} domain declarations compiled")
