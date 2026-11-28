# escorIA — Stage 1

## Completion

Stage 1 delivers the working, extensible baseline of the application with a sufficiently versatile initial repertoire of Operations to begin Stage 2 development and experimentation directly. Adding further Operations should be straightforward, using the common callable contracts and appropriate modular implementations. The resident core and a functional dashboard, escorIA's complete GUI, run together on Windows, the first required implementation and verification platform.

From the dashboard, the owner can:

- Access preferred functionality and useful application information from a welcome view, discover all available functionality, consult ongoing and recent activity, results and problems, and respond to pending interactions.
- Manage application settings, implementation configurations and preferences, and access and edit retained information according to its nature and purpose.
- Discover and call real built-in Operations. These include Operations using actual system functionality and Operations supplying real computational contributions, selected for their complementary experimental value.
- Write Java execution-method bodies in a simple text editor, using accessible information about available Operations; save, reopen and edit the code. Run the saved Routine directly and from another Routine. Run the edited definition after any required reload or restart.
- Inspect all actual Operation inputs and outputs, including calls within Routines, along with execution measurements and effects reported by Operations.
- Start execution that continues with the dashboard closed, and use a result retained by one execution in a later execution.
- Receive and answer an interaction when the work needs one. The answer reaches the originating functionality while unrelated work can continue.
- Use a Playground to experiment with functionality, compare executions and examine results in straightforward visual or structured representations, reusing ordinary invocation and inspection capabilities.

The dashboard must be understandable and convenient without requiring visual refinement. Throughout development, maintain clean, modular code with replaceable and extensible components, including the frontend, so refinement and new functionality can follow actual use. Visual refinement belongs to Stage 2. An LLM is optional.

## Stage 2

Refine the product UI and develop the companion's behaviour and distinctive interface. Use Stage 1 Routines to explore candidate features. Run the tests and benchmarks needed to decide which behaviours to ship.
