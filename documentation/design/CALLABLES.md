# Callable model

## Operations, families and Routines

An **Operation** is a function that escorIA exposes for direct invocation or selection as a reference in a Routine. Every Operation implements an explicitly declared **Operation family**, including when it is the only implementation. The family defines the callable function, its inputs, and the meaning of its result through an interface or abstract class in the host language.

A **Routine** is an Operation whose execution-method body composes Operations, including other Routines. It can implement the same family as a built-in Operation and call another implementation of that family. Once installed, it can be called directly or from another Routine.

```mermaid
classDiagram
    direction LR

    class Operation {
        <<logical role>>
    }
    class Routine {
        <<logical role>>
    }
    class Choose {
        <<example interface>>
    }
    class AskForChoice {
        <<example interface>>
    }
    class BuiltInChooser
    class ChooserRoutine

    Operation <|-- Routine : specializes
    Operation <|-- BuiltInChooser
    Routine <|-- ChooserRoutine
    Choose <|.. BuiltInChooser : implements
    Choose <|.. ChooserRoutine : implements
    ChooserRoutine ..> Choose : calls another chooser
    ChooserRoutine ..> AskForChoice : calls when needed
```

The diagram shows logical roles and callable relationships. The example families come from the [proposed playground catalogue](OPERATION-FAMILY-CANDIDATES.md).

## Family contracts and interchangeability

A caller supplies the inputs defined by the family and interprets the result according to that contract. Implementations can use different techniques or compositions and return different answers. When a function completes and finds no answer, that is an ordinary outcome of the call.

A family can use native generic types. For example, `Compare<T>` can cover text or waveforms when the comparison has the same meaning across those types. At a reference typed as `Compare<Text>`, implementations are interchangeable if they provide that callable contract for text.

## Implementation selection

Multiple implementations of a family can coexist. The owner can select a specific implementation or opt into **Auto**. An explicit selection stays pinned. Auto chooses the best available implementation for the current resources. How Auto ranks available implementations is an expansion point.

A reference to an implementation that has been removed can no longer resolve. An installed implementation can encounter a temporary resource problem when it is called.

## Routine authoring and caller responsibilities

The dashboard supplies the surrounding class structure. The owner edits the execution-method body in the host language. The body can call Operation references and use ordinary host-language functions, methods, and libraries available in its scope.

The Routine author decides how to produce the family’s result. A `Choose` Routine can call another chooser and ask the owner for a choice when its own logic calls for it. The outer caller uses the same `Choose` contract throughout and decides how to use the returned outcome.
