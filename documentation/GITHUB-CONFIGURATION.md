# Git and GitHub configuration

**Scope:** Version control and development-harness settings for `DidacLL/escorIA`. GitHub-hosted rules are configured in GitHub, not by this document. **Observed state: 8 November 2026.** Recheck live settings after changes.

## Repository

| Setting | Observed value |
|---|---|
| Visibility | Private |
| Default branch | `main` |
| Repository merge methods | Merge commit, squash and rebase enabled |
| Automatically delete merged head branches | Disabled |
| Automatic PR merge | Disabled |
| Allow updating PR branches via GitHub | Disabled |
| `main` protected | Yes, by ruleset `Main CI` |

The documented environment does not specify a developer's local Git settings, credentials, editor or workstation setup.

## Branch and PR workflow

- `main` holds integrated work. Task branches hold proposed changes.
- Use a PR for integration. For coordinated work, one PR represents one Plan; contributing workers use that Plan branch rather than opening separate PRs.
- The engineer accepts changes. A passing status check verifies the configured check, not the correctness of engineering decisions.
- Preserve objective, scope and acceptance criteria in the PR description; record progress and handoffs in commits and PR comments.
- Close obsolete PRs without merging their outdated content. Delete short-lived branches after integration or verified supersession; GitHub currently does **not** delete merged branches automatically.

## CI — implemented on `main`

File: `.github/workflows/latex.yml`.

| Property | Configuration |
|---|---|
| Workflow | `CI` |
| Required job/check | `ci` (GitHub Actions) |
| Events | Every pull request and every push to `main` |
| Check behavior | Runs on all applicable events, even without TeX changes |
| Costly PDF steps | Conditional on affected `.tex` sources |
| Artifact | `documentation-pdf`, only when a PDF build ran |

The job compares changed `.tex` files under `documentation/tex/` with standalone documents and their recursively included `\\input` / `\\include` files. If no document is affected, it reports success without checking out P3CTeX or starting the TeX Live container. Otherwise it compiles the selected documents with P3CTeX, pdfLaTeX and BibTeX and uploads generated PDFs.

Changes exclusively to bibliography files, images or style/class files do not currently select a PDF rebuild. This is an intentional limit of the existing selector, not proof that those changes cannot affect the PDF.

The `ci` job was verified successful on [PR #6, run #13](https://github.com/DidacLL/escorIA/actions/runs/42508185245). PR #6 is merged. A successful build does not verify the technical meaning of a document.

## Main branch ruleset — observed

[Ruleset `Main CI`](https://github.com/DidacLL/escorIA/rules/26807070) (ID `26807070`) is **active**, targets the default branch and has **no bypass actors**.

| Rule | Observed setting |
|---|---|
| Restrict deletions | Enabled |
| Block force pushes (`non_fast_forward`) | Enabled |
| Restrict creations | Enabled |
| Restrict updates | Enabled |
| Require linear history | Enabled |
| Require deployments | Enabled; zero deployment environments specified |
| Require pull request | Enabled; 0 approvals |
| PR merge methods in ruleset | `merge` only |
| Required status check | `ci` from GitHub Actions |
| Require branches up to date | Disabled (`strict_required_status_checks_policy: false`) |

**Configuration conflicts requiring engineer correction:**

- **Linear history versus merge-only:** linear history prevents merge commits, but the ruleset permits only merge commits. Permit squash or rebase, or disable the linear-history requirement.
- **Restrict updates without bypass:** this restricts updates to the protected branch to bypass actors, but none are configured. It can prevent normal PR integration. Keep the PR requirement and required check; remove the update restriction unless deliberately using a bypass-based workflow.
- Restrict creations is unnecessary for an existing default branch. The required-deployments rule has no named target; remove it unless there is an actual deployment gate.

These are **observed settings and identified conflicts**, not claims that they have been corrected. This documentation PR does not change hosted GitHub rules.

## Configuration changes

Repository configuration and CI changes require engineer authorization. After changing hosted settings, verify them against GitHub and update the observed values here. Keep development-harness rules separate from escorIA's runtime architecture.