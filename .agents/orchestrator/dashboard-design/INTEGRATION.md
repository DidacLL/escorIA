# Dashboard Plan #51 — integration notes

Working note for coordination; not part of the Plan text. Integrated frontend design: `documentation/design/DASHBOARD.md`. Worker contributions (unchanged at `8544718`): `.agents/worker/dashboard-design/` — `OWNER-EXPERIENCE.md` (#52), `INVOCATION-AND-EXPERIMENTATION.md` (#53), `CONFIGURATION.md` (#55). Independent review: `.agents/maintenance/dashboard-design/REVIEW.md` (#54, `1d2aa13`).

## Foundation and repository boundary

- **Strict repository boundary:** only `documentation/design/DASHBOARD.md` and Plan-scoped files under `.agents/` differ from `main`; `APPLICATION-TECHNICAL.md`, `CALLABLES-TECHNICAL.md` and all other repository specifications remain untouched. Five narrow wire-level details implied by the accepted contracts are bounded in `DASHBOARD.md` §7.2 for Stage 1 SDD / implementation.
- **Grounded in the accepted model (`InformeDissenyEscorIA.tex`, `PRODUCT.md`, `CALLABLES.md`, `APPLICATION.md`):**
  - Operations are not treated as low-level primitives versus Routines: a Routine is itself an Operation, and either can provide directly useful everyday actions or participate in compositions.
  - The GUI is organized around using, understanding, configuring and experimenting with escorIA (Home, Activity, Configuration, Playground), independent of which techniques happen to be in the initial repertoire.
  - Each Operation's declared contract determines its inputs and outcomes (direct effect, returned information, choice/proposal, or inline `owner.ask` prompt when needed), with no invented shadow Operations, media-bucket launchers or separate chat/question inbox panes.
  - Playground comparisons cover all three architectural evaluation axes: **technique substitution** (compatible family implementations), **Routine composition**, and **prepared vs on-demand work** (keeping preparation duration and interaction wait time distinct).

## Review `#54` resolutions preserved

- **F1 (retained call/value reachability):** bounded call-tree paging and single-call detail fetch on selection (§§5.2, 7.2).
- **F2 (JavaFX `TextInputControl` CR/control-character fidelity):** authoritative `String` models, `paste()` interception into lossless JSON-escaped mode, and UTF-16 offset mapping onto `CRLF`-mapped / Control-Picture display or escaped views (§5.1; verified by `DashboardProofs.java` checks `A`–`E`, 28/28 passing).
- **F3 (configured applications `name`, chooser `lead <= score span`, retained/stopword files):** faithful `computer-applications.json` `id` + independent `name`, ranked chooser `lead` upper bound, and ordinary path-based retained-file access (§§4.1, 4.2).
- **F4 (`null` vs optional, Raw JSON mode, `Path`-input standalone Routines):** general contract-driven Java-type mapper (`Path`, `String`, `NoInput`, `BigDecimal`, `Optional` `null` toggles, `SortedList` tables, public `record`s) + `documents.text` conditional `Charset` + **Form \| Raw JSON** toggle (§5.1, §7.2).
