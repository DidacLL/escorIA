# Dashboard — Stage 2

**Outcome:** Improve the advanced interface through actual use: discovering and executing functionality, authoring Routines, inspecting activity, editing configuration and information, and comparing experiments.

## Work

- Design connected Dashboard journeys, including discovery, authoring, data, results, history and experimentation. Use the [Windows product review](https://github.com/DidacLL/escorIA/blob/c0cd6ca3e0b3983c1eb10763fd32819ea9c69837/.agents/stage2/design/PRODUCT-REVIEW.md) and open findings as evidence; the engineer confirmed the review used the current version. Evaluate proposed designs through actual use on Windows.

- Walk through the current Dashboard with real Operations and Routines. The 19 December Windows review and fix queue identify useful history; several findings were subsequently addressed. Check current behaviour before treating any as open.
- Improve discovery, grouped and renameable functionality, configurable Home shortcuts, editable keymappings/shortcuts (Routine editor, general escorIA, and Companion; stored in an ordinary editable file under `ApplicationPaths.CONFIGURATION` owned by the frontends—Core must not hardcode Dashboard or Companion details, and no Core protocol/schema change is needed unless OS-level global hotkeys are later requested from Core #125), inputs, outputs, multi-Run comparison, Routine lifecycle and authoring. Implement the engineer-accepted [Routine editor tooling decision](../../../documentation/research/routine-editor-tooling.md): RichTextFX 0.11.8, JavaParser 3.28.x and suggestions from the existing DTOs; retain ordinary Java. See the [open Dashboard findings](https://github.com/DidacLL/escorIA/issues?q=is%3Aissue%20is%3Aopen%20Dashboard).
- Support natural data entry and reuse based on functionality and owner needs: text, documents, audio, images, collections, numeric/structured values and retained information. See #145–#149; derive choices from meaning and use, not Java types alone.
- Present actual results in ways owners can understand, inspect, copy, save and reuse where appropriate, including progress and history. See #150 and #151; preserve exact data and meaningful distinctions.
- Exercise meaningful Windows journeys, including OS-capability discovery and use, owner messages, window sizes, disconnection and installed startup/restart. Preserve owner-written Java, drafts and diagnostics; record untested paths.

The Dashboard is an independent Core consumer and can access ordinary local files directly. Use existing CoreClient capabilities where they meet shared app needs; coordinate necessary adaptations with Core #125. When a real UI need requires a shared runtime, protocol or application Database change, coordinate it with Core #125; continue independent work. Coordinate product design with #128, and actual experience and data needs with Companion #123 and experiments #126.

Use the current code and relevant project sources and reports as evidence, not as unquestioned specifications. See [Stage 2 coordination](https://github.com/DidacLL/escorIA/blob/stage2/.agents/stage2/COORDINATION.md) for shared boundaries. Report observed improvements and limitations.
