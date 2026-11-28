# escorIA — Uncommitted ideas

**Status:** Informal ideas for possible experiments. This file is **not** a product definition, MVP backlog, SDD input, architectural decision or authorization to implement any item.

Keep entries short and faithful to what was proposed. An idea becomes an engineering requirement or worker assignment only after the engineer explicitly selects and evaluates it against `documentation/PRODUCT.md`, `documentation/ARCHITECTURE.md` and the current release scope. Do not automatically include these entries in Plans.

## Companion quick affect reaction — proposed 2026-11-15

**Idea:** Explore a lightweight `mood detector` Operation that could supply a coarse emotional/affective value for the companion's quick visual reaction. The proposed expressive palette is `":)"`, `":("`, `":|"`, `":$"`, `":O"`. These are visual examples, **not** an accepted set of labels or a mandatory output format.

**Possible value:** The companion could react promptly without generating a full conversational response. The contribution might come from bounded interpretation of relevant input, an ordinary rule, or a signal already produced by the originating Operation. The need for a separate detector is unproven; displaying an explicit expression chosen by the originating functionality is an alternative.

**To investigate if selected:** Decide whether the value describes the *owner's apparent mood*, the *content's tone*, or the *companion's intended expression* (these are different questions). Identify the legitimate input and expected output, how ambiguity/neutrality is handled, whether prediction quality is useful, and whether latency or scarce model resources make the feature worthwhile. Keep the owner in control and avoid treating an inferred emotion as a fact about a person.

**Decision:** Not selected for implementation. Does not change the existing interaction contracts or require an emotion-classification capability, loaded model or UI control.

---
