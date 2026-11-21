# NorthStar — escorIA

## Mission

Build escorIA into a practical, owner-controlled personal assistant that makes everyday computer use easier through reusable functionality, persistent information and accessible interaction.

The product direction and its technical foundations have already been investigated. The priority is to **turn those ideas into working software**, not continually revisit their justification.

The product and architectural definitions are maintained in `documentation/`. This NorthStar guides decisions; it does not replace those definitions.

## Decision compass

**Product value**

- Does this deliver a useful escorIA capability or directly enable one?
- Does it improve the owner's experience rather than merely demonstrate a technology?
- Can it provide value incrementally, without requiring the entire product to exist first?

**Owner sovereignty**

- Owners have different technical abilities, make mistakes, experiment and organize information unpredictably. This is normal product usage, not adversarial behavior.
- The owner must understand what the assistant can see, access and do.
- **Everything the assistant can perform autonomously must also be accessible, inspectable and manageable by the owner through the UI.** Human and automated interaction should use the same underlying functionality.
- Keep safeguards proportional to actual consequences. Avoid unnecessary permission systems, confirmations and restrictions.

**AI and computation**

- **LLMs will eventually be wrong.** Treat incorrect interpretations, hallucinations and failures as expected operating conditions, not exceptional events. Design useful behavior around this uncertainty rather than assuming models will become sufficiently reliable.
- Never make correctness depend on an LLM fully understanding the user's intentions, maintaining perfect context or consistently producing valid results.
- AI-native does not imply an LLM-centered architecture, agent orchestration or generative reasoning for every operation.
- Combine modest computation with ordinary software capabilities. Choose techniques for the contribution they provide, not their apparent sophistication.
- Treat ordinary hardware and limited inference resources as practical design conditions. Avoid assuming expensive models, large context windows, continuous inference or substantial infrastructure.

**Engineering**

- One engineer develops and maintains escorIA, with AI assistance. Derive solutions from escorIA's requirements, not from conventional design patterns. Familiarity alone does not justify a design choice.
- **Favor simple, understandable interfaces and operations.** They should be usable by the owner and understandable to computational components even when a task is only partially specified.
- Build what the functionality requires. Reuse suitable existing facilities without inheriting assumptions that conflict with the product.
- Preserve established decisions and separate them from proposals. Additional complexity requires a concrete benefit.

**TFG delivery**

- The TFG implements a bounded part of escorIA; it does not define the limits of the product.
- Prioritize working functionality within the available time, resources and UOC requirements.
- Testing and evaluation establish the behavior and limitations of the implementation. They are not a reason to reopen completed research or expand the project into a general computational study.
- Academic documentation follows the actual assignment and supports the implemented work.

## Guiding criterion

**Does this decision make escorIA more useful, achievable and sustainable for its owner and its single developer?**

If not, reconsider its necessity.
