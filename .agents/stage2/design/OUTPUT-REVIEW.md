# Output experience — source review

Scope: existing Stage 1 application and the temporary Companion prototype. This is a source review alongside the Windows walkthrough in [PRODUCT-REVIEW.md](PRODUCT-REVIEW.md); output journeys were not all exercised interactively.

| Actual examples | Returned information | User experience to investigate |
|---|---|---|
| OCR, speech and document extraction | Text, word boxes/page coordinates, timed words, or per-page text | Read, select and reuse useful text; keep the associated location or timing available where it matters. #150 #151 |
| Extract, EvidenceEvaluate, OptionResolve | A value and source span with found flag; a verdict, optional score and explanation; or selected, ambiguous and unresolved options | Make the outcome and its supporting context legible. Preserve not-found, ambiguous, unresolved and null states; do not imply a method score has a universal meaning. #150 |
| Rank, PairAssignment, clustering | Ordered matches and scores, assignments and unmatched items, or grouped item indices | Present ordering and relationships meaningfully while preserving the original values and identity. #150 #132 |
| DescriptiveStats, similarity, VectorScoreMatrix, LineDiff | Numeric summaries/scores, matrices or line edits | Provide a useful view and access to the exact data; assess scale and long results with real examples. #150 #151 |
| LexicalIndexPrepare and other preparation Operations | A summary naming a saved artifact, distinct from the artifact itself | Explain what was prepared and how it can be found or reused; do not assume the summary contains the complete stored data. #148 #150 |
| Routines and arbitrary Operations | Typed Java values, intermediate outputs, null/void or effects on the computer | Communicate the actual state and outcome without assuming every result is a human-facing text answer. #134 #150 |

[RunDetails](https://github.com/DidacLL/escorIA/blob/stage2-dashboard/dashboard/src/main/java/escoria/dashboard/RunDetails.java) presents input, intermediate values, output, exception and checkpoint in sections. [ValueView](https://github.com/DidacLL/escorIA/blob/stage2-dashboard/dashboard/src/main/java/escoria/dashboard/ValueView.java) renders objects and arrays as a generic tree. RunDetails explicitly copies the Operation class identity, not an output-specific action. Playground, Activity and Comparison use Run details in different journeys; history and operation metadata can differ over time.

[RunDTO](https://github.com/DidacLL/escorIA/blob/stage2/local-protocol/src/main/java/escoria/protocol/RunDTO.java) carries recorded input, ordered intermediate outputs, final output, times, failure and checkpoint. A missing output alone does not establish failure: inspect state and exception. The wire/history representation is JSON; ordinary in-memory Routine composition remains Java values. Do not prescribe schema, storage, output framework or serialization changes without a concrete need.

The [Companion prototype](https://github.com/DidacLL/escorIA/blob/agentic/stage2-companion/companion/src/main/java/escoria/companion/Companion.java) displays scalar output as text and structured output as formatted JSON in a separate panel; the generic runner and result panel conflict with the intended Companion role and are tracked for removal in #153. The pet has specific assigned Routines; whether or how it might show responses remains undecided.

Investigate meaningful presentation #150 and copying, saving and reuse #151 in connected execution, history and comparison journeys. Use actual Operation semantics and evidence; proposed display choices are not fixed requirements. Verify live and recorded results, partial and final values, long or unavailable data, and relevant effect-only outcomes without assuming an Operation is limited to its output.
