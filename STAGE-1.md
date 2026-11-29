# escorIA — Stage 1

## Completion

Stage 1 delivers the working, extensible baseline of the application with a sufficiently versatile initial repertoire of Operations to begin Stage 2 development and experimentation directly. Developing further built-in Operations should be straightforward: implement and register them in the application source, test, build and distribute the updated application. Owner-authored Routines are ordinary Java implementations in the same core environment. The resident core and a functional advanced dashboard run together on Windows, the first required implementation and verification platform.

From the dashboard, the owner can:

- Discover and call real built-in Operations. These include Operations using actual system functionality and Operations supplying real computational contributions, selected for their complementary experimental value.
- Create and edit a Routine by writing only the raw Java body of its overridden execute method. escorIA supplies the class and boilerplate and makes callable information accessible. Save, reopen, edit and run it directly or from another Routine; activate edits by restarting the core.
- Inspect all actual Operation inputs and outputs, including calls within Routines, along with execution measurements and effects reported by Operations.
- Start execution that continues with the dashboard closed, and use a result retained by one execution in a later execution.
- Receive and answer an interaction when the work needs one. The answer reaches the originating functionality while unrelated work can continue.

The dashboard must support this work. Visual refinement belongs to Stage 2. An LLM is optional.

## Stage 2

Design the product UI and develop the companion's behaviour and interface. Use Stage 1 Routines to explore candidate features. Run the tests and benchmarks needed to decide which behaviours to ship.
