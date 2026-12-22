# escorIA — Product map

## Operations and Routines

An Operation is an object with an execution method that receives an input and returns an output. It can also produce intermediate outputs and perform actions independently of its outputs.

A Routine is an Operation composed of other Operations. As an Operation, a Routine can also be used within other Routines.

Operation families are Java interfaces for common functionality. Alternative implementations are distinct Operation classes that can be used interchangeably under the same functional contract.

Families can offer different strategies for selecting their implementations. The owner can choose a particular implementation directly or use a selection strategy when composing functionality.

Operations are ordinary Java objects. Their implementations run other Operations through the Core and can use Java libraries, the Developer Toolkit and the resources of the computer directly.

The application is independent of which Operations and families exist.

## Core

The Core runs independently of the application's interfaces. The owner can start and stop it independently of opening and closing the interfaces.

At startup, it discovers available Operation classes. Instances are created as needed.

The Core executes Operations regardless of their origin, including those invoked by Routines. Each execution is a Run. A common execution endpoint gives local consumers access to the functionality. Inputs and outputs are ordinary Java values. Starting an Operation immediately returns its Run in memory (or Run ID over the local protocol). Callers can obtain execution information and available outputs during execution and by ID across sessions. A caller may wait for the execution to finish when needed.

Runs can execute concurrently, independently of recording or unrelated work. Closing an interface does not interrupt them. Routines can opt into continuation through explicit checkpoints. At startup the Core checks for interrupted Runs with a recorded checkpoint and wakes those supporting continuation under their original IDs. Interrupted Runs without a checkpoint are not restarted. The executing Routine continues from its saved checkpoint with its retained values.

Running Operations and Routines can send notifications or ask the owner a question through the Core (`notifyOwner` / `askOwner`); any connected UI (Dashboard, Companion) can display pending notifications and submit replies while unrelated executions continue normally.

Operations can record their execution through ordinary logs, which the Dashboard can display.

Operations can read and write information. Results and information obtained by one execution can be used by other executions, including executions performed in another session.

Every Run is recorded, including its input, intermediate and final outputs and execution information, independently of continuation. Application data is stored in SQLite. Run information remains accessible through the Core by ID across sessions, independently of the original Operation instance and thread. Ordinary local files remain in their normal locations. Run information, logs and information retained by functionality serve distinct purposes. Retained information can be edited and reused independently of the executions that produced it.

## Dashboard

The Dashboard gives the owner direct access to escorIA's functionality, configuration, activity and experimentation.

### Home

Home is the welcome and overview surface of escorIA. It presents application state, relevant recent activity, convenient shortcuts and direct functionality triggers.

Information and functionality contributed by Routines can also be presented here as escorIA develops.

### Activity

Activity is a log console extended with Run information. The owner can observe running work and inspect recorded execution information, including inputs, available outputs, execution times and exceptions.

### Routines

The owner can create, open, modify and save Routine code. A simple form supplies the title (and optional class override), input/output types or family, and a Java editor accepts the instructions of `execute`, without restrictions on the code. The editor provides access to available Operations, family contracts and Developer Toolkit documentation.

The Core saves the code, generates the class and compiles it on request. Successfully compiled classes become available at the next Core start. The source remains editable if compilation fails; the Dashboard displays compiler diagnostics.

### Configuration

The owner can consult and modify application configuration (`escoria.properties`, `dashboard.properties`, `companion.properties`), Operation parameters, defaults, prompts and retained information directly through the Dashboard. Configuration belongs to the functionality that uses it, including implementation preferences where that functionality provides them.

### Playground

The owner can discover available Operations, including Routines and alternative implementations of families, consult their documentation, select implementations, provide inputs, execute them and examine their outputs. Inputs and outputs are presented according to their actual types and structures.

The owner can experiment with different inputs, configurations, implementations and compositions, comparing their results and computational costs. Where families offer selection strategies, their behaviour can also be compared through experiments.

The owner can consult previous Runs and their outputs for experimentation.

Experimentation is also a recreational use of escorIA.

### Local access and communication

The Dashboard communicates with the Core to execute Operations, access application data, consult Run information and interact with running executions. The Dashboard and Core can access ordinary local files directly.

## Companion

The Companion is the everyday interface of escorIA.

It provides a desktop window with configurable transparency and always-on-top behaviour.

The owner can access selected functionality without needing to understand its implementation.

The Companion can supply available context and owner input to Operations, present their results, offer choices and controls, deliver notifications and receive answers.

The Companion and Dashboard are independent interfaces to the same application. Neither depends on the other.

## Developer Toolkit

The escorIA Developer Toolkit is a collection of reusable Java classes and methods available to Operations and Routine authors.

Its use is optional. Ordinary Java, existing libraries and OS facilities remain directly available.

The Routine editor provides access to its documentation.

## Development

Developers can add Operations, families and implementations through ordinary Java development without modifying unrelated application components.

The owner can also develop Routines through the Dashboard.

The particular functionality available in an installation depends on its Operations, Routines and computational resources. None determines the architecture of escorIA.
