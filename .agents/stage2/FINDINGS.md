# Stage 2 findings

When the engineer reports a flaw or request, record it as an open GitHub issue; the engineer need not choose an area.

1. Search open issues first. Add genuinely new evidence to an existing issue, or create one issue per independently actionable outcome. Preserve the engineer's decision; distinguish their report, observed behaviour and unverified assumptions. Include relevant evidence, desired outcome and a practical check. Do not invent a solution or architecture change.
2. Put the lead area in the title (for example, `[Dashboard]`) and link its current PR in the body. Add other affected PRs only when useful:
   - Product experience and design: #128.
   - Dashboard, authoring, Home, activity and comparison: #124.
   - Core runtime, shared protocol and application Database: #125.
   - Operations, Routines and computational experiments: #126.
   - Companion pet and its interactions: #123.
   - Cross-area integration: #127.
3. Work is tracked by the issue and the linked area PR; GitHub issues do not belong to a branch. An issue is a finding or requested outcome, not proof it is fixed. Area contributors check relevant open issues when planning or continuing work, link their changes, and close an issue when its outcome is verified. Record any meaningful limits.
4. If implementation actually needs a shared runtime, protocol or application Database change, describe the concrete need and evidence to Core #125; Core can accept, decline or refine it. Continue independent work. Ordinary experimentation needs no Core permission. The engineer decides consequential product or architecture changes.

Use current PRs and code to assess ownership and behaviour; plans and past documents may contain drift. If ownership is uncertain, choose the best lead and say what is uncertain rather than blocking the report. Use existing labels where helpful. Do not treat issue creation as a request to implement immediately.
