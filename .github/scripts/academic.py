"""Select academic inputs and reuse only PDFs built for identical inputs.

The existing TeX corpus has independent document entry points, shared
preamble/bibliography and literal source inclusions. Treat all other tracked
TeX-tree inputs conservatively as shared. No generated files enter the key.
"""
import hashlib
import html
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
from urllib.parse import quote

ROOT = Path("documentation/tex")
STATE = Path(".ci-academic")
CACHE = Path(".ci-pdfs")
OUT = Path("documentation")
WORKFLOW = Path(".github/workflows/latex.yml")
SCRIPT = Path(".github/scripts/academic.py")
INCLUDE = re.compile(r"\\(?:input|include|pxInput)(?:\[[^\]]*\])?\s*\{([^}]+)\}")
MODULES = {"callable-api", "local-protocol", "core", "dashboard"}


def git_paths(*args):
    raw = subprocess.check_output(["git", *args, "-z"])
    return {Path(os.fsdecode(p)) for p in raw.split(b"\0") if p}


def academic_input(path):
    return ROOT in path.parents and ".agents" not in path.parts and path.suffix not in {".md", ".ps1"}


def software_input(path):
    return path == Path("pom.xml") or path.parts[0] in MODULES


def entries_and_inputs(paths):
    inputs = {p for p in paths if academic_input(p) and p.is_file()}
    entries = {p for p in inputs if p.suffix == ".tex" and r"\begin{document}" in p.read_text(encoding="utf-8")}
    if len({p.stem for p in entries}) != len(entries):
        raise SystemExit("Duplicate PDF output names")
    return entries, inputs - entries


def dependencies(source, entries, shared):
    result = set()
    pending = [source, *shared]
    entry_paths = {p.resolve(): p for p in entries}
    while pending:
        path = pending.pop()
        if path in result:
            continue
        result.add(path)
        if path.suffix != ".tex":
            continue
        for name in INCLUDE.findall(path.read_text(encoding="utf-8")):
            for candidate in (path.parent / name, ROOT / name):
                candidate = candidate if candidate.suffix else candidate.with_suffix(".tex")
                if candidate.resolve() in entry_paths:
                    pending.append(entry_paths[candidate.resolve()])
    return result


def fingerprint(paths, toolchain):
    digest = hashlib.sha256(toolchain.encode())
    for path in sorted(paths):
        digest.update(str(path).encode("utf-8") + b"\0")
        digest.update(hashlib.sha256(path.read_bytes()).digest())
    return digest.hexdigest()


def select(entries, shared, changed, full):
    # A deleted/renamed input no longer in the current tree may be a dependency.
    common_change = any(academic_input(p) and p not in entries for p in changed)
    return sorted(p for p in entries if full or common_change
                  or dependencies(p, entries, shared) & changed)


def emit(**values):
    with open(os.environ["GITHUB_OUTPUT"], "a", encoding="utf-8") as file:
        for key, value in values.items():
            file.write(f"{key}={value}\n")


def publication_allowed(event, ref, requested):
    if event == "push":
        return ref == "refs/heads/main"
    return (event == "workflow_dispatch" and ref.startswith("refs/heads/")
            and (ref == "refs/heads/main" or requested))


