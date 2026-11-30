# Callable model

## Operations, families and Routines

An **Operation** is callable functionality that escorIA exposes for direct invocation or selection as a reference in a Routine. Each Operation defines the inputs and outcomes its caller needs. An Operation can have its own callable contract without implementing an **Operation family**.

A **family** defines a shared functional contribution: the applicable inputs and the form and meaning of outcomes. Compatible Operations can satisfy the same family contract using different implementations. Matching signatures alone do not establish that two Operations provide the same contribution. Families may be expressed through host-language interfaces or abstract classes where appropriate; conformance is not mandatory for every Operation.

A **Routine** is an Operation whose execution-method body composes Operations, including other Routines. It can satisfy a family contract just as a built-in Operation can, or have its own contract. Once installed, it can be called directly or from another Routine.

```mermaid
classDiagram
    direction LR

    class Operation {
        <<logical role>>
    }
    class Routine {
        <<logical role>>
    }
    class StandaloneOperation
    class Choose {
        <<example family contract>>
    }
    class AskForChoice {
        <<example family contract>>
    }
    class BuiltInChooser
    class ChooserRoutine

    Operation <|-- Routine : specializes
    Operation <|-- StandaloneOperation
    Operation <|-- BuiltInChooser
    Routine <|-- ChooserRoutine
    Choose <|.. BuiltInChooser : conforms
    Choose <|.. ChooserRoutine : conforms
    ChooserRoutine ..> Choose : calls another chooser
    ChooserRoutine ..> AskForChoice : calls when needed
```

The diagram shows logical roles and callable relationships, not mandatory inheritance or interface declarations. The standalone Operation illustrates that family conformance is optional. The example families illustrate choosing an alternative and requesting an owner choice; the [accepted initial repertoire](INITIAL-REPERTOIRE.md) does not prescribe family boundaries.

## Family contracts and interchangeability

A caller supplies the inputs defined by a family and interprets the result according to its functional contract. Implementations, including Routines, can use different techniques or compositions and return different answers while remaining substitutable for the same contribution. When a function completes and finds no answer, that is an ordinary outcome of the call.

A family can use native generic types. For example, `Compare<T>` can cover text or waveforms when the comparison has the same meaning across those types. At a reference typed as `Compare<Text>`, implementations are interchangeable if they provide that functional contract for text.

## Implementation selection

Multiple compatible implementations can coexist. The owner can select an available implementation or express a preference and let the application choose. No automatic ranking or selection policy is prescribed here.

A reference to an implementation that has been removed can no longer resolve. An installed implementation can encounter a temporary resource problem when it is called.

## Routine authoring and caller responsibilities

Built-in Operations, new callable contracts and families are added through ordinary product development. The owner creates and edits Routines using the existing callable API. The dashboard supplies the surrounding class structure; the owner edits the Java execution-method body. The body can call Operation references and use ordinary host-language functions, methods, and libraries available in its scope. Internal helpers and standard-library functions need not be Operations. Routine inputs and results are ordinary Java values; they do not have to support conversion for direct frontend invocation. A Java-only input can be supplied by another Routine.

The Routine author decides how to produce its callable outcome, respecting a family contract when the Routine satisfies one. A `Choose` Routine can call another chooser and ask the owner for a choice when its own logic calls for it. The outer caller uses the same `Choose` contract throughout and decides how to use the returned outcome. Retained information and internal effects are not automatically part of that returned outcome.
