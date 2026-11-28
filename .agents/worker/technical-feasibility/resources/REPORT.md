# Resource measurements on Windows

[Issue #32](https://github.com/DidacLL/escorIA/issues/32) · [Plan #19](https://github.com/DidacLL/escorIA/pull/19) · 28 November 2026

The resident core's idle working set was about 46 MiB. The core and JavaFX together were about 204–205 MiB resident by summed working sets, with about 1,059–1,060 MiB in private bytes under the JVM defaults on this host. The compiler used 1.23–1.61 CPU-seconds for three compile/load attempts and left the isolated JVM's working set above its pre-compile level through the ten-second post-work sample.

## Host and reproduction

MSI P65 Creator 8RD, Intel Core i7-8750H (6 cores, 12 logical processors), 24 GiB installed and 23.85 GiB visible to Windows, with 13.56 GiB of free physical memory reported at setup. Windows 10 Pro 22H2 x64 build 19045.7846, Ultimate Performance power plan, PowerShell 7.6.9, Temurin HotSpot 25.0.5.1+2 LTS with default G1 and heap sizing, and Gluon JavaFX SDK 25.0.5.1 for Windows x64 (runtime build +1). JavaFX used the Direct3D pipeline on the NVIDIA GeForce GTX 1050 Ti. Computer Use confirmed the dashboard was visible on the interactive desktop at 100% scaling with a primary work area of 1920 × 1050. [Host record](evidence/host.json) · [SDK used by the JavaFX proof](../javafx-windows/REPORT.md)

From this directory in PowerShell 7 on the interactive Windows desktop, pass your JDK root and the extracted JavaFX SDK's `lib` directory. Close any other instance of the JavaFX proof and leave the test windows alone during capture.

```powershell
.\measure.ps1 -JavaHome 'C:\path\to\jdk-25' -JavaFxLib 'C:\path\to\javafx-sdk-25.0.5.1\lib'
.\summarize.ps1 -EvidenceDir 'C:\path\printed\by\measure.ps1' | Format-Table
```

The script builds the existing [core](../core-ipc/src/CoreProcess.java), [dashboard](../javafx-windows/DesktopProof.java) and [compiler fixture](../packaged-routine/src/proof/Proof.java) with a measurement wrapper, creates a unique temporary evidence directory and runs two trials with fresh JVMs. Each trial uses these workloads.

1. **Resident core.** Start the loopback IPC core with an empty data directory. After a three-second settle, sample it alone for eight seconds with no clients.
2. **Core and JavaFX.** Start the dashboard and its companion stage in a single second JVM. Sample three seconds of launch and then ten seconds with both processes idle. The proof's reference JVM is absent. A separate client then starts the core's `ask-and-compute` Routine, confirms its nested `owner.ask` is pending, and disconnects. Sample eight seconds of detached waiting. Four concurrent clients each submit one 500 ms `slow-delay` and 40 paced `fast-echo` calls over loopback TCP. Verify all 164 results while the question remains pending, then send and verify the reply. Sample ten seconds of post-work idle. The dashboard is live and idle throughout the IPC steps. Its process runs independently of the core and the load driver.
3. **Compiler.** Stop the core and dashboard. Start the existing valid/invalid/edited-valid fixture in an isolated linked runtime with the same compiler modules as issue #25, plus `java.management` for sampling. Run the original fixture against the harness JAR on the JVM classpath. Capture five seconds before the first compile and ten seconds after all three attempts, including the two successful loads and typed calls. The measured PID runs the linked Java launcher directly.

Windows counters come from `System.Diagnostics.Process`, refreshed at approximately 100 ms intervals. Working set measures resident process pages, including shared pages. The combined working set sums the two per-process readings, so a shared page can appear twice. Private bytes count private allocation, including pages outside the working set. Each sampled JVM also records heap used, committed and maximum and JVM non-heap usage via `MemoryMXBean`. These are JVM counters and do not account for all native memory. Process CPU is the change in cumulative processor time divided by elapsed wall time. **100% means one fully occupied logical processor**, so multithreaded work can exceed it. JVM sampling and its logging are included in the three measured PIDs. The shell, IPC driver, build tools, system composition and GPU memory are outside those counters. [Working set](https://learn.microsoft.com/en-us/dotnet/api/system.diagnostics.process.workingset64) · [Private bytes](https://learn.microsoft.com/en-us/dotnet/api/system.diagnostics.process.privatememorysize64) · [Java heap counters](https://docs.oracle.com/en/java/javase/25/docs/api/java.management/java/lang/management/MemoryUsage.html)

## Results

Memory rows show the range of the two trial medians, except the compiler row marked **peak**. CPU rows show the range of whole-phase averages. A zero CPU delta means no increase was visible at the resolution of the process counter.

### Resident core and JavaFX

| Phase and measured process | Working set (MiB) | Private bytes (MiB) | Java heap used (MiB) | CPU |
| --- | ---: | ---: | ---: | ---: |
| Core only, idle | 45.5–45.6 | 481.7–482.7 | 5.1 | 0.00% |
| Core alongside JavaFX, idle | 45.5–45.7 | 481.7–482.7 | 5.1 | 0.00–0.16% |
| JavaFX dashboard and companion, idle | 158.4–159.1 | 577.0–577.1 | 49.6–49.7 | 4.03–6.85% |
| Core + JavaFX, idle | 204.0–204.9 | 1058.7–1059.9 | — | 4.19–6.85% |
| Core with detached owner question | 48.3–48.5 | 483.2–483.4 | 9.1 | 0.00% |
| Core during IPC burst | 52.2 | 485.5–485.6 | 17.1 | 5.78–9.61% |
| Core + JavaFX during IPC burst | 211.6–212.0 | 1061.7–1061.8 | — | 9.13–16.52% |
| Core after completed workload | 53.5–53.7 | 484.8–485.5 | 17.1–21.1 | 0.00–0.16% |
| Core + JavaFX after completed workload | 215.2–216.4 | 1060.5–1061.8 | — | 4.35–4.97% |

Each burst completed all 164 calls in 5136–5201 ms, and the original owner call then returned `itemA * 7 => 70`. The detached wait recorded zero additional core CPU ticks for eight seconds in both trials. JavaFX consumed measurable process CPU while idle. The resident core's CPU returned close to its idle reading after the burst, while its median working set rose from 45–46 MiB to 53–54 MiB. Both processes reported 388 MiB of committed Java heap during co-idle, of which the core used about 5 MiB and JavaFX about 50 MiB. This separates the cost of default heap commitment from the memory occupied by the proof's Java objects.

### Routine compilation and loading

| Phase | Working set (MiB) | Private bytes (MiB) | Java heap used (MiB) | CPU |
| --- | ---: | ---: | ---: | ---: |
| Before compilation (median) | 40.8–40.9 | 477.2–477.4 | 4.0 | 0.00–0.31% |
| Compile/load (sampled peak memory) | 99.6–114.7 | 494.4–509.9 | 32.0–36.0 | 206.76–236.67% |
| Ten seconds after compilation (median) | 93.2–93.7 | 487.4–488.1 | 36.0 | 0.00–0.47% |

The fixture compiled a valid body, rejected an invalid edit while preserving the earlier callable, and compiled and loaded the corrected body with a fresh class loader. The fixture took 518–626 ms internally. The sampler's begin-to-end window was 597–680 ms and included marker detection. The observed working-set peak within that window was 59–74 MiB above the pre-work medians for the same runs. The Windows lifetime peak at the end of compilation was 100.0–115.5 MiB. Individual short-lived allocations between samples can be missed. The linked JVM remained alive through the post-work sample, with 384 MiB of committed Java heap throughout. The timed measurements cover the complete fixture, including compilation, class loading, typed calls, diagnostics, and concurrent JVM runtime work.

## Implications and remaining verification

The large difference between private allocation, resident pages and heap use makes all three figures relevant when the core and frontend run together on less memory. The compiler introduces a short CPU burst and leaves measurable memory in the live JVM after the work finishes. Idle waiting by the tested core used no observable CPU, so the next measurements should focus on the cost of the resident processes, frontend activity, and real work brought in by the selected repertoire.

The packaged Stage 1 application still needs measurement on modest Windows hardware. Repeat core-only and attached-dashboard idle windows under representative background memory pressure, then measure save/compile/load, repeated reloads, actual concurrent Operations, and responsiveness while an owner interaction is pending. Capture working set, private allocation, heap, CPU, and paging behavior through post-work idle. The current runs cover one host, two short trials, an idle frontend with a companion fixture, and a separate compiler JVM. They establish no application-wide resource budget or limits for sustained operation, the active dashboard editor, GPU memory, or optional models.

[Per-phase summary](evidence/summary.csv) · [Trial 1 checks](evidence/trial-01/checks.txt) · [Trial 2 checks](evidence/trial-02/checks.txt). The evidence directories also contain the raw Windows and JVM samples.
