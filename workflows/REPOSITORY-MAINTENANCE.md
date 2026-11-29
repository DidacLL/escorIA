# Repository maintainer — evidence-based review

Review recent commits, a PR or an agreed revision range for quality and alignment. Maintenance is a review responsibility, not a permanently running agent. Use the product and Stage 1 entry point in AGENTS.md and the applicable owning specifications. Review the adequacy of the actual solution; historical drift is evidence of previous mistakes, not a mandate to find new ones.

## Review

1. Identify the exact branch, PR or revision range. For a PR, inspect its actual diff and relevant checks. Read only the governing sources needed for the changes under review.
2. Check for substantive conflicts with accepted intent, regressions, defects, unsupported decisions and claims that exceed test evidence. Use code, file changes and reproducible behavior where the finding requires it.
3. Test a suspected problem against the actual requirement and scope. A design gap matters if the intended behaviour, shared implementation or feasibility cannot be established from the design. Coding choices within a settled design and potential improvements are not in themselves defects. A review can establish that a solution is adequate.
4. Separate confirmed findings from uncertainties. For each material finding identify the affected revision/file, evidence, applicable expectation and practical impact. Note missing or misplaced handoffs only when they obstruct recovery or verification; resolve equivalent references where possible. Do not elevate cosmetic duplication into a defect.

### Validate suspected findings

Before reporting a concern, look for evidence that would invalidate it. Check the governing decision, implementation context, intended scope and relevant verification. Do not infer a defect from an unfamiliar design, an omitted future capability or resemblance to historical drift. Report only discrepancies with a concrete consequence; otherwise distinguish uncertainty from findings or conclude that no material issue was established.

## Report and authority

Report the reviewed range, material findings and evidence limits to the engineer in chat or a dedicated `.agents/maintenance/` report. Maintainer findings are not worker assignments: do not open GitHub issues, modify Plan scope or block work merely by reporting them. Only a separate explicit authorization may create actionable issues or modify code, documentation or Plans.

Use `.agents/maintenance/` for reports, supporting evidence and unfinished review notes when persistence is useful. Keep reports navigable; detailed working analysis may stay in that scoped area without being copied into PR descriptions.