def plan():
    STATE.mkdir(exist_ok=True)
    tracked = git_paths("ls-files")
    base = os.environ.get("BASE", "")
    full = os.environ.get("FULL") == "true" or not base or base == "0" * 40
    if not full:
        try:
            changed = git_paths("diff", "--name-only", "--no-renames", base, "HEAD")
        except subprocess.CalledProcessError:
            print("Base unavailable: checking current inputs.")
            full, changed = True, tracked
    else:
        changed = tracked
    entries, shared = entries_and_inputs(tracked)
    workflow_changed = WORKFLOW in changed or SCRIPT in changed
    publish = publication_allowed(
        os.environ.get("GITHUB_EVENT_NAME", ""), os.environ.get("GITHUB_REF", ""),
        os.environ.get("PUBLISH_REQUESTED") == "true") and (
        full or workflow_changed or any(academic_input(p) for p in changed))
    selected = select(entries, shared, changed, full or publish or workflow_changed)
    if publish and not entries:
        raise SystemExit("No academic entry points to publish")
    toolchain = os.environ["P3CTEX_REF"] + "\0" + os.environ["TEXLIVE_IMAGE"]
    # Include the actual build recipe, not generated auxiliary files.
    toolchain += fingerprint({WORKFLOW, SCRIPT}, "academic-build-v1")
    documents = {str(p): fingerprint(dependencies(p, entries, shared), toolchain) for p in selected}
    (STATE / "plan.json").write_text(json.dumps(documents), encoding="utf-8")
    key = hashlib.sha256(json.dumps(documents, sort_keys=True).encode()).hexdigest()
    java = Path("pom.xml").is_file() and (full or any(software_input(p) for p in changed))
    print("Software verification:", java, "Academic publication:", publish)
    print("Selected academic sources:", *documents)
    emit(java=str(java).lower(), tex=str(bool(documents)).lower(),
         publish=str(publish).lower(), cache_key="academic-pdf-v1-" + key)


def planned():
    return json.loads((STATE / "plan.json").read_text(encoding="utf-8"))


def valid_pdf(path):
    if not path.is_file() or path.stat().st_size < 5:
        return False
    with path.open("rb") as file:
        return file.read(5) == b"%PDF-"


def prepare():
    missing = []
    for source, key in planned().items():
        cached = CACHE / (key + ".pdf")
        target = OUT / (Path(source).stem + ".pdf")
        if valid_pdf(cached):
            shutil.copyfile(cached, target)
            print("Reused:", source)
        else:
            missing.append(source)
    (STATE / "targets").write_text("".join(p + "\n" for p in missing), encoding="utf-8")
    emit(build=str(bool(missing)).lower())


def collect(publish):
    documents = planned()
    for source, key in documents.items():
        pdf = OUT / (Path(source).stem + ".pdf")
        if not valid_pdf(pdf):
            raise SystemExit("Missing or invalid PDF: " + str(pdf))
        CACHE.mkdir(exist_ok=True)
        shutil.copyfile(pdf, CACHE / (key + ".pdf"))
    keep = {key + ".pdf" for key in documents.values()}
    for pdf in CACHE.glob("*.pdf"):
        if pdf.name not in keep:
            pdf.unlink()
    if not publish:
        return
    site = Path("_site/documentation")
    site.mkdir(parents=True, exist_ok=True)
    links = []
    for source in sorted(documents):
        pdf = OUT / (Path(source).stem + ".pdf")
        shutil.copyfile(pdf, site / pdf.name)
        links.append(f'<li><a href="{quote(pdf.name)}">{html.escape(pdf.stem)}</a></li>')
    sha = os.environ["GITHUB_SHA"]
    (site / "index.html").write_text(
        '<!doctype html><html lang="ca"><meta charset="utf-8">'
        '<title>escorIA — Documentació acadèmica</title>'
        '<h1>escorIA — Documentació acadèmica</h1>'
        f'<p><a href="https://github.com/DidacLL/escorIA/tree/{sha}/documentation/tex">Fonts publicades</a></p>'
        '<ul>' + "\n".join(links) + '</ul></html>', encoding="utf-8")
    (site.parent / "index.html").write_text(
        '<!doctype html><html lang="ca"><meta charset="utf-8">'
        '<title>escorIA</title><h1>escorIA</h1>'
        '<p><a href="documentation/">Documentació acadèmica</a></p></html>', encoding="utf-8")


if __name__ == "__main__":
    command = sys.argv[1]
    if command == "plan":
        plan()
    elif command == "prepare":
        prepare()
    elif command == "collect":
        collect(os.environ.get("PUBLISH") == "true")
    else:
        raise SystemExit("Unknown command: " + command)
