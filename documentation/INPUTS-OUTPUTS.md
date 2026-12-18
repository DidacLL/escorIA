# Inputs and outputs

## Operation contracts

- Inputs and outputs are defined when developing an Operation.
- Use primitive wrappers, strings, arrays and other simple Java types.
- Define a class or record only when grouping values is useful.
- Use `Void` when no input or output is needed.
- Outputs are defined by the Operation, not by the computational resources it uses.
- Inputs and outputs are not necessarily intended for human consumption.

## Computation

- An input is what the caller supplies, not everything the Operation uses.
- Operations can obtain context and information internally.
- Operations can perform actions without returning a value.
- Reading the clipboard, accessing OS context, accessing files and calling library methods do not require Operations.
- Internal computation uses ordinary Java values.

## Recording

- Inputs, intermediate outputs and final outputs are recorded asynchronously.
- Recording must not delay computation.
- Execution inspection uses logs and persisted values.
- Recording does not require access to executing Operation instances from external consumers.

## Communication and presentation

- The Dashboard is one possible caller, not the source of Operation inputs.
- Operations execute independently of connected interfaces.
- JSON is used for exchanging and recording values.
- Jackson handles serialization, not the definition of functional contracts.
- Presentation belongs to the consuming application.
- No additional type system, mandatory DTO convention or schema generation mechanism is required.
