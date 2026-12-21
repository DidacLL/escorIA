# Companion — Stage 2

**Outcome:** Develop the Companion as escorIA's desktop pet, with functionality provided by specific assigned Routines. Its design, interactions, assignment mechanism and possible responses remain undecided; the current character is temporary.

## Work

- Explore appearance, movement, placement and interaction with the engineer. Preserve configurable transparency and always-on-top behaviour; avoid assuming the temporary character is final.
- Design the pet and its interactions with the engineer. It is not a Dashboard for exploring Operations, providing arbitrary inputs or inspecting outputs. Remove the conflicting generic panel under #153.
- Use the application and Windows desktop to assess the experience, frontend independence, connection and interaction behaviour. Verify packaging when changed.

The Companion is independent of the Dashboard and the Core continues when the pet closes. It may use ordinary local resources directly. Coordinate real functionality and experience needs with experiments #126 and Dashboard #124. Bring a concrete shared runtime, protocol or application Database change to Core #125; continue independent design and implementation meanwhile.

Use the current code, the engineer's decisions and relevant project evidence critically. See [Stage 2 coordination](https://github.com/DidacLL/escorIA/blob/stage2/.agents/stage2/COORDINATION.md) for shared boundaries.
