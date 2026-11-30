# Stage 1 correction — decision brief

Remove unjustified complexity accumulated in the design, particularly from [dashboard design #51](https://github.com/DidacLL/escorIA/pull/51) through subsequent integration work. Use the [engineer decisions](https://github.com/DidacLL/escorIA/blob/41ccc54e7af008a1470389e2be255f41dd05b877/.agents/pm-peer/stage1/DECISIONS.md) and [explicit correction in #57](https://github.com/DidacLL/escorIA/pull/57#issuecomment-7256275611). Examine the affected documents and their dependencies on main and in [unaccepted #57](https://github.com/DidacLL/escorIA/tree/c9e0a86d2261fbe9270271380b06cddbd3210d3f). Preserve the selected repertoire, technology, established functionality and sound engineering.

## Engineer clarification

escorIA is experimental personal software for a single owner. Its engineering focuses on useful functionality, computational experimentation and straightforward composition through ordinary Java.

Use existing language, library and operating-system facilities directly. Modularity should make functionality easy to develop, replace and combine.

Inspection serves understanding and experimentation. There are no requirements for versioning, provenance, auditing, concurrent editing, generalized serialization, security infrastructure or arbitrary application limits.

Existing AI-generated technical mechanisms are not requirements. Remove unnecessary mechanisms and their dependent obligations rather than engineering solutions to the problems they introduce.

Preserve established functionality while realizing it as simply as possible.
