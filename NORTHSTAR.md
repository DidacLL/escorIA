# escorIA — North Star

## Project

escorIA is an experimental open-source personal assistant for the owner's computer, developed and maintained by one engineer with AI assistance. The engineer decides scope and accepts designs and changes. The owner is the application user; GitHub and AI-assisted development are outside the product.

The TFG investigates how software engineering can compensate for limited computation in useful local assistance under owner control ([PAC0](documentation/tex/PAC0/DidacLlorens_TFG_PAC0.tex)). Academic deliverables report the actual design, implementation and evidence; the TFG does not define the ultimate product boundary.

## Design compass

- **Useful assistance on ordinary hardware.** Combine ordinary software, existing computer facilities, retained information and specific computational contributions. CPU-only use matters; an LLM is optional. Work done earlier can improve later results and reduce waiting.
- **Owner sovereignty.** The owner governs behaviour, information and resources. Use the owner's computing environment and ordinary OS permissions. Make functionality and its actual outcomes accessible and inspectable. Experiments, mistakes, imperfect computations and personal organisation are normal use.
- **Autonomous use.** Established behaviour runs without routine supervision. Ask the owner when the particular task needs an answer; earlier information and choices can reduce later questions.
- **Ordinary software engineering.** Choose simple concrete implementations that meet the actual purpose and can be maintained by one engineer. Use the language, existing libraries and OS directly where appropriate. Modularity means changing an implementation locally while preserving the functional contracts that still apply. The selected implementation is today's solution, not a reason to create a general infrastructure for hypothetical alternatives. Established behaviour is application code; computational models contribute through the functionality that calls them.
- **Owner-editable information.** Prefer editable information and configuration to hardcoded values where straightforward.

## Evidence and drift

Use [PRODUCT.md](documentation/PRODUCT.md) for what escorIA does and [STAGE-1.md](STAGE-1.md) for the current delivery. Settle the necessary design decisions and substantiate material technical feasibility before autonomous implementation. The SDD must let independent implementation sessions build the same application without inventing its behaviour or architecture. Concrete coding details within that design remain ordinary engineering.

Current governing definitions and verified evidence take precedence over research alternatives, draft reviews, handoffs and AI-generated precedents. A proposed mechanism needs a concrete purpose in escorIA. A successful isolated proof supports only what was tested. Preserve established decisions, inspect actual changes and surface consequential discrepancies.
