# escorIA — North Star

escorIA is an open-source experimental personal assistant for one owner's computer. It is also a place to try interesting computations and a setting for a Computer Engineering final degree project at the Universitat Oberta de Catalunya. One engineer maintains it with AI assistance and decides the product direction and integration. The owner is the person using the application, at whatever level of technical expertise.

## Research purpose

The TFG asks how much useful assistance software engineering can achieve with limited model capacity, memory and computation. Ordinary software and installed tools can do much of the work. A specific algorithm or model can contribute a choice, an extracted value or a short suggestion. Work done earlier can supply information that improves a later result or makes it available sooner. Evaluate those contributions by the outcome the owner receives and what it cost to produce. [Original research proposal](documentation/tex/PAC0/DidacLlorens_TFG_PAC0.tex).

## Design compass

- **Owner control.** The owner governs behaviour, information and resources. Use the owner's computing environment and ordinary permissions. Give the owner access to the relevant functions, settings and information that established work uses.
- **Useful independent work.** Established behaviour can proceed on its own and ask for an answer when it genuinely needs one. Let the owner's corrections become usable information for later work.
- **Practical scope.** Design for ordinary computers, including CPU-only machines. Let each task use an appropriate technique and preserve useful options at different resource levels.
- **Straightforward engineering.** Choose cohesive software one engineer can maintain. Use ordinary Java, libraries and operating-system facilities where they already do the job. Keep extensions easy to add, replace and combine.
- **Evidence suited to the claim.** A design expresses a decision, a proof exercises a mechanism, and an experiment measures a result under stated conditions. Use each to answer the question it can substantiate.

[Product](documentation/PRODUCT.md) describes the owner experience. [Architecture](documentation/ARCHITECTURE.md) records the agreed application boundaries. [Stage 1 and Stage 2](STAGE-1.md) set the delivery commitments. [Research evidence](documentation/RESEARCH.md) preserves the engineering basis for future choices.
