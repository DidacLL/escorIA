# escorIA — Product

### Product

escorIA is an open-source, AI-native personal assistant for the owner’s computer. It provides direct access to useful functionality, lets the owner assemble new behaviour from functionality the application already exposes, and supports work that can continue between interactions. Built-in Operations can use the owner’s files, retained information, OS facilities, installed applications and scripts. A **Routine is an Operation composed of Operations**, including other Routines.

**AI-native means combining specific AI contributions with ordinary software, existing tools and retained information.** Ordinary software can retrieve relevant information, narrow the alternatives, use existing tools, retain results, and combine several contributions. An AI technique can then perform the specific work it is suited to, such as comparing, choosing, extracting, judging against a criterion, or reformulating. A complete escorIA installation can run without any LLM.

Relevant information from the owner’s environment, earlier results and owner corrections can narrow what a particular computation needs to solve. Doing work before it is needed can improve a later result while reducing waiting.

### Everyday assistance

- **Use functionality directly.** The owner can choose a built-in action or a saved Routine. Where relevant, a control can supply the current selection, file, or other available context. Shortcuts, menus, voice and text are ways to reach functionality. The owner can use an action without understanding its composition, its computational technique, or how to phrase a prompt.
- **Receive the actual outcome.** An action can take effect directly, return information, present a suggestion or choice, or ask a question. The interaction fits the work. Conversational expression is a capability of its own, separate from interpreting an executable request.
- **Benefit from earlier computation.** Work can continue while the interface is closed. A later interaction can use results prepared earlier. Computation performed in advance can improve the result as well as reduce the time the owner spends waiting.
- **Work without routine supervision.** Normal operation is autonomous. Ask for input when the work genuinely needs it. Early use can establish reusable information and preferences so later activity needs fewer questions. Prompting the owner is not the general fallback for work the system should handle itself.
- **Build on experience.** Information supplied by the owner and results produced by Operations can be used by later functionality. A saved association, a correction or a preference can change a later outcome through ordinary data access. The owner can see and change the information being reused.

### Application interfaces, control and experimentation

The **dashboard** is the complete escorIA GUI. It provides access to all available functionality, with a welcome view offering preferred functionality and useful information. The owner can follow current activity, consult recent results and problems, answer interactions, and manage application configuration, implementations, preferences and information according to its purpose. A meaningful name and applicable inputs or context can make functionality convenient to use without bespoke presentation for each Operation.

Routine authoring is part of configuring the application. The owner can discover available Operations, write, save, reopen and edit Routines, and invoke them like other Operations. The dashboard presents useful outcomes and allows inspection of actual inputs, outputs, reported effects and execution measurements, including nested calls. A Playground supports experimentation, comparison of executions and understandable visual representations of their actual results. Ordinary use and experimentation share functionality and presentation components where practical.

The **companion** provides selected functionality and outcomes through a lighter, more immediate interaction experience, with presentation and interaction features appropriate to that surface. Both interfaces use the same application. A Routine created in the dashboard can become a selected companion action or a constituent of another Routine. The dashboard prioritizes clarity and low-friction use; visual refinement and the companion's distinctive product presentation belong to Stage 2.

The owner is the authority over the application, its information, its behaviour and the resources it uses. The design treats experimentation, mistakes and personal ways of organising information as normal use. The owner can select an available computational implementation or express a preference and let the application choose.

The target includes computers weaker than the development machine and computers without a dedicated GPU. The functionality available on a particular machine depends on the installed implementations and the resources they can use. Experimentation with imperfect techniques is part of escorIA’s use. The owner can inspect what a technique actually did and decide whether its contribution was useful.
