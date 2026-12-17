# escorIA — UX debt

Record deferred improvements to the owner's experience, including writing Routines in Java. These are refinements to revisit, not new requirements for the current skeleton.

## Routine authoring

- **Historical output retrieval is verbose.** A Routine currently uses `core.getDatabase().getOutput(id, String.class)` to retrieve a recorded result. Explore a shorter, natural Java expression or a small convenience wrapper without changing the underlying persistence or execution design. Defer the choice until the programming experience can be assessed with actual Routines.
