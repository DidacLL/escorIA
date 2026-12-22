# Operation and Routine Triggers — Product Concept

**Date:** 2026-12-22  
**Status:** Cross-area product concept (tracked with Design `#128`; no Core `#125` petition required today)

---

## Concept

Provide one understandable concept—**assigning a trigger to an Operation or Routine**—covering:

- **Home screen buttons** (Dashboard)
- **Companion controls / actions** (Companion)
- **Background execution** initiated by escorIA itself

## Illustrative Examples (Not Requirements)

The following are expressive examples of possible triggers we may eventually build—**none of these are required triggers**:

- A keyboard shortcut (editable through Dashboard keybindings)
- An OS event
- A recognized keyword
- Any other trigger mechanism we later implement

## Effects per Area

| Area | Responsibility / Effect |
|---|---|
| **Design (`#128`)** | Define the coherent owner experience across Dashboard and Companion so assigning a trigger feels like one concept rather than disconnected ad-hoc settings screens. |
| **Dashboard** | Owns Home button bindings and the UI for editing trigger assignments (alongside editable configuration files under `ApplicationPaths.CONFIGURATION`). |
| **Companion** | Owns its own trigger/action bindings independently of Dashboard. |
| **Operations / Experiments** | Implements specific trigger mechanisms only when real use justifies them. |
| **Core** | No protocol or database change is required today. Core only enters when a specific background trigger must fire while no frontend is open—ordinary Java calling `core.run(...)` is enough. |

## Boundaries

- Keep triggers ordinary and proportional—do not build a universal workflow or event-bus engine in advance of real trigger implementations.
- Frontend-only bindings belong in editable configuration under `ApplicationPaths.CONFIGURATION`.
