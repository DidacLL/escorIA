# NorthStar — Product engineering

**What:** a local-first personal assistant that can help with ordinary computer activities and grow through reusable functionality. It is not a general chatbot, a macro suite, MADRE, or this repository's multi-agent harness.

**Why useful:** small computations integrated with ordinary software and persistent information. Finding a stored definition, matching a spoken request to a known command, or generating a **one-sentence file index entry** already helps. Never require human-level comprehension or a large language model to justify a feature.

**How:** `Operation` is reusable functionality; `Routine` is an `Operation` composing others. Independent routines can contribute over time through retained data. Core execution and data remain under owner control, and basic functionality keeps working without generative inference.

**Experience:** natural short chat, direct controls, voice/shortcuts when available, system context as simple as the focused window, notifications, optional autonomous activity, and owner-accessible information and configuration.

**Guardrail:** design only what the next real feature needs. Do not add universal semantic context, central LLM orchestration, resource managers, taxonomies, microservices or complicated recovery subsystems without evidence.

Read `baseline.md` for established constraints, `../work/product.md` for feature examples, and `../work/architecture.md` for unresolved design. Technology and development harness remain undecided.
