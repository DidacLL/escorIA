# escorIA Companion

The Companion is escorIA's visible computational creature: a small, animated, single-eyed geometric desktop companion built in JavaFX 25. Dashboard is its control panel and Core its independent resident engine.

## Visual design and morphology

Implemented directly from the accepted 27 December Companion development guide (`escorIA-companion-design-study.html` on `stage2-design`):

- Three independently configurable shapes (`Circle`, `Square`, `Diamond`, `Hexagon`), sizes, and colours for **body**, **eye**, and **pupil**.
- Two crisp low-Z chromatic shadow impressions using opposing screen-space displacement (`shadowOffsetX`/`shadowOffsetY`) and automatic linear-RGB dark/light tonal decomposition (or custom owner-defined shadow colours).
- Full 31-gesture procedural motion engine (`idle`, `wake`, `shutdown`, `hover`, `click`, `double`, `press`, `drag`, `activity`, `success`, `failure`, `communicate`, `present`, `menu`, `search`, `corner`, etc.) where only the body squashes/stretches/cuts while eye and pupil keep exact geometry in front of unfolded surfaces.
- All appearance, shadow, opacity, always-on-top, and desktop position preferences persist locally in `configuration/companion.properties` without storing trigger bindings.

## Interactions and Core integration

- **Core events:** On connect, the Companion declares `companion.startup`, `companion.stop`, `companion.click`, `companion.double_click`, `companion.press_and_hold`, `companion.window_associated`, and `companion.prompt` via `CoreClient` and emits them with contextual window metadata when triggered. Core owns all trigger-to-Operation bindings; rebinding requires no Companion changes.
- **Gestures:** Single-click retracts open surfaces or emits `companion.click`; double-click emits `companion.double_click` (or opens messages when unhandled); press-and-hold emits `companion.press_and_hold`; dragging repositions the creature, and dropping onto a window corner (or with `Alt`/`Shift`) associates with that window.
- **Unfolded surfaces:** Right-click unfolds the compact creature menu (`Search / prompt`, `Messages`, context actions, `Appearance`, `Open Dashboard`, `Close Companion`). The progressive Search/Prompt box searches the creature's own actions and then discovered Core Operations/Routines, and emits `companion.prompt` for unresolved free text. Individual named event bindings are not direct search actions. The dedicated assignment mechanism for search actions remains to be established.
- **Independence:** Closing the Companion emits `companion.stop` best-effort and leaves Core and unrelated Runs active.
