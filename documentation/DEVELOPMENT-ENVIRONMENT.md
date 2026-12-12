# AI-assisted development

One engineer maintains escorIA. AI-assisted sessions can discuss decisions, investigate techniques, write software and review evidence. Git and GitHub carry the shared project state across sessions and providers. The engineer sets the objective, accepts consequential design decisions and decides integration. The [application architecture](ARCHITECTURE.md) describes the software that runs on the owner's computer.

## Working context

[AGENTS.md](../AGENTS.md) is the repository entry point and the [workflows](../workflows/) supply task-specific guidance. escorIAdev is an optional shortcut to that guidance. A session can take on the relevant responsibilities directly.

For an assignment, give the intended result, the decisions that govern it, the revision if it matters, and the evidence that will establish the result. Inspect the work at that revision. Use the current PR, issue or diff to recover progress and remaining scope, and keep durable product and engineering decisions in their owning documents.

Work directly when the problem fits one session. Divide work when parts can be solved independently or require different access or expertise. An independent review can use a different starting source or observation to challenge a premise. Agreement about conformance to a shared design helps assess integration. Evidence about the required behaviour is what establishes the contribution of the design itself.

## Evidence and tools

A design records an engineering decision. An isolated proof exercises selected mechanisms. An application check establishes the behaviour that was actually exercised. A computational experiment measures an outcome under stated conditions. Keep the observed effect, inputs and limitations together when carrying evidence forward.

Use the [research record](RESEARCH.md) for experiments, technical feasibility and the measured Windows and resource contexts. Use the [implementation history](RESEARCH.md#historical-source-index) when a concrete observation depends on a particular revision. The [drift record](../.agents/DRIFT.md) traces how prior assumptions propagated. These records let a contributor recover useful engineering facts while deriving the next decision from the present need.

A handoff needs the actual revision, observed outcome and consequential gaps. The [CI guide](../.github/README.md) explains what its selected checks establish. The [academic index](tex/README.md) identifies source versions, build context and original submission records.

## Reproducing technical observations

Choose the environment for the claim. A source review needs the actual revision and materials. Compiler and resource observations need an executable checkout and its recorded toolchain. Screen, application-launch and clipboard behaviour need the corresponding interactive desktop. Installation claims need the installed application and relevant target configuration.

The Java and Windows investigation records the reference computer, JVM, JavaFX, native libraries and assets with the observations that used them. Use the measured workload and conditions to interpret memory, latency or compatibility. [Reference environment and results](RESEARCH.md#engineering-observations), [isolated technical proofs](https://github.com/DidacLL/escorIA/tree/ef9deb33041b3076d7d66e23cba70b91d9952225/.agents/worker/technical-feasibility), [installed Windows witness](https://github.com/DidacLL/escorIA/tree/ef9deb33041b3076d7d66e23cba70b91d9952225/.agents/worker/stage1-recovery-sdd/installed-feasibility).
