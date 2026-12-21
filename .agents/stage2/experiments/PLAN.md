# Functionality and experiments — proposed work plan

Status: proposal within Stage 2, for engineer review. PR #126 targets stage2. Experimentation is a product purpose as well as a way to discover features. It is not limited to proving a model or completing a predetermined catalogue.

## Start with the problem and existing knowledge

Read NORTHSTAR, PRODUCT, INPUTS-OUTPUTS, RESEARCH and DRIFT, inspect current Operations, families, Routines and the Stage 1 verification report. Identify opportunities from actual owner activities and use; POSSIBLE-USES is illustrative and not an assignment list. Distinguish an independently useful capability from a low-level library/OS call that needs no Operation. Keep ordinary actions, information and resources available without an LLM.

## Investigate and develop

Explore complementary ordinary, algorithmic, statistical, recognition and model-backed methods appropriate to the problem. Investigate alternative implementations with the same functional meaning; compare different uses of a model, including representations, scores or generation where suitable, rather than delegating an entire behaviour to a fixed prompt. Methods may obtain their own input or context and act as well as return values. Avoid assuming that a poor prompt proves a general model limitation, or that format compliance proves a useful answer.

Investigate useful retained information, examples, preparation and work between interactions, including when those change what a later activity can accomplish. Compare fresh and prepared work with preparation, reuse and storage costs kept distinct. Owner-editable data and preferences are preferred where straightforward; derived artifacts need not be mistaken for all owner information. Explore families and selection where real substitutability exists; no compulsory family for each Operation and no learning framework by default.

## Evidence and promotion

Use the Dashboard and actual application where appropriate. Specify the task, inputs, resources and expected contribution; test correctness, relevance, fidelity and effects separately from successful execution. Compare alternatives on the same meaningful cases when drawing a comparative conclusion; record configuration, quality, abstention/failures and relevant time/resources. Existing Stage 1 reports already contain integrated checks and efficiency comparisons; reuse them before proposing new work. Tests may be exact, empirical or exploratory according to the question; avoid invented accuracy claims.

Turn promising results into maintainable Java Operations/Routines, and integrate verified useful work into stage2. Keep unsuccessful and recreational experiments where useful; shipping is not required for value. Coordinate UI or Core needs with their work areas using actual examples. No specific scenario or model is mandatory. Academic reporting should distinguish research on components, app behaviour and evaluated assistance without treating the TFG as the full product scope.

## Working with other areas

Read [the role-specific boundaries](BOUNDARIES.md) before implementing or requesting a shared change. It identifies the accepted boundaries relevant to this area. Ordinary experimentation and functionality development do not require a Core request. Check the current Stage 2 coordination document and actual PR heads for responses and integrated revisions.
