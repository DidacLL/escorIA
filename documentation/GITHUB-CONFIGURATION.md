# Git and GitHub configuration

**Scope:** Repository workflow, hosted settings and checks for `DidacLL/escorIA`. GitHub-hosted settings are not defined by this document and must be configured in the repository UI or API. This document distinguishes settings **observed on 8 November 2026** from agreed configuration still awaiting application.

## 1. Repository

| Setting | Observed value |
|---|---|
| Repository | `DidacLL/escorIA` |
| Visibility | Private |
| Default branch | `main` |
| Merge commits | Allowed |
| Squash merges | Allowed |
| Rebase merges | Allowed |
| Automatic head-branch deletion | Disabled |
| Auto-merge | Disabled |
| Allow updating PR branch via GitHub | Disabled |
| `main` protected | No |
| Repository rulesets | None |

These are observed GitHub settings, not a claim that the desired protection is already active. Local Git configuration, credential storage, editor setup and workstation tooling are not captured in the repository and are not defined here.

## 2. Branches, pull requests and integration

- `main`: integrated project state.
- Task branches: temporary changes, reviewed and integrated through PRs; no fixed branch-prefix taxonomy is required.
- Ordinary authorized work can use one PR. Coordinated multi-worker Plans use **one PR per Plan**; workers contribute to the same branch. Do not create separate PRs for partial tasks of that Plan.
- The engineer approves integration. A successful check indicates only that the configured checks passed; it is not acceptance of design decisions or an AI report.
- PR descriptions hold objective, scope and acceptance criteria; commits and PR comments retain progress and handoffs. Integration history remains available when a branch is deleted.
- Close superseded PRs without merging obsolete changes. Delete obsolete branches after verifying their content is already integrated or no longer needed.

As observed: PR #5 has been merged; PR #4 was closed as superseded; PR #6 is open with the CI event/check changes. The old branches `agentic/academic-engineering-docs` and `docs/product-exploration` still exist, although their relevant content is already in `main`. This is a recorded state, not a maintenance process.

## 3. CI

Workflow source: `.github/workflows/latex.yml`.

### In `main` at the time of inspection

- Workflow name: `LaTeX PDF`; job ID: `pdf`.
- A workflow run is triggered by PR or `main` push **only when** a file matching `documentation/tex/**/*.tex` changes.
- The job identifies affected standalone TeX documents through source-file changes and `\\input`/`\\include` dependencies.
- Affected documents are compiled with P3CTeX, TeX Live, pdfLaTeX and BibTeX. Generated PDFs are uploaded as the `documentation-pdf` artifact.
- Supporting files alone (for example `.bib`, images or styles) do not cause a run; avoiding unnecessary compilation is deliberate.

### Accepted change in PR #6 (not yet merged)

- Workflow name: `CI`; stable job/check ID: **`ci`**.
- GitHub triggers the workflow on **every PR and every push to `main`**, without event-level path filters.
- The job's lightweight change/dependency scan decides whether a PDF build is needed.
- P3CTeX checkout, TeX Live compilation and artifact upload run only when affected TeX sources are found; otherwise the job completes successfully without the expensive steps.
- The PDF build and BibTeX behavior are unchanged by this CI-trigger update.

The proposed `ci` check passed on [PR #6 run #13](https://github.com/DidacLL/escorIA/actions/runs/42508185245). It is not a required branch check until the change is merged and the hosted protection rule is configured.

## 4. `main` protection — configuration awaiting the engineer

At the time of inspection there is **no active ruleset and `main` is unprotected**.

Proposed minimal protection, to apply **after PR #6 is merged**:

| Rule | Desired configuration |
|---|---|
| Target | Default branch / `main` |
| Prevent deletion | Enabled |
| Block force pushes | Enabled |
| Require PR before merging | Enabled |
| Required approving reviews | 0 (single maintainer) |
| Require successful status check | **`ci`**, source GitHub Actions |
| Require branch up to date | Disabled; avoid redundant checks |
| Merge queue and deployment gates | Not required |
| Administrator bypass | Do not grant an unconditional bypass if self-enforcement is desired |

Do not require the old `pdf` check: it is absent for unrelated changes in `main`, and PR #6 replaces it with the consistently present `ci` job. Avoid adding other checks before they exist and run reliably.

Repository settings also support enabling **automatic deletion of merged PR head branches**. This is a separate General → Pull Requests option, presently disabled. Deleting a branch does not remove its PR or commit history.

Hosted branch protection can depend on the repository's GitHub plan and settings. No protection has been enabled by this documentation change.

## 5. Changes to the environment

- Changes to workflows, GitHub rules or harness instructions require engineer authorization.
- Any configuration claim should be checked against the live repository rather than inferred from this file.
- Version the parts that can be expressed as repository files. Record hosted settings here when established; do not describe planned settings as active.
- Keep the harness separate from escorIA's product architecture: GitHub checks and AI collaboration are development mechanisms, not product runtime components.
