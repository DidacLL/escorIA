# escorIA — Product

escorIA is an open-source, experimental, local, AI-native personal assistant for a single owner's computer. It accompanies everyday computer use, providing assistance both at the owner's request and on its own initiative.

From the owner's perspective the Companion is escorIA's face: the personal assistant inhabiting their desktop. The Dashboard is its control panel and Core its resident engine. This is a product relationship, not an execution dependency. The assistant is not a central intelligence that knows or decides everything; its behaviour comes from ordinary software, computational techniques, Routines and accumulated information.

## Computational conception

Domain knowledge, problem decomposition and composition allow limited computational resources to provide useful functionality. Ordinary software can obtain information, establish alternatives, resolve known relationships and perform actions. A specialized computation can contribute where needed.

Small contributions have value in themselves. Useful assistance does not require general intelligence.

AI is not synonymous with LLMs, and their availability is not assumed. Different computational techniques can solve the same problem with different quality, speed and resource requirements. escorIA exploits the available hardware, including CPU, GPU and combined computation, and remains useful on computers without a dedicated GPU.

## Functionality

Operations are reusable functionalities developed as part of the application. New Operations are implemented through ordinary Java development.

A Routine is an Operation composed of other Operations. The owner can write and edit Routines in Java through the Dashboard, with help from external AI services when desired. Accessible Operation contracts, examples, editable sources and compilation diagnostics allow owners with different levels of technical knowledge to shape their own assistant. Operations and Routines can use ordinary Java code, libraries, installed software and the resources of the computer.

Shipped Operations do not integrate third-party AI services. External AI assistance in developing or refining Routines is not part of their execution infrastructure. An advanced owner may independently modify and rebuild the open-source application to add other Operations; that is not shipped escorIA functionality.

Alternative implementations of a family can coexist. The owner can select a particular implementation or use the selection strategies provided by the family. Functionality can use owner preferences, available resources or other criteria to select an implementation.

## Everyday assistance

The owner can use functionality without understanding its implementation or computational techniques.

The same functionality can be accessed through controls, shortcuts, contextual menus, voice or text. It can use available context, such as selected material, a file, an active application or an established topic.

The assistant can perform actions, provide information, present suggestions, offer choices, notify and ask questions. Established activities can also be initiated by time, events or observations.

Normal operation is autonomous. The owner is not required to supervise execution. A functionality can handle execution errors or retry when appropriate. An incorrect computational result is not an execution failure.

escorIA is not a chatbot. Language generation and conversational interaction are possible computational contributions, not the basis or objective of the application.

## Information and experience

Information belongs to the owner and persists independently of models and their context capacity.

Functionality can acquire, retain, modify and reuse ordinary files, records, lists, documents, preferences, associations and computational results. Information supplied by the owner and information obtained through computation can be used together.

The computational problem is often not storing information but obtaining the information relevant to a particular activity. Ordinary queries, known associations and deterministic transformations can be sufficient.

Corrections, examples, preferences and previous results can improve subsequent behaviour without necessarily training a model.

Work performed between interactions can investigate available material, discover relationships, acquire knowledge and prepare results. This work can expand what subsequent functionality can accomplish, not merely reduce response latency.

## Dashboard

The Dashboard is the advanced interface of escorIA. Through it, the owner can:

- Discover and execute available Operations and Routines.
- Write, save, reopen and edit Java Routine bodies, with access to Operation contracts and Developer Toolkit documentation.
- Edit configuration, prompts, defaults and retained information, and configure which Operations (including Routines) respond to established triggers.
- Consult running activities and execution logs.
- Experiment with computational techniques and compositions, comparing their results and resource costs.

Experimentation is a purpose of escorIA in its own right. It can be practical, scientific, creative or simply fun. Imperfect computational techniques are welcome.

## Companion

The Companion is a small, animated, customizable desktop creature, the visible embodiment of escorIA for its owner. It interacts playfully and usefully through its geometry, movement, expressions, emojis and brief information or unfolded text surfaces. It can react directly, observe the desktop and use its own known Routines for computational behaviour, including ongoing activities. An expression can be the result of a computation in its own right.

The owner configures the Companion's assignable interactions and other established triggers in the Dashboard. The creature also offers a compact context-related menu and a search/prompt box that progressively seeks known functionality and other relevant responses before resorting to inference when appropriate and locally available. Its detailed behaviour is described in the [product map](PRODUCT-MAP.md#companion). It is not a miniature Dashboard or a chatbot.

Core, Dashboard and Companion are independent processes. Everyday functionality also runs without the Companion; it is the product's face, not the execution engine or a mandatory route for assistance.

## Owner sovereignty

The computer, application, information and computational resources belong to the owner. The owner decides how to use them.

Personal ways of organising information, unconventional behaviour, mistakes and experimentation are normal uses of escorIA. The application does not impose security policies on its owner or claim authority over the correctness of computational results.

See the [product map](PRODUCT-MAP.md), [architecture](ARCHITECTURE.md) and [delivery commitments](../STAGE-1.md).
