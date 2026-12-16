# escorIA — Product map

## Operations and Routines

An Operation is an object with an execution method that receives an input and returns an output.

A Routine is an Operation composed of other Operations. As an Operation, a Routine can also be used within other Routines.

An Operation family is an interface for a common functionality. Its alternative implementations are distinct Operation classes that can be used interchangeably under the same functional contract.

Families can offer different strategies for selecting their implementations. The owner can choose a particular implementation directly or use a selection strategy when composing functionality.

Operations are ordinary Java objects. Their implementations run other Operations through the Core and can use Java libraries, the Developer Toolkit and the resources of the computer directly.

The application is independent of which Operations and families exist.

## Core

The owner can start and stop the Core independently of the application's interfaces.

At startup, it discovers the available Operation classes. Instances are created as needed.

The Core manages each execution of an Operation as a Run, with the same behaviour regardless of its origin. A common execution endpoint allows any local consumer to launch an Operation by identifying it and providing its input. Inputs and outputs are ordinary Java values. Running an Operation returns a Run ID. The ID provides access to its execution information and results, including after a Core restart while the Run is retained.

Independent Runs can proceed concurrently without waiting for recording or unrelated work. Closing an interface does not interrupt them. Operations, including Routines, can be configured to continue across Core restarts. The Core retains the Run IDs, relationships and completed constituent results needed by that work. Routine authors do not need to persist constituent IDs for continuation. Interrupted computations may need to be repeated.

An Operation can ask the owner a question and wait for an answer. The Core keeps pending questions available while running, even without a connected interface. The answer is returned to the requesting Run, which can then continue. Several executions can independently ask questions and receive answers. Unrelated executions continue normally.

Operations can record their execution through ordinary logs, which the Dashboard can display and analyse.

Operations can read and write information. Results and information obtained by one execution can be used by other executions, including executions performed in another session.

Run information, historical execution logs and information retained by functionality serve distinct purposes. Every Run is recorded, including its available input and result, regardless of whether its Operation is resumable. Run information needed for continuing work survives sessions; completed Runs remain available according to editable retention settings. Retained Run information, logs and ordinary retained information remain accessible after the Core stops. Information retained by functionality can be edited and reused independently of the Runs that produced it.

## Dashboard

The Dashboard gives the owner direct access to escorIA's functionality, configuration, activity and experimentation.

### Home

The owner can discover available Operations, including Routines and alternative implementations of families.

The owner can consult an Operation's documentation, select an implementation directly, provide inputs, execute it and consult its result. Inputs and outputs are presented according to their actual types and structures.

### Activity

The owner can consult running and unfinished work, available Run information and historical execution logs.

The owner can examine Run identities, inputs, available results, execution states and relationships between constituent Runs, as well as recorded details such as execution times and exceptions.

The owner can receive and answer questions from running Operations.

### Configuration

The owner can consult and modify application configuration, Operation parameters, defaults, prompts and retained information. Configuration belongs to the functionality that uses it, including implementation preferences where that functionality provides them.

The owner can create, open, modify and save Routines through a Java code editor. The editor allows the owner to provide the declaration information, including the continuation setting, and write the execution method body. It provides access to the available Operations, family contracts and Developer Toolkit documentation.

The Dashboard can save the editable source independently of the Core. The Core completes and compiles the class from the saved source. Successfully compiled modifications take effect when the Core restarts. Saved source remains editable if compilation fails, and the owner can consult compiler diagnostics.

### Playground

The owner can experiment directly with Operations and Routines, use different inputs and configurations, compare alternative implementations and alternative compositions, and examine their results and computational costs. Where families offer selection strategies, their behaviour can also be compared through experiments.

The owner can distinguish individual experimental Runs and inspect their available constituent results. The owner can retain, consult and analyse experimental results.

Experimentation is also a recreational use of escorIA.

### Local access and communication

The Dashboard communicates with the Core to start Runs, obtain available Run information and results, use its Routine authoring capabilities, consult live activity and interact with running executions.

Saved Routine source, configuration, retained information, Run history, historical logs and experimental results are ordinary local information that the Dashboard can access without a running Core. Local resources are accessed directly rather than copied through the connection unnecessarily.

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
