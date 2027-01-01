# escorIA — Product map

## Operations and Routines

An Operation is an object with an execution method that receives an input and returns an output. It can also produce intermediate outputs and perform actions independently of its outputs.

A Routine is an Operation composed of other Operations. As an Operation, a Routine can also be used within other Routines.

Operation families are Java interfaces for common functionality. Alternative implementations are distinct Operation classes that can be used interchangeably under the same functional contract.

Families can offer different strategies for selecting their implementations. The owner can choose a particular implementation directly or use a selection strategy when composing functionality.

Operations are ordinary Java objects. Their implementations run other Operations through the Core and can use Java libraries, the Developer Toolkit and the resources of the computer directly.

The application is independent of which Operations and families exist.

## Core

The Core runs independently of the application's interfaces. Opening the installed escorIA starts Core when needed and opens Dashboard. On supported desktops, minimizing or closing Dashboard hides it in the notification area; reopening escorIA or using its tray icon restores the same Dashboard. The tray can also open Companion or explicitly exit escorIA. The owner can start and stop Core independently of opening and closing the interfaces.

At startup, it discovers available Operation classes. Instances are created as needed.

The Core executes Operations regardless of their origin, including those invoked by Routines. Each execution is a Run. A common execution endpoint gives local consumers access to the functionality. Inputs and outputs are ordinary Java values. Starting an Operation immediately returns its Run in memory (or Run ID over the local protocol). Callers can obtain execution information and available outputs during execution and by ID across sessions. A caller may wait for the execution to finish when needed.

Runs can execute concurrently, independently of recording or unrelated work. Closing an interface does not interrupt them. Routines can opt into continuation through explicit checkpoints. At startup the Core checks for interrupted Runs with a recorded checkpoint and wakes those supporting continuation under their original IDs. Interrupted Runs without a checkpoint are not restarted. The executing Routine continues from its saved checkpoint with its retained values.

Running Operations and Routines can send notifications or ask the owner a question through the Core (`notifyOwner` / `askOwner`); any connected UI (Dashboard, Companion) can display pending notifications and submit replies while unrelated executions continue normally.

Operations can record their execution through ordinary logs, which the Dashboard can display.

Operations can read and write information. Results and information obtained by one execution can be used by other executions, including executions performed in another session.

Every Run is recorded, including its input, intermediate and final outputs and execution information, independently of continuation. Application data is stored in SQLite. Run information remains accessible through the Core by ID across sessions, independently of the original Operation instance and thread. Ordinary local files remain in their normal locations. Run information, logs and information retained by functionality serve distinct purposes. Retained information can be edited and reused independently of the executions that produced it.

## Dashboard

The Dashboard is the control panel for the owner's assistant: direct access to functionality, configuration, activity and experimentation, including authoring and configuration of the behaviour they will experience through the Companion.

### Home

Home is the welcome and overview surface of escorIA. It presents application state, relevant recent activity, convenient shortcuts and direct functionality triggers.

Information and functionality contributed by Routines can also be presented here as escorIA develops.

### Activity

Activity is a log console extended with Run information. The owner can observe running work and inspect recorded execution information, including inputs, available outputs, execution times and exceptions.

### Configuration

The owner can consult and modify application configuration, Operation parameters, defaults, prompts and retained information. Configuration belongs to the functionality that uses it, including implementation preferences where that functionality provides them.

The owner can assign Operations, including Routines, to the available triggers (for example OS events, escorIA startup and Companion interactions), configure their inputs, and activate or deactivate assignments independently of individual Runs. Multiple assignments can invoke the same functionality.

MCP is an optional LLM-facing development entry point for setup, configuration, Routine design and preparing computational experiments. The current CLI and MCP implementations provide a development foundation for continuing this work.

The owner can create, open, modify and save Routine code. A simple form supplies the class information and a text editor accepts the raw Java body of `execute`, without restrictions on the code. The editor provides access to available Operations, family contracts and Developer Toolkit documentation.

The Core saves the code, generates the class and compiles it on request. Successfully compiled classes become available at the next Core start. The source remains editable if compilation fails; the Dashboard displays compiler diagnostics.

### Playground

The owner can discover available Operations, including Routines and alternative implementations of families, consult their documentation, select implementations, provide inputs, execute them and examine their outputs. Inputs and outputs are presented according to their actual types and structures.

