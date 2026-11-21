# AI-assisted development and collaboration environment

One engineer develops and maintains escorIA with help from independent AI sessions. Sessions may use different providers or tools. They share accepted decisions and evidence through the repository, so a replacement session can resume from those records. The engineer owns scope, architectural acceptance and integration. This environment supports development outside the escorIA application.

## Sources and roles

[AGENTS.md](../AGENTS.md) routes collaborators to the authoritative corpus and the workflow relevant to the task. [NORTHSTAR.md](../NORTHSTAR.md) provides durable context. Archived specifications document earlier work. The optional escorIAdev plugin can assist sessions. The repository's definitions and procedures apply across providers.

| Role | Responsibility |
|---|---|
| [PM peer](../.agents/pm-peer/WORKFLOW.md) | Discuss progress, priorities, decisions and maintenance findings with the engineer. Prepare prompts to start work when useful. |
| [Orchestrator](../.agents/orchestrator/WORKFLOW.md) | Turn an approved Plan into bounded assignments, verify work and integrate it for review. |
| [Worker](../.agents/worker/WORKFLOW.md) | Deliver one bounded assignment and return evidence. |
| [Repository maintenance](../.agents/maintenance/WORKFLOW.md) | Review a defined change range against the authoritative corpus and file evidenced issues. |

## Shared work and handoffs

One PR holds each approved Plan's objective, scope and acceptance. The engineer starts worker sessions with the task and supporting references. Tasks with stable shared contracts and disjoint write scopes can proceed in separate checkouts toward the same branch. The orchestrator verifies and integrates their contributions. Dependencies and overlapping work determine what needs to wait.

Commits and checks provide evidence. PR comments and issues carry handoffs, decisions and findings. Role folders under `.agents/` hold working material that needs to survive a session, scoped to its Plan or task. The next session can recover the relevant result, open question and next action from those references. Shared handoffs use repository or GitHub links that another authorized session can access. Private conversation and provider history stay with their originating sessions.

## Verification and limits

Use checks appropriate to each contribution. The repository's [CI workflow](../.github/workflows/latex.yml) builds affected academic PDFs with P3CTeX and TeX Live. Build checks establish compilation behaviour. Product behaviour and cross-provider collaboration claims require evidence from their respective work.

The role guides describe a configured workflow. They rely on the engineer or an authorized app to start each session. Providers use the Git and GitHub access available to them. A successful document check alone cannot establish that a multi-provider development run has worked end to end.
