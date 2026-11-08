# escorIA — Spec-driven development (SDD)

**Status:** Working approach for engineer review.  
**Application scope:** [MVP.md](MVP.md).  
**Accepted references:** [NORTHSTAR.md](../NORTHSTAR.md), [PRODUCT.md](../documentation/PRODUCT.md), [ARCHITECTURE.md](../documentation/ARCHITECTURE.md).

## 1. Purpose

SDD ensures that independent AI contributors build **one coherent escorIA application**, following agreed behavior and interfaces instead of inventing their own product, architectural abstractions or unnecessary infrastructure.

The application, not an Operation catalogue or an academic demonstration, is the unit of delivery. Specifications should enable implementation and verification, not become a parallel software-management framework.

## 2. Existing definitions are the starting point

PRODUCT.md establishes the assistant's intended behavior and examples. ARCHITECTURE.md establishes the two-process system, local IPC, shared information, Operation/Routine model, interaction and computational contributions. NORTHSTAR.md states the development priorities. These references remain authoritative until the engineer accepts a change.

The working MVP identifies how those parts are combined into the first usable application. It is not yet an approved implementation requirement. The exploratory examples and PAC1 research hypotheses do not override accepted definitions or guarantee semantic reliability.

Maintain a distinction between **established design**, **proposed MVP behavior**, **accepted implementation decisions**, and **implemented/verified results**. Do not claim code exists because a description has been committed or an unrelated CI workflow passed.

## 3. Specify application behavior first

For the owner-facing assistant, specify the actual exchange: available context, what the owner requests, how the assistant responds, which established functionality it invokes when applicable, what it shows when the request cannot be resolved, and any persistent information involved.

For the dashboard, specify how the owner can inspect, edit and directly invoke **the same** functionality, including saved Routines and pertinent information. It is not a second feature implementation.

For the resident core/frontend, specify the processes' communication, ongoing state, owner-directed interactions and reconnection behavior.

For routines, specify how the owner creates, edits, persists and invokes compositions of Operations, including nested Routines and passing results between constituent invocations. Keep persistent composition separate from Operation references supplied to a particular call.

For information, specify the data actually retained and shared for the relevant behavior. Ordinary files remain ordinary files. Choose representations according to use; do not require one global schema or semantic-memory system.

For local computation, specify the bounded contribution used in the real functionality, what its implementation returns and how its limitations are observed. **Semantic correctness is evaluated, not assumed.**

These descriptions concern distinct relationships within **one application**. They do not define families of Operations, product feature silos or separate services.

## 4. Elementary functions are not a blocking specification exercise

Opening or reading a file, invoking an installed command, retrieving a stored value, choosing between available alternatives and running a short inference are examples of **simple indivisible callable functionality** already discussed in the accepted architecture.

An exposed function is an Operation, whatever technique it uses. A Routine composes Operations. Owner interactions can be requested by this functionality, but are not the same as a filesystem action or computational evaluation.

**Do not turn these elementary examples into a product backlog, mandatory inventory, separate architectural categories or a precondition for specifying the MVP.** Implement the needed elementary functions and give each an ordinary callable contract and a direct test when the corresponding application behavior is developed.

A new Operation becomes available to the dashboard, assistant and Routines using the established shared invocation mechanisms. That extensibility is what matters; the number or grouping of primitives is not a release-level success metric.

## 5. Contracts AI collaborators need

Before parallel code changes cross a shared boundary, decide the specific interface used by those changes:

| Contract | Concrete information needed |
|---|---|
| Core/frontend startup | Runtime technologies, process lifetime, initial platform and launch path |
| Local IPC | Owner request/result, core-initiated message, correlation and reconnection where applicable |
| Operation invocation | How an exposed callable function receives its arguments, returns its result and is discovered for direct use/composition |
| Routine definition/execution | Portable representation of constituent Operations, nested Routines, arguments, result use, persistence and editing |
| Retained information | The actual records or files kept by the selected application behavior, with suitable storage access |
| Owner interaction | How a running activity sends a question, choice, result or notification and receives a response |
| Assistant behavior | Which shared functionality is reached and how the result is presented; how unresolved requests and ordinary conversation behave |
| Local computation | Implementation and input/output for the useful bounded contribution actually integrated |

These are **interfaces and choices**, not proposals for eight services or subsystems. A single codebase may satisfy several contracts. The accepted architecture does not prescribe a particular language, frontend toolkit, transport or serialization.

An individual Operation contract needs its inputs, results and operation-specific unsuccessful/unavailable behavior. Do not invent universal result wrappers, retries, confidence gates, permission hierarchies or provider frameworks without a real requirement.

## 6. Implementation and verification

Implement the shared running application incrementally: core and frontend communicate; assistant and dashboard work against that core; real useful functionality becomes callable; owner-editable Routines combine it; information and activities persist appropriately; computational contributions are added where they help.

For each increment, verify:

1. **Behavior:** the owner can perform the specified real action and see the actual result in the assistant or dashboard.
2. **Integration:** the action uses shared core functionality and remains usable by other Operations or Routines where applicable.
3. **State:** relevant information and definitions remain accessible as specified, including across reconnection/restart when required.
4. **Failures:** unresolved requests, unavailable computations and operation-specific failures do not masquerade as success.
5. **Regression:** a new behavior does not break existing owner functionality.

Tests of elementary functions support these checks but cannot substitute for a running assistant. For model experiments, record actual inputs, outputs and runtime properties and evaluate semantic accuracy separately from software correctness.

## 7. Working with multiple AI sessions

An authorized implementation task states the accepted behavior or interface to deliver, the files/branch involved, and the test demonstrating success. A worker does not reopen the product design or derive new requirements from its preferred framework.

The active PR and its commits/checks are the collaboration record, following [AGENTS.md](../AGENTS.md). Workers report what changed and what was verified. An unresolved interface decision is raised only if it materially blocks that work. The engineer accepts implementation decisions and final integration.

If an agent introduces a new Operation family, treats conversational input as a Routine type, creates a separate backend for the dashboard, assumes perfect model interpretation or treats one illustrative example as the whole MVP, the work deviates from the accepted architecture and must be corrected before integration.

## 8. Remaining work and next handoff

The product and architecture are already defined; the MVP scope remains a reviewable proposal. The next engineering work is to settle the **small number of shared technology/interface choices** necessary to begin the actual two-process application, then implement and verify integrated owner-facing behavior.

This does **not** depend on defining a complete catalogue of basic operations, implementing every product example, selecting an arbitrary single-path MVP or constructing an orchestration framework. Elementary operations are introduced naturally as the running application's behavior requires them.

A worker can proceed once its behavior and relevant interfaces are accepted. Claims of implementation require source code and executable evidence, not only specification updates.
