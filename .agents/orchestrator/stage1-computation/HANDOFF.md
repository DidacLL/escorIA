# Plan D handoff: resume point

Read this to continue Plan D (PR #88, branch `plan/stage1-computation`, base `stage-1`) after any session stops. Read [BRIEF](BRIEF.md), `AGENTS.md` and the PR description first. Update the **Status** and **Next** sections whenever a step completes, and delete this file when the Plan is integrated (see AGENTS.md on consumed material).

## Status (updated 2026-12-10)

| Milestone | Content | State |
|---|---|---|
| M1 | `stage-1` sync (`4e707a2`), Maven deps, `LexicalText`, `E5Encoder` (#81 native isolation), `QwenLocalGenerator` (llama-server adapter), `PlanDSettings`, registrar seams, `CoreRuntime.close()` teardown | Done, `f5a2315` |
| M2 | 18 semantic Operations (`escoria.core.semantic`) | Done, merged `f8940a4` |
| M3 | 7 text Operations (`escoria.core.text`) | Done, merged `175400d` |
| M4 | 11 learning/structural Operations (`escoria.core.learning`, JGraphT matching) | Done, merged `3659f52` |
| E2E | Opaque-box tests, Tiers 1–4 (`core/src/test/java/escoria/core/e2e/`: 180/180/40/20) | Done, merged `fc22c4f` |
| M5 integration | `CoreFoundationTest` updated to 39 registered Operations | Done, `8b18a1a` |
| M5 Tier 1 | 267/267 (T1 + unit) | Done, `222b88d` |
| M5 Tier 2 | 447/447 | Done, `317285d` |
| M5 Tier 3 | 487/487, including live E5/Qwen `@EnabledIf` tests | Done, verified at `317285d` |
| M5 Tier 4 | `t411` test fix: exclude duplicate-key items from fuzzy residual. Full reactor `mvn -B -ntp test` passed 510/510 (local-protocol 3, core 507). `verify-foundation.ps1` passed. | Commit follows this handoff; `verify-resident.ps1` is in the commit message |
| M5 Tier 5 | White-box adversarial hardening (Challenger, then Worker, then Reviewer and Auditor) | **Not started** |
| M6 | Publish on PR #88, merge latest `origin/stage-1`, integrate into `stage-1`, re-verify, clean up | **Not started** |

The registered Operation count is 39: 3 pre-existing, 18 semantic, 7 text and 11 learning, across 7 families. Plan D does not change the `callable-api` or `local-protocol` contracts.

## Next

1. **Tier 5.** Probe the implementations adversarially against the owning specifications: `documentation/design/operations/{semantic-selection,text-transformation,learning-structural}.md`, `READINESS.md` and `CALLABLES-TECHNICAL.md`. Focus on substitution within families, nested Routine composition, raw/prepared agreement (`retrieve.prepared.*`, `classify.nb.fitted`, `estimate.mean.prepared`), Qwen failure interpretation, UTF-16 spans and allocation limits. Add regression tests only for real gaps. Fix production code only where a test exposes a deviation from the spec.
2. **Re-verify.** Run `mvn.cmd -B -ntp test` (about 10 min), `verification/verify-foundation.ps1` and `verification/verify-resident.ps1` (pass `-Maven <path to mvn.cmd>`).
3. **M6.** Merge `origin/stage-1` into the branch. As of 2026-12-10 it is 2 commits ahead of the M1 baseline, both doc-only: `ROADMAP.md`, `workflows/ORCHESTRATOR.md` and `LATEX-EXPERT.md`. Re-verify, push, update the PR milestones (verified completion only), and merge PR #88 into `stage-1`. Re-verify on `stage-1`. Delete the local `plan-d/*` branches and this file.

## Environment notes

- Windows, Java 25, Maven at `C:\ProgramData\chocolatey\lib\maven\apache-maven-3.8.6\bin\mvn.cmd`.
- E5 and Qwen are optional and off by default. Live tests run only when their settings or assets are present, through `@EnabledIf`. Deterministic baseline execution must never require them.
- Detailed agent records (handoffs, gate tables, `PROJECT.md`, `TEST_READY.md`) are outside the repository at `%USERPROFILE%\.gemini\antigravity\scratch\teamwork\1a431d9e-452e-44f3-b32d-a60ce823e81f\.agents\teamwork\`. They are useful but not required. This file together with the commits is sufficient.
