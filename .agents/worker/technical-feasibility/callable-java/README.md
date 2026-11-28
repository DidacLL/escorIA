# Callable Model & Routine Composition Proof (Issue #24)

Isolated Java 25 proof exercising the accepted Stage 1 native callable design from `documentation/design/CALLABLES-TECHNICAL.md` and `documentation/design/CALLABLES.md`.

## Layout

- `src/escoria/proof/callable/api/` — verbatim callable contracts from `CALLABLES-TECHNICAL.md` (`OperationCall`, `CheckedWork`, `OperationLookup`, `RuntimeBindings`, `Operation`, `Routine`).
- `src/escoria/proof/callable/families/` — example family interfaces (`ChooseText`, generic `Compare<T>`, concrete typed subinterfaces `CompareText` and `CompareWaveform`) and records.
- `src/escoria/proof/callable/builtins/` — standalone built-ins (`WordStatsOperation`, `MutatingOperation`, `ThrowingOperation`, `ParameterizedStandaloneOp`, `SameSignatureNonChooser`), compatible family built-ins (`RegexTextChooser`, `ScoringTextChooser`, `FailingTextChooser`, `LexicalCompareText`, `DirectGenericCompareText`, `PeakCompareWaveform`), and `OwnerInputOperation` with separate `OwnerPromptBridge`.
- `src/escoria/proof/callable/runtime/` — minimal in-process `OperationRegistry`, `ExecutionObserver`, `CallRecord`, and `RoutineGenerator` (`jdk.compiler` + child `URLClassLoader`).
- `src/escoria/proof/callable/ProofRunner.java` — self-contained verification runner (`P1`–`P7`, zero external dependencies).
- `bodies/` — verbatim owner-authored `execute` method bodies compiled and loaded at runtime.
- `REPORT.md` — recorded environment, commands, results, evidenced findings, limitations, and design implications.

## Reproduce

Requires JDK 25 (`javac` and `java`, standard modules `java.base`, `java.logging`, `jdk.compiler`; no Maven or third-party dependencies).

### PowerShell (Windows)

```powershell
$jdk = "C:\Program Files\Eclipse Adoptium\jdk-25.0.5.10002-hotspot\bin"
$proofDir = ".agents\worker\technical-feasibility\callable-java"
$outDir = Join-Path $env:TEMP "escoria-callable-proof-out"
Remove-Item -Recurse -Force $outDir -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Path $outDir | Out-Null
$sources = Get-ChildItem -Path (Join-Path $proofDir "src") -Recurse -Filter "*.java" | ForEach-Object { $_.FullName }
& (Join-Path $jdk "javac.exe") --release 25 -Xlint:all -d $outDir @sources
& (Join-Path $jdk "java.exe") -cp $outDir escoria.proof.callable.ProofRunner (Join-Path $proofDir "bodies")
```

### POSIX shell (Linux / macOS)

```sh
PROOF_DIR=".agents/worker/technical-feasibility/callable-java"
OUT_DIR="$(mktemp -d)"
javac --release 25 -Xlint:all -d "$OUT_DIR" $(find "$PROOF_DIR/src" -name '*.java')
java -cp "$OUT_DIR" escoria.proof.callable.ProofRunner "$PROOF_DIR/bodies"
rm -rf "$OUT_DIR"
```
