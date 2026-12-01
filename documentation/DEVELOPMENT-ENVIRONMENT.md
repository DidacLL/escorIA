# AI-assisted development environment

One engineer develops escorIA with AI-assisted sessions, potentially across providers. The engineer controls product scope, consequential design decisions and final integration. Responsibilities are reusable ways of working, applied by a session or delegated specialist, not services within escorIA.

## Responsibilities

| Responsibility | Purpose |
|---|---|
| PM peer | Product orientation and decisions with the engineer. |
| Orchestrator | Own the integrated result of an authorized Plan; coordinate, verify and reconcile contributions. |
| Worker | Realize a bounded assignment using accepted designs and ordinary implementation choices. |
| Cohesion | Verify shared contracts and combined owner behaviour, beyond isolated task success. |
| Anti-Drift | Assess whether proposed or completed work serves actual needs with proportionate mechanisms. |
| Repository maintenance | Identify evidenced defects, regressions, maintainability issues and consumed working material. |
| LaTeX expert | Catalan TFG writing and P3CTeX verification. |

[AGENTS.md](../AGENTS.md) is the common entry point; the role guides in [workflows](../workflows/) are authoritative. escorIAdev exposes the seven responsibilities as discoverable OpenAI skills. Each short skill loads its corresponding repository guide at the working revision instead of copying the design or workflow into provider-specific instructions. Read relevant sources on demand and keep assignments focused on outcomes, constraints and evidence. This applies OpenAI's guidance on [progressive disclosure and concise skills](https://developers.openai.com/blog/rethinking-skills-and-prompts-for-gpt-6-astra) and [skill construction](https://developers.openai.com/plugins/build/skills).

## Coordination and verification

An approved Plan has one branch and PR containing its outcome, scope, milestones and acceptance criteria. The orchestrator may delegate bounded implementation or review within the authorized objective when supported by the host. Sequence dependent work; isolate independent concurrent writes. Where delegation is unavailable, perform appropriate work directly and distinguish self-review from an independent review. The engineer need not launch each in-scope review, but retains control of scope changes and integration.

The design recovery exposed unnecessary substitute mechanisms, universal obligations and acceptance of technically successful work without establishing its need. It also exposed loss of useful engineering detail during simplification. Cohesion and Anti-Drift address those distinct questions before or during integration, without mandatory review rounds. Reconcile material findings against the actual code, accepted specifications and evidence. The orchestrator owns the result and resolves in-scope deficiencies; the engineer decides consequential changes outside scope.

Git and GitHub provide shared revision and status evidence. Prefer focused handoffs over conversation histories; consolidate durable conclusions and remove consumed working material after completion, preserving historical evidence with immutable links. Retain the drift record as precedents, not a catalogue of automatic defects.

## Limits

The skills are instructions, not a scheduler or automatic multi-agent runtime. Delegation depends on the host's available and authorized capabilities. Repository rules remain usable without the plugin. The revised approach is intended to reduce intervention and context duplication; its effectiveness must be established through subsequent development, not inferred from publication.

Existing CI builds affected academic PDFs with P3CTeX and TeX Live. Compilation does not establish technical content or runtime correctness. Verify the actual application and collaboration behaviour against the relevant criteria.
