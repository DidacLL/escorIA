# Dashboard — Stage 2

**Historical assignment:** PR #124 is merged. This note preserves its working context, including earlier next-step ideas; it is not an active assignment. See [current Stage 2 work](../PLAN.md#current-work) and the open Dashboard issues.

**Outcome:** Improve the advanced interface through actual use: discovering and executing functionality, authoring Routines, inspecting activity, editing configuration and information, and comparing experiments.

## Work

- Design connected Dashboard journeys, including discovery, authoring, data, results, history and experimentation. Use the [Windows product review](https://github.com/DidacLL/escorIA/blob/c0cd6ca3e0b3983c1eb10763fd32819ea9c69837/.agents/stage2/design/PRODUCT-REVIEW.md) and open findings as evidence. Evaluate proposed designs through actual use on Windows.
- Walk through the current Dashboard with real Operations and Routines; check current behaviour before treating historical review findings as open.
- Improve discovery, grouped and renameable functionality, configurable Home shortcuts (#130), inputs, outputs, multi-Run comparison, Routine lifecycle and authoring.
  - **Implemented:** `Routines` top-level tab with RichTextFX 0.11.8, JavaParser 3.28.x, DTO/constructor/`@title` suggestions, Title-to-className derivation, collapsible `Advanced`, plain-language messages ([routine-editor-tooling.md](../../../documentation/research/routine-editor-tooling.md)); in-UI configuration and retained-info file discovery/parsing/editing in `Configuration` (#139) with `dashboard.properties` (`escoria.properties` / `dashboard.properties` / `companion.properties` convention).
  - **Next run (Routine editor):** auto-closing quotes/brackets with smart backspace; visual multi-step "Quick Routine" starter (1–3 Operations); plain-English diagnostics panel with clickable line highlights; optional parsing of commented `# key=value` template lines in `ConfigFileStore`.
  - **Pending cross-area issues:** #157 (Core `deleteRoutine`, high priority, no hot-reload), #158 (Core `SystemResources`), #159 (Core compound Routine inputs), #160 (Distribution wizard & `llama.cpp`), #161 (Companion `companion.properties`), #162 (Experiments `adaptive(Core)`), and #156 (background triggers; see [system-resources-and-installer.md](../../../documentation/research/system-resources-and-installer.md) and [triggers-concept.md](../../../documentation/research/triggers-concept.md)).
- Support natural data entry and reuse (#145–#149) and clear result presentation, copy, save, and reuse (#150, #151).
- Exercise meaningful Windows journeys, including OS-capability discovery and use, owner messages, window sizes, disconnection and installed startup/restart. Preserve owner-written Java, drafts and diagnostics; record untested paths.

The Dashboard is an independent Core consumer and can access ordinary local files directly. Use existing `CoreClient` capabilities where they meet shared app needs; coordinate shared runtime, protocol, or Database changes with Core #125. Coordinate visual design with #128, and data/experience needs with Companion #123 and experiments #126.

See [Stage 2 coordination](https://github.com/DidacLL/escorIA/blob/stage2/.agents/stage2/COORDINATION.md) for shared boundaries.
