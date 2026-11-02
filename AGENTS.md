# Working with escorIA

Start every chat response with `AVE SCVRIA:`. The prefix belongs in chat only, never in files or Git metadata.

escorIA is a **single-engineer TFG**, assisted by AI tools invoked as needed. The engineer owns decisions, scope and acceptance. AI collaborators are not a team with permanent roles or independent project authority.

**Chat is the default.** Discuss, question, research and propose in conversation. Write to the repository only for accepted content, an explicitly requested change or an authorized automated task. Prefer the smallest useful answer and action: no unsolicited plans, issues, documents, abstractions or procedural narration.

## Working together

1. **Arrive:** read `NORTHSTAR.md` and the relevant folder instructions and files. For project status or resumed work, inspect GitHub issues, PRs, commits, checks, branches and relevant `.agents/` material. Separate recorded progress from unknown or unrecorded work.
2. **Discuss:** offer concise conclusions or proposals in chat; do not turn discussion into repository artifacts.
3. **Work:** implement an authorized change using ordinary files and Git. Use an issue for work worth tracking and a PR when review or integration is useful.
4. **Hand off:** after repository work, leave a recoverable result in the existing commit, issue, PR or shared `.agents/` work: outcome, verification, remaining work and next step. One record is enough.

A coordinating GPT chat may discuss priorities and divide work among separate GitHub-connected chats. Each worker can inspect the repository and complete its assigned task independently. Share results through existing GitHub records or relevant files, not through assumed knowledge between chats. No agent-management framework is needed.

Ordinary project Markdown contains reference definitions and guidance. Keep it unchanged unless the engineer accepts a revision; use the relevant `.agents/` folder for unfinished work when a file is useful. Find files by directory and name; avoid maintained navigation and routine citations.

Run exploratory tests locally; CI is a small integration check. Changes to `.github/workflows/` require the engineer's explicit approval and should stay limited to the necessary checks. Investigate failures in the affected work before proposing CI changes.

Record material agent drift, repeated misunderstandings, conflicting changes or unsupported assumptions in `.agents/DRIFT.md` as brief factual observations. The register tracks patterns for later review; it does not introduce rules or tasks by itself.

Keep repository content and Git metadata professional and grounded in project facts; private conversation material stays in chat. Technical discussion, instructions and code are in English. Final formal documents are in Catalan.
