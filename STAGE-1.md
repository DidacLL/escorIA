# escorIA — Stage 1

## Completion

Stage 1 delivers the working, extensible baseline of the application with a sufficiently versatile initial repertoire of Operations to begin Stage 2 development and experimentation directly. Adding built-in Operations through ordinary product development should be straightforward, using the common callable contracts and appropriate modular implementations. The resident core and a functional advanced dashboard run together on Windows, the first required implementation and verification platform.

From the dashboard, the owner can:

- Discover and call real built-in Operations. These expose selected useful capabilities and complementary computational contributions. Ordinary Java and OS functionality is directly available to Routines and built-ins; there is no compulsory catalogue of wrappers.
- Create, save, reopen and edit Routines by writing the Java execution-method body in a simple text editor, with accessible callable information. Run installed Routines directly and from other Routines. Run an edited definition after any required reload or restart.
- Inspect all actual Operation inputs and outputs, including calls within Routines, along with execution measurements and effects reported by Operations.
- Start execution that continues with the dashboard closed, and use a result retained by one execution in a later execution.
- Receive and answer an interaction when the work needs one. The answer reaches the originating functionality while unrelated work can continue.

The dashboard must support this work. Visual refinement belongs to Stage 2. An LLM is optional.

## Stage 2

Design the product UI and develop the companion's behaviour and interface. Use Stage 1 Routines to explore candidate features. Run the tests and benchmarks needed to decide which behaviours to ship.
