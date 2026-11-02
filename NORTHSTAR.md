# NorthStar — escorIA

## Product

escorIA is an **AI-native, local-first personal assistant** for everyday computer use. It is resident, extensible, accessible to nontechnical owners and governed by its owner. It combines conventional software, persistent information and modest computational capabilities to deliver useful behavior incrementally.

The owner can invoke functionality through chat or direct controls. The assistant can also notify, ask, suggest and carry out established activities over time. **Natural conversation is one product capability**, not the organizing principle for all functionality.

## System

An `Operation` provides reusable behavior; a `Routine` is an `Operation` composed of other operations or routines. Independent routines can cooperate through shared persistent information, including results produced at different times. Data and application state remain accessible outside model context and under owner control.

The architecture has a resident core and a separate frontend communicating through **local IPC**, with portability across operating systems. Small, heterogeneous inference may assist particular operations; ordinary code governs execution and effects. Optional remote computation must not become necessary for ownership or continuity.

## Boundaries

- **Not** an LLM-controlled general agent, an agent-orchestration framework or a chatbot wrapper. The AI collaboration harness is separate from escorIA itself.
- **Not** a universal macro system, semantic memory platform or automatic workflow generator. Use existing operating-system and software facilities where sufficient.
- No mandatory central planner, vector database, workflow DSL, general-purpose LLM or always-loaded model ensemble. More sophisticated mechanisms remain possible when justified by a real feature and evidence.
- Product use cases describe possibilities, **not an approved MVP**. The technology stack, first workflow and several implementation choices remain open.

## TFG scope

One engineer is building an **executable, bounded, evaluated proof of concept**, not the entire product. Select a useful end-to-end activity with identifiable local inference, conventional software and owner-controlled results. Compare direct local inference against an engineering-supported approach to the same need, measuring useful outcomes, errors, latency and resource costs.

Use the actual UOC requirements, deadlines and available hardware (including a 4 GB GPU). Decisions must be feasible for one engineer and supported by implementation evidence. Product and architecture definitions live in `documentation/`; their stated decision status governs interpretation.
