# escorIA — UX debt

Record deferred improvements to the owner's experience, including writing Routines in Java. These are refinements to revisit, not new requirements for the current skeleton.

## Routine authoring

- **Historical output retrieval is verbose.** A Routine currently uses `core.getDatabase().getOutput(id, String.class)` to retrieve a recorded result. Explore a shorter, natural Java expression or a small convenience wrapper without changing the underlying persistence or execution design. Defer the choice until the programming experience can be assessed with actual Routines.

- **Waiting by Run ID is verbose.** Obtain the active Run with `core.getRun(id)` and await it if present; for a newly submitted ID, absence means its computation has finished. Refine the convenience of waiting and obtaining results together with historical output access, without replacing the persistable UUID returned by invocation.
