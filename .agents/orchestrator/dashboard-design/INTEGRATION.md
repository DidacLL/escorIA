# Dashboard Plan #51 — integration notes

Working note for coordination; not part of the Plan text. Integrated specification: `documentation/design/DASHBOARD.md`. Worker contributions (unchanged at `8544718`): `.agents/worker/dashboard-design/` — `OWNER-EXPERIENCE.md` (#52), `INVOCATION-AND-EXPERIMENTATION.md` (#53), `CONFIGURATION.md` (#55).

## Synthesis decisions

- **One application across everyday assistance, configuration and experimentation:** Home and Activity present preferred actions, name/context lookup, relevant status, inline `owner.ask` replies, ongoing background work and honest outcomes without exposing technical internals by default; Playground reuses the same invocation and inspection components while foregrounding implementation choice, Form / Raw JSON input, nested call trees and run comparison.
- **Unified callable and direct-input handling:** built-in Operations and installed Routines share one `Operation` model; direct-invocation forms follow explicit contract mappings (`PresentationCatalog`) and Raw JSON fallback rather than Java runtime class reflection, and multi-step transformations live in Routines rather than manual GUI chaining.
- **Simple configuration and raw-text Routine editing:** retained files stay ordinary files opened/previewed by path; Routine authoring sits in Configuration as a plain JavaFX `TextArea` around `execute(...)` with callable API reference lookup, immediate `jdk.compiler` diagnostics on save, and warned core restart to apply saved Routines and startup-loaded settings together.
- **Clean Plan scope:** `documentation/design/DASHBOARD.md` and Plan-scoped `.agents/*/dashboard-design/` files are the only additions against `main`; the five narrow wire details surfaced by `#52`, `#53` and `#55` are recorded in §7.2 for Stage 1 SDD reconciliation.
