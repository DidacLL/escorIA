# Core, IPC, Detachment, and Waiting Calls — Proof Report (Issue #26)

## Environment and dependencies

- **Windows host:** Windows 10 `10.0` (`amd64`), OpenJDK `25.0.5.1` (`Temurin-25.0.5.1+2-LTS`, 64-Bit Server VM) at `C:\Program Files\Eclipse Adoptium\jdk-25.0.5.10002-hotspot`
- **Linux (WSL2):** Linux `6.18.58.1-microsoft-standard-WSL2` (`amd64`, Ubuntu), OpenJDK `25.0.5.1` (`Temurin-25.0.5.1+2-LTS`, 64-Bit Server VM) at `~/.jdks/temurin-25`
- **External dependencies:** None (pure JDK 25 standard library; minimal RFC-8259 JSON parser/serializer in `src/MiniJson.java`)

## Proof sources

- `src/MiniJson.java` — UTF-8 JSON parser and serializer
- `src/CallableModel.java` — `OperationCall`, `OperationLookup`, `RuntimeBindings`, `Operation` (`final call`), `Routine`, `ThreadLocal` call-stack observation, and `java.util.logging` JSON-lines formatter
- `src/CoreProcess.java` — independent resident core (`FileLock` on `core.lock`, atomic `core.json` with POSIX `rw-------` or Windows `AclFileAttributeView` owner-only ACL, loopback `ServerSocket`, virtual-thread request dispatch, serialized per-connection writer, `hello` handshake, `operation.invoke`, `execution.list`, `execution.inspect`, `interaction.pending`, `interaction.reply`, `core.shutdown`)
- `src/ClientHelper.java` — TCP/JSON client and independent core launcher/attacher
- `src/ProofRunner.java` — multi-JVM automated proof runner
- `run-proof.ps1` / `run-proof.sh` — reproducible compile + run scripts for Windows and Linux

## Commands and observed results

- **Windows:**
  ```powershell
  powershell -ExecutionPolicy Bypass -File ".agents/worker/technical-feasibility/core-ipc/run-proof.ps1"
  ```
  Exited `0` (`ALL PROOFS PASSED.`). Verified `core.json Windows ACL entries=1`, `CoreProcess` survival after Client 1 exit, `FileLock` duplicate rejection (`exit=2`), Client 2 reattachment to the same `sessionId`, deterministic out-of-order IPC response correlation (`proof.delay` 300 ms sent first, 0 ms sent second, arrival order `[fast, slow]` matched by request ID), concurrent `fast-echo` completion while `ask-and-compute` waited on `owner.ask`, invalid/valid/duplicate `interaction.reply`, nested `CallObservation` tree, `observations.jsonl` persistence (3 records), and live incompatible core rejection (`INCOMPATIBLE_PROTOCOL: Core protocolVersion=99, client=1`).

- **Linux (WSL2):**
  ```bash
  .agents/worker/technical-feasibility/core-ipc/run-proof.sh
  ```
  Exited `0` (`ALL PROOFS PASSED.`). Verified `core.json POSIX permissions=rw-------`, `CoreProcess` survival after Client 1 exit, `FileLock` duplicate rejection (`exit=2`), Client 2 reattachment to the same `sessionId`, deterministic out-of-order IPC response correlation (`proof.delay` arrival order `[fast, slow]` matched by request ID), concurrent `fast-echo` completion while `ask-and-compute` waited on `owner.ask`, invalid/valid/duplicate `interaction.reply`, nested `CallObservation` tree, `observations.jsonl` persistence (3 records), and live incompatible core rejection (`INCOMPATIBLE_PROTOCOL: Core protocolVersion=99, client=1`).

## Evidence limits and design implications

- **macOS not executed:** Verified on Windows 10 x64 and Linux x64 (WSL2); macOS process detachment and filesystem behavior were not executed here.
- **Non-packaged JVM:** Executed directly via `javac`/`java` on JDK 25 rather than a `jpackage`/`jlink` installer image (covered separately by issue #25).
- **Minimal JSON:** Used a minimal custom JSON helper instead of a production JSON library; `CoreProcess` uses virtual threads per connection and per request, confirming no IPC reader or execution-thread blocking during `CompletableFuture.get()` waits.
- **Implication for accepted design:** The `APPLICATION-TECHNICAL.md` and `CALLABLES-TECHNICAL.md` contracts for independent core lifetime, `FileLock` + atomic owner-restricted descriptor (`AclFileAttributeView` on Windows, `PosixFilePermissions` `0600` on POSIX), loopback TCP/JSON-lines with `hello` secret/version check, virtual-thread waiting `owner.ask` correlation, and `final call` nested observation work identically across Windows and Linux on JDK 25 without a service manager, broker, or external IPC framework.
