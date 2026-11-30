# Stage 1 correction — decision brief

The task is to remove unjustified complexity accumulated in the design, particularly from [dashboard design #51](https://github.com/DidacLL/escorIA/pull/51) through subsequent integration work. The current definitions and established decisions govern; do not reconstruct historical product concepts or reopen settled decisions.

Use the [engineer decisions](https://github.com/DidacLL/escorIA/blob/41ccc54e7af008a1470389e2be255f41dd05b877/.agents/pm-peer/stage1/DECISIONS.md) and [explicit correction in #57](https://github.com/DidacLL/escorIA/pull/57#issuecomment-7256275611). Examine the actual affected documents and their dependencies on main and in [unaccepted #57](https://github.com/DidacLL/escorIA/tree/c9e0a86d2261fbe9270271380b06cddbd3210d3f). Neither merging nor passing checks proves that added machinery is needed.

Preserve useful functionality, ordinary Java Routine authoring, actual inspection and measurements, the selected repertoire and technology. Remove unjustified general representation/codec machinery, arbitrary limits, and associated versioning, reuse or observation infrastructure where unsupported by actual needs. The engineer decisions describe the concrete issues; assess their consequences in the relevant designs rather than adding new requirements. Leave sound engineering unchanged.
