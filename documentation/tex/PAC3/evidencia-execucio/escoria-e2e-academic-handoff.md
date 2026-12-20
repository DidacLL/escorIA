# escorIA: local end-to-end observation for the academic agent

## Scope and provenance

Observed on 20 December 2026 on Windows 10 Pro 64-bit, using Temurin Java 25.0.5.1 and JavaFX 25.0.5.1. The checkout was `plan/stage1`, commit `d787c1235e7bbb9be7c3b35f49526a57b062bef7`, with no tracked or untracked changes reported by `git status --short` before or after the exercise. This is a point-in-time development revision, not a claim that the engineer accepted the implementation or that the project is complete.

The current sources were built offline with Maven `install -DskipTests`; the reactor succeeded, but automated tests were explicitly skipped. Core and Dashboard were launched as separate Java processes using compiled development classes and locally resolved dependencies. Both used a new isolated `app-data` directory beside this report, rather than the checkout's existing `.escoria` data. The Dashboard was operated interactively through Computer Use. This was not an MSI installation or a test of the packaged distribution.

## Observed journeys

1. **Connection and discovery.** With the separately launched Core running, Home reported `Core: Available`. Playground listed named Operations and Routines, descriptions, types and family information. Selecting Edit-Distance Similarity exposed two labelled text inputs. Screenshots: `01-home.png`, `02-playground.png`.
2. **Operation execution and inspection.** Entered `kitten` and `sitting` and clicked Run. The recorded execution completed with score `0.5714285714285714`, consistent with a normalized edit distance of three over seven characters. Activity displayed the caller, timestamps, input, and output. Run ID: `55737021-4239-473c-9543-c8ac85958351`. Screenshots: `03-similarity-run.png`, `04-activity-run.png`. The displayed 18.0007 ms is a single application-reported duration, not a benchmark.
3. **Authoring and compilation.** In Configuration, created `escoria.custom.AcademicUppercase`, declared `java.lang.String` input and output and entered `return input.toUpperCase(java.util.Locale.ROOT);`. Save added the Routine to the list; Compile reported `Compiled. Available at the next Core start.` The callable reference updated to show the execute signature. Screenshots: `05-routine-editor.png`, `06-routine-compiled.png`. This trivial Routine validates the authoring pipeline, not composition of Operations or practical assistance.
4. **Lifecycle, discovery and execution after restart.** Home's Stop Core changed status to Stopped. Start Core then reported that the launcher was not found in the isolated development root; no installed launcher had been supplied. The Core was subsequently started externally with the same test root. The Dashboard reconnected, and the newly compiled Routine appeared in Playground. Input `escorIA` returned `ESCORIA`; Activity showed the completed Run and its input/output. Run ID: `152eda89-88f1-4895-8e84-1d98cb372793`. Screenshot: `07-authored-routine-result.png`.
5. **History across Core restart.** After the restart, Activity's All Runs displayed both the earlier similarity Run and the later authored Routine Run, with the earlier result still inspectable. Screenshot: `08-all-runs.png`. Home's session count reset after the restart. This is one normal restart, not a crash-recovery or concurrency test.

## Interpretation and limitations

These observations establish a working development-mode path from Dashboard input through a separately running Core to a recorded result, plus one basic save/compile/restart/discover/execute authoring cycle and persisted history. They do not establish complete Stage 1 acceptance, correctness of the whole repertoire, robustness under load, or the usability of the application for every owner.

The editor presents Java types, imports and a raw Java body; the callable reference provides a signature and short API hints. The tested authoring case required knowledge of Java and a restart before discovery. The Playground presents readable names and descriptions for built-in examples, while class names and technical types remain visible in details. Run details are vertically scrollable; Activity provides a more spacious input/output view. These are observations of this window and scenario, not a formal usability or accessibility study.

The Start Core failure is specific to the manually assembled development run, whose isolated root contained no packaged executable. It is not evidence that an installed application's launcher fails. A transient Activity view immediately after restart showed previously selected details while the session list was updating; it was not systematically reproduced, so do not present it as a confirmed defect.

Not exercised: MSI installation or clean-host startup; packaged start/restart; independent Dashboard close/reopen; error and compiler-diagnostic paths; authored Routine composition; compare workflow; notifications and owner questions; concurrent, long-running or interrupted work and continuation; configuration and retained-information editing; documentation navigation; model-backed operations, OCR and speech; quantitative performance or accessibility. The ordinary tests were not run in this session. These omissions restrict any academic claim to the specific journeys above.

## Evidence files

The eight PNGs are individual, unmodified Computer Use window captures in the adjacent `screenshots` directory; they are not embedded in this document. The isolated test data and compiled Routine remain in `app-data`. The `runtime-deps` directory contains the local runtime dependencies copied for this development launch. Screenshots show synthetic inputs and generated Run IDs. Refer to the commit and this report's conditions when reusing the images.
