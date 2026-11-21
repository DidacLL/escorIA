# AI-assisted development and collaboration environment

One engineer develops and maintains escorIA with help from independent AI sessions. Sessions may use different providers or tools. They share accepted decisions and evidence through the repository, so a replacement session can resume from those records. The engineer owns scope, architectural acceptance and integration. This environment supports development outside the escorIA application.

## Sources and roles

`AGENTS.md` is the entry point for the authoritative corpus and role workflows. The same repository instructions apply across providers. The optional escorIAdev plugin can assist sessions.

## Shared work and handoffs

One PR holds each approved Plan's objective, scope and acceptance. The engineer starts worker sessions with the task and supporting references. Tasks with stable shared contracts and disjoint write scopes can proceed in separate checkouts toward the same branch. The orchestrator verifies and integrates their contributions. Dependencies and overlapping work determine what needs to wait.

Commits and checks provide evidence. PR comments and issues carry handoffs, decisions and findings. Role folders under the relevant `.agents/` hold working data for that scope. Drafts and notes stay with their role and, where needed, their Plan or task. Notes accumulate evidence and proposals for later consideration. Accepted documents and Plan scope change deliberately after agreement with the engineer. The next session can recover the relevant result, open question and next action from those references. Shared handoffs use repository or GitHub links that another authorized session can access. Private conversation and provider history stay with their originating sessions.

## Verification and limits

Use checks appropriate to each contribution. The repository's `.github/workflows/latex.yml` builds affected academic PDFs with P3CTeX and TeX Live. Build checks establish compilation behaviour. Product behaviour and cross-provider collaboration claims require evidence from their respective work.

The role guides describe a configured workflow. They rely on the engineer or an authorized app to start each session. Providers use the Git and GitHub access available to them. A successful document check alone cannot establish that a multi-provider development run has worked end to end.
