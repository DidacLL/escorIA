# NorthStar — escorIA

## Product

escorIA is a **resident, AI-native, local-first personal assistant** for everyday computer use. Its owner governs information, configured behavior and continuity. The product combines conventional software, persistent data and modest computational contributions to provide useful assistance incrementally, including on ordinary hardware.

Interaction includes direct controls and natural conversation, as well as suggestions, questions, notifications and owner-established activities. The user experience does not depend on understanding models, prompts or scripts.

## Functional model

An `Operation` is reusable functionality. A `Routine` is an `Operation` composed recursively from other operations and routines. Independent routines can share persistent information and benefit from work performed at different times.

A resident core and separate frontend communicate through **local IPC**. The design aims to remain portable across operating systems. Information and application state exist outside model context and remain accessible to the owner. Inference supplies computational results; ordinary application logic governs their use and effects. Remote services may complement local computation without becoming essential to owner control or continuity.

## Identity and boundaries

**AI-native** means integrating useful computation into ordinary software, not putting an LLM in charge of the application. escorIA is neither a general-purpose AI agent nor a chatbot wrapper; conversation is one capability among others.

Its operations and routines do not depend on a separate agent-orchestration framework, universal workflow language or semantic-memory platform. Existing software and operating-system facilities can supply much of the required behavior. More elaborate mechanisms are justified by concrete needs rather than assumed from the term “AI”.

The AI tools collaborating on the TFG are a development aid, **not escorIA's runtime architecture**.

## TFG objective

One engineer develops and evaluates a **bounded, executable proof of concept** of useful local AI-native assistance. It combines identifiable local inference with conventional engineering and owner-controlled information or results. Evaluation compares direct local inference with an engineering-supported resolution of the same functional need, examining effectiveness, errors, latency and resource cost.

Academic work follows the actual UOC requirements and available resources. The broader product vision guides the research without making every illustrative use case a prototype obligation.
