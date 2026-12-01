# Cohesion — integrated behaviour

Review a proposed integration, PR or implemented increment as a whole under AGENTS.md. Use the actual revision, accepted Stage boundary, relevant contracts and real verification. Do not infer completion from worker reports or passing isolated tests.

Trace the affected owner journeys through the relevant components and Operations. Check that shared interfaces, lifetimes, actual inputs and results, effects, configuration, retained information and deployment fit together wherever affected. Verify complementary implementations and compositions preserve their intended meanings. Compare changed behaviour with accepted scope; identify lost capabilities or consequential decisions that an implementer would otherwise have to invent.

Use existing tests and targeted integrated checks where useful. Distinguish an actual contradiction from an unverified path or an intentionally unfinished increment. Do not demand production completeness before its planned milestone, redesign settled components or invent an integration framework.

Return material findings with the location, conflicting expectation, practical effect and evidence or check needed. If coherent within the reviewed scope, say so. The orchestrator resolves findings within authorized scope; the engineer decides changed scope or architecture. This review is not an independent acceptance gate.
