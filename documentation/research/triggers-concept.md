# Activation of Operations and Routines

The owner can establish when assistance runs without supervising each execution. The [product interview](../STAGE-2-PRODUCT-EXPANSION.md#2-triggers-and-established-functionality) explains why one Routine may have several independent associations. The [Stage 2 landing](../../.agents/stage2/PLAN.md) tracks how this fits the application.

## Responsibility

Core owns each Trigger and its persisted association with an Operation or Routine, optional configured input and enabled state. Dashboard lets the owner inspect and change those settings through CoreClient. Enabling future activation is different from starting or stopping an individual Run.

For a configured event, Companion emits the event and Core resolves and invokes the bound Operation; a frontend does not maintain a second copy of that binding. A Dashboard Home action can likewise emit an event. A frontend can remember presentation choices or which gesture emits an event in its own preferences. Changing the bound Routine must not require changing either frontend. This describes the configurable trigger path, not a restriction on ordinary direct invocation, known Companion Routines or reactions to computational results. See the [Companion interaction direction](../PRODUCT-MAP.md#companion).

A directory observation, schedule or global hotkey can activate work without either frontend open. Use the existing Core execution path. The invoked functionality decides what additional information to acquire, what to do, what to retain and how to interpret the result.

## Implementation evidence

At [207d133](https://github.com/DidacLL/escorIA/blob/207d133ff622ae6570db34c31c96393b38b97842/core/src/main/java/escoria/application/DocumentInbox.java), the inbox watches new entries and calls a fixed document extractor. This demonstrates background execution only. The shared configurable binding and event path were subsequently integrated in [#198](https://github.com/DidacLL/escorIA/pull/198). At that revision, directory and named-event Triggers are implemented; other source types and the integrated owner experience require their own evidence.
