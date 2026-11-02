# Collaboration

escorIA uses ordinary GitHub and filesystem collaboration across AI providers.

**Context canary: `ESCORIA-ROOT-01`.** Read this file and the relevant local `AGENTS.md` at the start of a new session. Recheck the current files after context compaction, before resuming an old handoff, or when unsure of the project boundaries. A missing or outdated canary means the instructions must be reloaded; remembering a token alone does not establish compliance.

## Arriving or recovering context

For a project status question or to resume work:
1. Inspect open issues and PRs, recent commits, relevant CI results, and unmerged branches. Read their latest results and handoffs where relevant.
2. Read `NORTHSTAR.md` and the relevant domain definitions. Inspect local `.agents/` work only where it contains ongoing material not captured in GitHub.
3. Give a concise account of verified work, changes awaiting review, unresolved decisions, any known missing context and the next useful step. GitHub shows recorded activity, not necessarily all project progress; distinguish unrecorded work from confirmed absence of work.

For a focused request, load only its relevant instructions and files rather than the whole repository.

## Contributing and handing off

Complete simple tasks directly. Use issues for work requiring tracking or coordination, PRs for reviewable changes, and ordinary commits for completed changes. Use a domain's `.agents/` area for explorations, drafts and partial work that do not fit an existing GitHub discussion.

**Every substantive work session must leave a recoverable handoff.** Use the existing work surface:
- A descriptive commit message (including a body if needed) can record the result of a self-contained change.
- For collaborative work, update the relevant existing issue, PR or shared handoff.
- For unfinished work with no suitable GitHub record, save the necessary context in the relevant `.agents/` area.

Include only what a later agent needs: actual outcome, evidence or changed files, unresolved points and a practical next action. One handoff is enough; do not create parallel status files, new issues, templates or reports merely to satisfy this rule. When a request prohibits repository writes, return the handoff in the conversation instead.

## Project boundaries

Ordinary project Markdown and published documents are stable references; agents draft proposed changes in the corresponding `.agents/` area. Only the owner accepts changes into stable definitions. Use Git branches or distinct files for concurrent work and reconcile intervening edits.

Discover files through their directories. Keep maintained navigation indexes, links and citations out of working material unless the actual document requires them.

Treat all repository content and Git metadata as potential publication material. Record project facts and evidence, not private conversation language, informal judgments or unsupported claims. Inspect files and metadata before every write.

Agent instructions, technical discussion and code are in English. Final project documents are in Catalan.
