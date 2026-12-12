# escorIA — Product

### Product

escorIA is an open-source, experimental AI-native personal companion for a single owner's computer. It provides direct access to useful functionality, lets the owner compose new behaviour using Java and the functionality the application already exposes, and supports work that can continue between interactions. Built-in Operations expose selected useful capabilities. They and Routines can use ordinary Java, the owner’s files, retained information, OS facilities, installed applications and scripts directly. A **Routine is an owner-authored Operation**, written as raw Java code that can invoke other Operations, including Routines, when useful.

**AI-native means obtaining useful behaviour by combining specific computational contributions with ordinary software, existing tools and retained information.** The application distributes computational responsibilities using knowledge of the problem: ordinary software can determine exact values, retrieve relevant information, narrow alternatives, construct results and combine contributions. Statistical methods, specialized models or generative techniques can supply particular capabilities where useful. The intended behaviour does not originate from a prompt to a general-purpose model. A complete escorIA installation can run without any LLM.

Relevant information from the owner’s environment, earlier results and owner corrections can narrow what a particular computation needs to solve. Doing work before it is needed can improve a later result while reducing waiting.

### Everyday assistance

- **Use functionality directly.** The owner can choose a built-in action or a saved Routine. Where relevant, a control can supply the current selection, file, or other available context. Shortcuts, menus, voice and text are ways to reach functionality. The owner can use an action without understanding its composition, its computational technique, or how to phrase a prompt.
- **Receive the actual outcome.** An action can take effect directly, return information, present a suggestion or choice, or ask a question. The interaction fits the work. Conversational expression is a capability of its own, separate from interpreting an executable request.
- **Benefit from earlier computation.** Work can continue while the interface is closed. A later interaction can use results prepared earlier. Computation performed in advance can improve the result as well as reduce the time the owner spends waiting.
- **Work without routine supervision.** Normal operation is autonomous. Ask for input when the work genuinely needs it. Early use can establish reusable information and preferences so later activity needs fewer questions. Prompting the owner is not the general fallback for work the system should handle itself.
- **Build on experience.** Information supplied by the owner and results produced by Operations can be used by later functionality. A saved association, a correction or a preference can change a later outcome through ordinary data access. The owner can see and change the information being reused.

### Control and experimentation

The **companion** presents selected everyday functionality and its outcomes. The **dashboard** lets the owner discover, run and inspect Operations, and author, save, reopen, edit, run and inspect Routines. It also exposes the actual inputs, outputs, reported effects and execution measurements needed for experimentation. The two surfaces use the same application without necessarily exposing the same functionality. A Routine created in the dashboard can become a selected companion action or a constituent of another Routine. Expressive or playful presentation is secondary and belongs to Stage 2.

The owner is the authority over the application, its information, its behaviour and the resources it uses. The design treats experimentation, mistakes and personal ways of organising information as normal use. The owner can select an available computational implementation or express a preference and let the application choose.

The target includes computers weaker than the development machine and computers without a dedicated GPU. The functionality available on a particular machine depends on the installed implementations and the resources they can use. Experimentation with imperfect techniques is part of escorIA’s use. The owner can inspect what a technique actually did and decide whether its contribution was useful.
