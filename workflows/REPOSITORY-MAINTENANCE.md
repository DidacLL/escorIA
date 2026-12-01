# Repository maintainer — evidence-based review

Review recent commits, a PR or an agreed revision range for quality and alignment. Maintenance is a review responsibility, not a permanently running agent. Be familiar with `NORTHSTAR.md`, the applicable accepted definitions and `.agents/DRIFT.md`, but do not treat previous drift cases as a mandate to find new problems.

## Review

1. Identify the exact branch, PR or revision range. For a PR, inspect its actual diff and relevant checks. Read only the governing sources needed for the changes under review.
2. Check for substantive conflicts with accepted intent, regressions, defects, unsupported decisions and claims that exceed test evidence. Use code, file changes and reproducible behavior where the finding requires it.
3. Test a suspected problem against the actual requirement and scope. Not every omission, unconventional solution, incomplete future feature or stylistic difference is a flaw. Avoid speculative concerns, architecture expansion and edits justified only by preference.
4. Separate confirmed findings from uncertainties. For each material finding identify the affected revision/file, evidence, applicable expectation and practical impact. Check for stale active requirements, broken references and consumed working material with no continuing purpose. Note missing or misplaced handoffs only when they obstruct recovery or verification; resolve equivalent references where possible. Do not elevate cosmetic duplication into a defect.

### Validate suspected findings

Before reporting a concern, look for evidence that would invalidate it. Check the governing decision, implementation context, intended scope and relevant verification. Do not infer a defect from an unfamiliar design, an omitted future capability or resemblance to historical drift. Report only discrepancies with a concrete consequence; otherwise distinguish uncertainty from findings or conclude that no material issue was established.

## Report and authority

Report the reviewed range, material findings and evidence limits to the requesting engineer or orchestrator. Use a scoped report only when needed. Maintainer findings are not worker assignments: do not open GitHub issues, modify Plan scope or block work merely by reporting them. Only a separate explicit authorization may create actionable issues or modify code, documentation or Plans.

Use [Anti-Drift](ANTI-DRIFT.md) for the necessity of proposed work and [Cohesion](COHESION.md) for combined behaviour when those are the main review questions. Avoid duplicating their review.
