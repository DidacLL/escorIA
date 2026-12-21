# Cross-area request template

Create only for an actual dependency in .agents/stage2/requests/<requesting-area>/<short-id>.md on the requesting branch. Link it from the relevant PR or handoff. Keep it as short as the need allows; unknown fields may be stated as questions.

- Requesting area and PR; current branch/head; receiving area.
- Actual owner activity or computation and the observable unmet need.
- Existing relevant API/behaviour and why it is insufficient; files or evidence.
- Expected behaviour and an example, including input/output or effects where known.
- Timing, concurrency, lifecycle, error, compatibility, persistence and resource considerations only where relevant.
- What is unknown or potentially changes accepted product/architecture.
- A concrete verification scenario and any dependent work.

The receiving area records disposition and evidence in its branch, identifies any exact integrated revision and affected consumers, and supplies an alternative when declining where possible. See COORDINATION.md. This template is not an API specification or a grant of architectural authority.
