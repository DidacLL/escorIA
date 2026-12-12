# AI-assisted development

One engineer maintains escorIA. AI can help investigate, design, implement and review a contribution. GitHub and AI tools support development. The [architecture](ARCHITECTURE.md) describes the software that runs on the personal computer. The engineer sets the objective and accepts consequential changes. [AGENTS.md](../AGENTS.md) is the repository entry point. The [workflows](../workflows/) give focused guidance for different kinds of work. escorIAdev helps a session find the relevant guide.

Give each assignment a concrete outcome, the relevant decisions, the scope and the evidence that will establish the result. Work directly when the problem fits one session. Divide work when parts can be solved independently or require different access or expertise. An independent review is useful when it brings a different source, question or observation. If reviewers start from the same proposed solution, their agreement can establish consistency while leaving its necessity unanswered.

During the discarded Stage 1 effort, test results demonstrated conformance to parts of the old SDD. Product reasoning still had to establish why the software needed those parts. For example, an owner could read a file in a Java Routine with the JDK, and making that call a named Operation added its own contracts and UI work. Tests of such a wrapper could pass while leaving its contribution unestablished. Start from the intended owner result and examine how the software would produce it. [Drift record](../.agents/DRIFT.md).

Use Git and GitHub to share accepted decisions, diffs and verification. Keep findings with the source or result they explain. A handoff needs the current revision, observed outcome and consequential gaps. The [research record](RESEARCH.md) preserves the earlier experiments and resource observations. The [academic index](tex/README.md) preserves the versioned TFG sources and build context.

CI checks what its selected jobs exercise. The reconciled repository supports the established academic PDF workflow. Future application checks can provide evidence of behaviour as implementation becomes available.
