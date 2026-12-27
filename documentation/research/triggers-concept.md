# Activation of Operations and Routines

The owner can establish when assistance runs without supervising each execution. The [product interview](../STAGE-2-PRODUCT-EXPANSION.md#2-triggers-and-established-functionality) explains why one Routine may have several independent associations. The [Stage 2 landing](../../.agents/stage2/PLAN.md) tracks how this fits the application.

## Responsibility

Core owns each Trigger and its persisted association with an Operation or Routine, optional configured input and enabled state. Dashboard lets the owner inspect and change those settings through CoreClient. Enabling future activation is different from starting or stopping an individual Run.

Companion emits an event. It does not choose, store or invoke the Operation bound to it. A Dashboard Home action can likewise emit an event. A frontend can remember presentation choices or which gesture emits an event in its own preferences. Changing the bound Routine must not require changing either frontend.

A directory observation, schedule or global hotkey can activate work without either frontend open. Use the existing Core execution path. The invoked functionality decides what additional information to acquire, what to do, what to retain and how to interpret the result.

## Implementation evidence

At [207d133](https://github.com/DidacLL/escorIA/blob/207d133ff622ae6570db34c31c96393b38b97842/core/src/main/java/escoria/application/DocumentInbox.java), the inbox watches new entries and calls a fixed document extractor. This demonstrates background execution only. The shared configurable binding and frontend event path described above remain integration work at that revision.
