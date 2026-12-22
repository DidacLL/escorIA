# Operation and Routine Triggers — Product Concept

**Date:** 2026-12-22  
**Status:** Concept noted for future Stage 2 scoping (no implementation or Core petition yet)

---

## Concept

Operations and Routines can currently be invoked directly (Playground, Companion, or from another Routine via `core.run(...)`). What is not yet modeled or exposed in the UI is **assigning triggers** so the owner can attach an Operation or Routine to:

- A **Home screen button** (Dashboard)
- A **Companion** control / action
- **Background execution** initiated by escorIA itself

## Illustrative Examples (Not Requirements)

The following are expressive examples of possible triggers we may eventually build—**none of these are required triggers**:

- A keyboard shortcut (editable through Dashboard keybindings)
- An OS event
- A recognized keyword
- Any other trigger mechanism we later implement

## Boundaries

- Keep triggers ordinary and proportional—do not design a universal workflow/event-bus engine in advance of real trigger implementations.
- Remember the existing architectural boundary: Core runs independently of Dashboard and Companion; Dashboard-only or Companion-only bindings (such as Home buttons or frontend shortcuts) belong in frontend-editable configuration under `ApplicationPaths.CONFIGURATION`. Background triggers initiated when no frontend is open belong in Core when real use justifies them.
