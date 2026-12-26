# Operation and Routine Triggers — Product Concept

**Date:** 2026-12-22  
**Status:** Early cross-area concept. The [accepted product expansion interview §2 and §11](../STAGE-2-PRODUCT-EXPANSION.md#2-triggers-and-established-functionality) clarifies the current direction; see #156/#182 and #171/#177 for active work. Specific shared needs remain to be established against actual triggers.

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
| **Dashboard** | Owns Home button bindings and the UI for editing trigger assignments (alongside editable configuration files under `ApplicationPaths.CONFIGURATION`). |
| **Companion** | Owns its own trigger/action bindings independently of Dashboard. |
| **Background activation (#182)** | Implements concrete application/background trigger functionality independently of computational experimentation; coordinate actual assignments with Dashboard #177. |
| **Core** | The existing background trigger #169 demonstrates ordinary Java calling `core.run(...)` without frontends. Do not assume a shared protocol or database change; investigate a concrete need if it arises. |

## Boundaries

- Keep triggers ordinary and proportional—do not build a universal workflow or event-bus engine in advance of real trigger implementations.
- Frontend-only bindings belong in editable configuration under `ApplicationPaths.CONFIGURATION`.
