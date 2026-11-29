# escorIA — Product

### Product

escorIA is an open-source, AI-native personal assistant for the owner's computer. It gives the owner convenient access to useful functionality, allows new behaviour to be constructed and can do work between interactions. It serves non-technical users as well as programmers experimenting with its behaviour.

**AI-native** means combining specific computational contributions with ordinary software, existing programs and retained information. A computation may compare, choose, extract, judge, classify, recognize or reformulate material; it need not solve the whole task. Earlier work and owner corrections can narrow a later problem, improve its result and reduce waiting. A complete installation can run without an LLM, including on CPU-only computers.

### Functionality

- **Operation:** ordinary callable Java functionality with inputs and an outcome appropriate to its purpose. It may read a file, use an OS facility, run a program with parameters or implement a computational technique. The engineer develops and ships built-ins as normal application code.
- **Family:** a Java interface for a common functional contribution. For example, several choosers can offer the same input and outcome using different algorithms or models. The caller uses the contract; each implementation uses the software it needs. Replace or add implementations through normal application development.
- **Routine:** an Operation whose Java implementation composes other Operations, including Routines. It uses ordinary calls, variables, branching, loops, exceptions, methods, libraries and files. Shipped and owner-authored Routines execute in the same resident application.

To create a Routine, the owner names it and chooses its Java input/result types or an existing family. The dashboard supplies the class and overridden `execute` method declaration. **The only code the owner writes is the raw method body**, for example, for an existing ChooseText family:

~~~java
return operations()
        .require("choose.alias", ChooseText.class)
        .call(input);
~~~

escorIA supplies imports, class declaration, constructor and other boilerplate. The body uses the ordinary Java functionality visible to the equivalent shipped implementation, in the same core environment and with the owner's OS permissions. Java compilation and class loading make the saved body callable. There is no separate code-authoring language, dependency declaration, sandbox or permission model for Routines. The owner can save, reopen, edit and run the code, including calling it from another Routine.

### Everyday assistance

- **Direct use:** choose an action or Routine through a control, shortcut, menu, voice or text. Where relevant, supply the current selection, file or other available context. The owner does not need to understand its composition or computational technique.
- **Outcome:** the action can take effect on the computer, return information, present a suggestion or choice, or ask a question. Conversational expression is distinct from interpreting an executable request.
- **Independent work:** the core continues work while its visible interface is closed. Established behaviour runs without routine supervision; ask the owner when the task genuinely needs input. The answer returns to the requesting functionality while unrelated work continues.
- **Retained information:** a Routine or Operation can save data to an ordinary file and use it in another execution. Associations, preferences, earlier results and corrections can improve subsequent work. The owner can see and edit information being reused.

### Control and experimentation

The **companion** presents selected everyday functionality and its outcomes. The **dashboard** lets the owner discover, invoke and inspect Operations, edit and run Routines, change relevant settings, and examine actual inputs, outputs, reported effects and measurements, including nested calls. It supports experimentation and comparison of techniques. A Routine created in the dashboard may be used in another Routine or exposed by the companion.

The owner controls the functionality, information and computing resources. Different implementations can coexist, and the owner can select one or express a preference. The actual result remains inspectable even when a computation is imperfect. Installed implementations and usable resources determine availability on a particular computer.

[Architecture](ARCHITECTURE.md) defines the application relationships. [Stage 1](../STAGE-1.md) defines the current delivery; companion behaviour and expressive visual refinement belong to Stage 2.
