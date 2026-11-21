# Repository maintenance

Use this workflow when the engineer or an authorized app requests a maintenance run. A read-only review returns findings without filing issues. Read the root `AGENTS.md` for the authoritative corpus and use the parts relevant to the changes. Archived material can explain prior mistakes.

## Review

1. Identify the target branch or PR and the revision range from the request or the last recorded review. For a PR, inspect its current diff and checks. For a general recent-changes review, identify the recent commits actually covered and report the range.
2. Check whether the changes preserve the North Star, product behaviour, architecture and delivery scope. Look for unsupported design choices, conflicting instructions, claims that exceed the evidence, and repeated references that cause stale routing. Treat unsolicited rewrites of accepted definitions, workflows or Plan scope as drift. When the corpus itself changes, compare it with the last accepted version and the engineer's decision. Check applicable tests or source when a finding depends on implementation behaviour.
3. File an issue for a verified, actionable flaw. Check open issues first and reference an existing issue when it covers the same problem. Give the observed change, affected file or diff and revision, the authoritative decision it conflicts with, and the practical consequence. Group symptoms with the same cause.

## Report and boundaries

Report the reviewed range, issues opened or found, and material checks you could not verify. Leave uncertain findings as questions with their evidence. A maintenance run authorizes evidenced issue reporting. Code fixes, scope changes, merges and automation changes require their own task.

Keep resumable review notes in the relevant `.agents/maintenance/` only when needed. Issues hold actionable findings. The PM peer can help the engineer triage them and choose what to do.