The owner can experiment with different inputs, configurations, implementations and compositions, comparing their results and computational costs. Where families offer selection strategies, their behaviour can also be compared through experiments.

The owner can consult previous Runs and their outputs for experimentation.

Experimentation is also a recreational use of escorIA.

### Local access and communication

The Dashboard communicates with the Core to execute Operations, access application data, consult Run information and interact with running executions. The Dashboard and Core can access ordinary local files directly.

## Companion

The Companion is the owner's visible escorIA: a small geometric desktop creature, not an interface containing a miniature Dashboard. Its functionality exploits escorIA's computations, retained information and ordinary computer facilities. It has its own behaviour, can initiate activities, and interacts while the owner works elsewhere.

### Interactions and activation

The owner can configure Operations (including Routines) against the Companion's available events, just like triggers from other sources. The agreed interaction direction is:

| Interaction | Behaviour |
|---|---|
| Companion startup / stop | Events for assigned functionality, distinct from Core lifecycle. |
| Click / double-click | Independently assignable interactions. Modified clicks (Ctrl, Alt, etc.) are possible extensions, not required now. |
| Right-click | Compact interaction menu: open Dashboard for configuration, open search/prompt box and offer context-related actions. |
| Drag onto a window | Establish or change the window association used by relevant functionality; the change can also emit an event. |
| Press and hold | Assignable interaction, e.g. for a push-to-talk Routine. The speech technique is not prescribed. |

The window association is a contextual reference available to functionality using it, not a universal input every Operation must receive. Dragging for ordinary positioning and window association should coexist. Context-related actions in the menu can exploit relevant computations rather than being a static Operation catalogue.

### Search/prompt box

Open a small free-text box from the contextual menu and/or a hotkey. It serves both as a searcher and as an open-ended prompt. The owner assigns useful Routines through named search-action Trigger bindings in Dashboard; e.g. typing `anon...` can suggest the assigned anonymization action. Search offers those enabled assignments and menu options. Selecting an assignment activates its configured Trigger through Core. Free text can be submitted through the prompt event. It may be an emotional interaction, a question or another unknown option; an appropriate emotional-reaction Operation or local LLM inference can be used when useful and available. Other useful computational responses are not excluded.

This is progressive search and interpretation, not a compulsory LLM call or a chat panel. The techniques, matching criteria, precise interactions and fallback behaviour remain design/experimental questions.

### Expression and ongoing behaviour

The geometric single-eyed creature is parameterized so morphology can be customized independently of temporary expressions. Its movement and animation are part of its behaviour, including the neutral/resting, attentive, sceptical, activity and presentation states explored in the HTML studies. It opens its own geometry to form brief information or readable text surfaces, including unobtrusive framing, then retracts. Configurable transparency, position and always-on-top behaviour coexist with legible information.

The Companion can react deterministically, react to relevant observable OS/computer circumstances, or exploit its own known Routines, including ongoing computational activities. An emotional enum returned by a computation can be expressed as an emoji, a geometric expression or an animation; the rendering need not define the computational meaning. Notifications and questions remain useful, but are not the creature's definition. Not every movement or ordinary interaction requires an Operation, and not every computational interaction requires language generation.

The Companion and Dashboard are independent applications. Core does not understand Companion-specific meanings; closing the Companion leaves unrelated Runs and Core itself running. The agreed interaction direction does not prescribe a new protocol, universal expression vocabulary, fixed set of Routines or release checklist.

## Developer Toolkit

The escorIA Developer Toolkit is a collection of reusable Java classes and methods available to Operations and Routine authors.

Its use is optional. Ordinary Java, existing libraries and OS facilities remain directly available.

The Routine editor provides access to its documentation.

## Development

Developers can add Operations, families and implementations through ordinary Java development without modifying unrelated application components.

The owner can also develop Routines through the Dashboard, with external AI assistance for writing, inspecting and refining them if desired. Shipped Operations do not integrate third-party AI services. The author's choice of assistance does not introduce a runtime dependency. A modified application with newly implemented Operations is a separate owner development activity.

The particular functionality available in an installation depends on its Operations, Routines and computational resources. None determines the architecture of escorIA.
