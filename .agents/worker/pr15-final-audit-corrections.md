# PR #15 — final audit corrections

**Correction commit:** `cc9038d78e30f4738a0c2b9f5c6b353104437205` (parent `4c4b5e3`).

- F1: Remove the shared/inherited owner-input shortcut. Only the built-in owner-input Operation receives the core delivery bridge; its nested call is observed and the existing reply correlation remains intact.
- F2: Save editable Java source independently of activation. Keep compiler diagnostics, stable IDs and clear callable-definition status; one activation strategy suffices, with no mandatory hot reload, restart or previous-definition retention.
- F3: Distinguish absence/stale discovery from a live incompatible core, preserving the instance lock and owner-controlled resolution.
- Add one nonbinding integrated-use verification scenario to READINESS.

**Checks performed:** Read AGENTS, worker guidance, VERDICT, governing definitions, logical and selected technical designs. Inspected the actual correction diff against its parent, confirmed exactly the three authorized design files changed, and reconciled owner-input correlation/observation, saved-source/activation contracts and Windows startup checks across the documents. Checked removal of the inherited bridge and mandatory revision lifecycle wording. Confirmed the final correction parent and reviewed final readiness patch; the other two file blobs match the reviewed candidate.

**Outstanding:** No material specification conflict identified. Local Git was unavailable (GitHub DNS resolution failed); GitHub Git-data operations used for one correction commit. No application code or runtime tests; packaged Java 25/Windows verification remains for implementation. Plan and accepted logical/technology documents unchanged. Orchestrator retains final integration verification; engineer retains merge decision.
