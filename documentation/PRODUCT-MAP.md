# escorIA — Product map

## Operations and Routines

An Operation is an object with an execution method that receives an input and returns an output. It can also produce intermediate outputs and perform actions independently of its outputs.

A Routine is an Operation composed of other Operations. As an Operation, a Routine can also be used within other Routines.

An Operation family is an interface for a common functionality. Its alternative implementations are distinct Operation classes that can be used interchangeably under the same functional contract.

Families can offer different strategies for selecting their implementations. The owner can choose a particular implementation directly or use a selection strategy when composing functionality.

Operations are ordinary Java objects. Their implementations run other Operations through the Core and can use Java libraries, the Developer Toolkit and the resources of the computer directly.

The application is independent of which Operations and families exist.

## Core

The owner can start and stop the Core independently of the application's interfaces.

At startup, it discovers the available Operation classes. Instances are created as needed.

The Core executes Operations and manages each execution as a Run, with the same behaviour regardless of its origin. A common execution endpoint allows any local consumer to launch an Operation by supplying the information needed to invoke it. Inputs and outputs are ordinary Java values. Running an Operation immediately returns a Run ID. The ID provides access to its execution information and available outputs, including while it is still executing and across Core restarts. A caller can use intermediate outputs or wait for the final output as needed.

Runs have independent identities and can proceed concurrently without waiting for recording or unrelated work. Closing an interface does not interrupt them. Operations, including Routines, can support continuation across sessions through explicit checkpoints in their code. At startup the Core checks for interrupted Runs and wakes those supporting continuation under their original IDs. The Operation continues from its saved checkpoint with its retained values.

An Operation can ask the owner a question asynchronously and use the answer in its computation. Unrelated executions continue normally while answers are awaited.

Operations can record their execution through ordinary logs, which the owner can consult and analyse through the Dashboard.

Operations can read and write information. Results and information obtained by one execution can be used by other executions, including executions performed in another session.

Every Run is recorded, including its available input, intermediate and final outputs and execution information, independently of continuation. The Core provides access to recorded Runs by ID. Application data is stored in SQLite; ordinary local files remain in their existing locations. Run information, logs and information retained by functionality serve distinct purposes. Information retained by functionality can be edited and reused independently of the Runs that produced it.

## Dashboard

The Dashboard gives the owner direct access to escorIA's functionality, configuration, activity and experimentation. The owner can receive and answer questions from running Operations.

### Home

The owner can discover available Operations, including Routines and alternative implementations of families.

The owner can consult an Operation's documentation, select an implementation directly, provide inputs, execute it and consult its available outputs. Inputs and outputs are presented according to their actual types and structures.

### Activity

Activity is a log console extended with Run information. The owner can observe running and unfinished work and consult recorded execution information, including inputs, available outputs, execution states, times and exceptions.

### Configuration

The owner can consult and modify application configuration, Operation parameters, defaults, prompts and retained information. Configuration belongs to the functionality that uses it, including implementation preferences where that functionality provides them.

The owner can create, open, modify and save Routines through a Java code editor. A simple form supplies the necessary class information, with ordinary selection controls for available options such as families and free text where appropriate. The owner writes only the execution method body, freely in ordinary Java within its scope. The editor provides access to the available Operations, family contracts and Developer Toolkit documentation.

The Core saves the editable source and generates and compiles the surrounding class. Successfully compiled modifications take effect when the Core restarts. Saved source remains editable if compilation fails, and the owner can consult compiler diagnostics.

### Playground

The owner can run Operations and Routines with different inputs and configurations and examine their available outputs and Run information. This allows experiments with alternative implementations and compositions, comparison of their results and computational costs, and consultation of previous Runs. The owner can distinguish individual experimental Runs even when their inputs are identical. Where families offer selection strategies, their behaviour can also be compared through experiments.

Experimentation is also a recreational use of escorIA.

### Local access and communication

The Dashboard communicates with the Core to start Runs, obtain available Run information and outputs, use its Routine authoring capabilities, access application data, consult live activity and interact with running executions.

The Dashboard and Core can access ordinary local files directly. Local resources are accessed where they are rather than copied through the connection unnecessarily.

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
