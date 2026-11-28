# Technical feasibility — Plan brief

Outcome: evidence for material assumptions of the selected Java 25/JavaFX architecture. Read documentation/design/TECHNOLOGY.md (accepted section 11 and outstanding proofs), CALLABLES-TECHNICAL.md, APPLICATION-TECHNICAL.md and READINESS.md selectively.

Commission small runnable proofs for native typed calls/families/Routines and packaged compilation/loading; core/frontend independence, local IPC, concurrent work and waiting owner interaction; relevant JavaFX presentation capabilities; representative resource use. Distinguish documented API availability from actual installed behavior. Windows packaging and Windows GUI behavior need a Windows shell and interactive desktop; cross-platform Java proofs can run with a Java 25 shell. Measure resources with recorded hardware/runtime/configuration; do not infer Windows or low-resource performance from another environment. Concrete OS/computation integration proofs depend on the selected repertoire and can be dispatched under its detailed design when needed.

Use isolated proof sources and reproducible commands/results under .agents/worker/technical-feasibility/. Keep application implementation separate. Report implications of failed proofs and smallest justified design adjustment; resolve or explicitly defer uncertainties to specific implementation verification where meaningful proof requires the real application. Do not reopen stack selection without evidence.

Acceptance: evidence and limitations are explicit, with material design conflicts resolved or presented for engineer decision. No test claim without actual execution. The orchestrator can coordinate through GitHub-only chat; execution assignments specify shell and target OS/hardware.
