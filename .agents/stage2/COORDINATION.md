# Working across Stage 2 branches

Use the [landing](PLAN.md) for assignments. These are recovery notes for contributors inheriting earlier work.

## What survived the rollback

At [207d133](https://github.com/DidacLL/escorIA/commit/207d133ff622ae6570db34c31c96393b38b97842), only planning and drift documentation differs from [306f004](https://github.com/DidacLL/escorIA/commit/306f00472198fbd99bd1e3ee1492ab5cfa6b72c4). The Core, Dashboard and local protocol trees match the [pre-sanitization snapshot](https://github.com/DidacLL/escorIA/commit/02276220045b96c348b70dec2b0ad0890e055d8c). Inspect inherited code where the assignment relies on it. Survival establishes neither acceptance nor a defect.

The later Trigger, stop and notification changes through `81711b8` were withdrawn. The closed replacement at `4bf72b3` also removed tests. Do not recover either contribution by merging an old head. A historical GitHub merge badge or a stale local tracking ref can outlive a rollback.

## When a branch already exists

Compare the live target and head before writing. From a checkout with current refs, use `git diff --name-status origin/stage2...HEAD` for the contribution and `git diff origin/stage2 HEAD -- <path>` for the actual difference at a disputed path. Check the working tree for concurrent edits. Preserve unrelated work. If the branch diverged, isolate the intended changes before integration.

- The Companion draft at `dc908b1` also changes the root `pom.xml` and `distribution/build.ps1`. Reconcile those hunks with Distribution before either side edits packaging.
- The Distribution head at `c5a5ab0` changes an installer design note. Verify the actual installed application independently.
- The experimental lineage through `757e2b8` includes unrelated application history. Leave active experiments alone. For any later authorized transfer, inspect the exact commits and paths. Keep the experimental model server out of product code.

For an isolated Windows check use a fresh Core root and verify the configured port is free. Do not share an owner installation or stop another session's Core. Report the observed outcome, revision and any unverified dependency directly in the working contribution.
