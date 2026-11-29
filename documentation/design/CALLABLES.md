# Callable model

## Operations, families and Routines

[Product — Functionality](../PRODUCT.md#functionality) defines Operation, family and Routine. These relationships are implemented by the ordinary Java classes and interfaces in [CALLABLES-TECHNICAL.md](CALLABLES-TECHNICAL.md). Standalone Operations have their own input and outcome types; a family is optional.

A **family** defines a shared functional contribution: the applicable inputs and the form and meaning of outcomes. Compatible Operations can satisfy the same family contract using different implementations. Matching signatures alone do not establish that two Operations provide the same contribution. A family is expressed by a Java interface.

A Routine uses the same callable relationship as a built-in. It may implement an existing family or have standalone Java input and result types. The owner edits only the overridden execute method body; the application generates the class and loads it. Built-ins and new public family/type declarations are normal product source.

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

The diagram shows logical relationships. The actual Java inheritance and selected family interfaces are in the [technical callable design](CALLABLES-TECHNICAL.md) and [Operation specifications](operations/README.md).

## Family contracts and interchangeability

A caller supplies the inputs defined by a family and interprets the result according to its functional contract. Implementations, including Routines, can use different techniques or compositions and return different answers while remaining substitutable for the same contribution. When a function completes and finds no answer, that is an ordinary outcome of the call.

Ordinary Java generics can express shared types; the current repertoire uses the concrete family interfaces defined in its specifications.

## Implementation selection

Multiple compatible implementations can coexist. The owner can select an available implementation or express a preference and let the application choose. The [shared resolver](CALLABLES-TECHNICAL.md#registration-references-and-selection) defines the concrete selection behaviour for Stage 1.

A reference to an implementation that has been removed can no longer resolve. An installed implementation can encounter a temporary resource problem when it is called.

## Routine authoring and caller responsibilities

A Routine body uses ordinary Java statements, calls and libraries in the core's Java environment. The editor accepts only those statements; the generated class, compilation and loading are internal implementation mechanics. Helpers and standard-library calls remain ordinary Java code.

The Routine author decides how to produce its callable outcome, respecting a family contract when the Routine satisfies one. A `Choose` Routine can call another chooser and ask the owner for a choice when its own logic calls for it. The outer caller uses the same `Choose` contract throughout and decides how to use the returned outcome. Retained information and internal effects are not automatically part of that returned outcome.
