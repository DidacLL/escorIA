# Core, IPC, Detachment, and Waiting Calls — Proof Report (Issue #26)

## Environment and dependencies

- **OS:** Windows 10 `10.0` (`amd64`)
- **JDK:** OpenJDK `25.0.5.1` (`Temurin-25.0.5.1+2-LTS`, 64-Bit Server VM) installed at `C:\Program Files\Eclipse Adoptium\jdk-25.0.5.10002-hotspot`
- **External dependencies:** None (pure JDK 25 standard library; minimal RFC-8259 JSON parser/serializer in `src/MiniJson.java`)

## Proof sources

- `src/MiniJson.java` — UTF-8 JSON parser and serializer
- `src/CallableModel.java` — `OperationCall`, `OperationLookup`, `RuntimeBindings`, `Operation` (`final call`), `Routine`, `ThreadLocal` call-stack observation, and `java.util.logging` JSON-lines formatter
- `src/CoreProcess.java` — independent resident core (`FileLock` on `core.lock`, atomic `core.json` with Windows `AclFileAttributeView` owner-only ACL, loopback `ServerSocket`, virtual-thread request dispatch, serialized per-connection writer, `hello` handshake, `operation.invoke`, `execution.list`, `execution.inspect`, `interaction.pending`, `interaction.reply`, `core.shutdown`)
- `src/ClientHelper.java` — TCP/JSON client and independent core launcher/attacher
- `src/ProofRunner.java` — multi-JVM automated proof runner
- `run-proof.ps1` — reproducible compile + run script

## Command and observed results

Command:

```powershell
powershell -ExecutionPolicy Bypass -File ".agents/worker/technical-feasibility/core-ipc/run-proof.ps1"
```

Observed output (exit code `0`):

- **Stale descriptor recovery & independent core lifetime:** With a pre-existing stale `core.json` pointing to closed loopback port `1`, Client 1 (`ProofRunner client-step1` subprocess) detected the unreachable endpoint and free `core.lock`, launched `CoreProcess` (`pid=40200`, `sessionId=575bc8c3-0091-45f5-a24a-f23b103d7c83`), invoked `ask-and-compute` (`e1`), and exited. `CoreProcess` remained alive (`ProcessHandle.isAlive() == true`) after Client 1's JVM terminated.
- **Duplicate core prevention:** A second `CoreProcess` launch against the same data directory failed `FileChannel.tryLock()` on `core.lock` and exited with code `2`.
- **Detachment/reattachment & out-of-order IPC:** Client 2 (`ProofRunner client-step2` subprocess) attached to the same `sessionId` and `pid`, sent `slow-delay(250)` before `fast-echo("hello-concurrent")`, and received `fast-echo`'s invocation response and completion (`0.188 ms`) while `ask-and-compute` (`e1`) remained blocked waiting for owner input.
- **Correlated owner interaction:** Client 2 queried `interaction.pending`, received the pending `owner.ask` interaction for `e1`, verified an invalid non-integer reply returned `INVALID_ANSWER` while keeping the interaction pending, sent valid reply `"7"` (completing `e1` with `"itemA * 7 => 70"`), and verified a duplicate reply returned `ALREADY_RESOLVED`.
- **Nested observation & JUL JSONL persistence:** `execution.inspect` returned 2 nested `CallObservation` records (`owner.ask` `c2` with `parentCallId="c1"`, and `ask-and-compute` `c1` with `effects=["multiplied by 7"]`). After `core.shutdown`, `core.json` was removed and `observations.jsonl` persisted on disk with 3 completed call records (`fast-echo`, `owner.ask`, `ask-and-compute`). Note: `slow-delay(250)` was still sleeping when `core.shutdown` closed the core, so it was not recorded as completed.
- **Live incompatible core handling:** Against a live core running `protocolVersion=99`, a client with `protocolVersion=1` failed `hello` with `INCOMPATIBLE_PROTOCOL: Core protocolVersion=99, client=1`, did not launch a second core, and left the live incompatible core process running until explicitly shut down.

## Evidence limits and design implications

- **Windows-only execution:** Verified on Windows 10 x64; POSIX `PosixFilePermissions` fallback and Unix/macOS process detachment were not executed here.
- **Non-packaged JVM:** Executed directly via `javac`/`java` on JDK 25 rather than a `jpackage`/`jlink` installer image (covered separately by issue #25).
- **Minimal JSON & single-JVM-per-role:** Used a minimal custom JSON helper instead of a production JSON library; `CoreProcess` runs virtual threads per connection and per request, confirming no IPC reader or execution-thread blocking during `CompletableFuture.get()` waits.
- **Implication for accepted design:** The `APPLICATION-TECHNICAL.md` and `CALLABLES-TECHNICAL.md` contracts for independent core lifetime, `FileLock` + atomic descriptor, loopback TCP/JSON-lines with `hello` secret/version check, virtual-thread waiting `owner.ask` correlation, and `final call` nested observation work cleanly on JDK 25 without a service manager, broker, or external IPC framework.
