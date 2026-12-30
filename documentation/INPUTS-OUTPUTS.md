# Inputs and outputs

## Operation contracts

- Inputs and outputs are concrete Java classes (`Class<?>`), defined when developing an Operation or Family.
- Use primitive wrappers, `String`, arrays (such as `String[]`), `Void`, or a plain 1-line `record` when grouping values.
- Do not use parameterized types (such as `List<String>` or `Map<K, V>`) directly as `I` or `O`; wrap them in a `record` or use an array. Keeping top-level contracts concrete removes `JavaType`, `TypeReference` and custom reflection machinery across the entire application.
- Outputs are defined by the Operation, not by the computational resources it uses.
- Inputs and outputs are not necessarily intended for human consumption.

## Computation

- An input is what the caller supplies, not everything the Operation uses.
- Operations can obtain context and information internally and perform actions without returning a value.
- Reading the clipboard, accessing OS context, accessing files and calling library methods do not require Operations.
- Internal composition and execution use ordinary Java values in memory — never JSON on computational threads.

## Recording

- Inputs, intermediate outputs and final outputs are owned by `Run` and recorded asynchronously by a background writer thread.
- Recording and JSON serialization must never delay computation.
- Transparency uses ordinary log files and persisted values in SQLite.

## Communication and presentation

- The Dashboard is one possible caller, not the source of Operation inputs.
- Operations execute independently of connected interfaces.
- JSON is used only at the local `AF_UNIX` protocol boundary and for SQLite persistence.
- Presentation belongs to the consuming application.
- No `Input<T>`/`Output<T>` wrapper hierarchy, custom serialization system or schema generation framework is required.
