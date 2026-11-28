# Proposed Operation families for the playground

This catalogue records the 2a discussion’s proposed building blocks and the reason each might be useful. It is historical exploratory input, not the accepted Stage 1 selection. See [INITIAL-REPERTOIRE.md](INITIAL-REPERTOIRE.md) for the accepted repertoire; exact family boundaries and implementation choices belong to detailed design.

## Source basis

- [Product](../PRODUCT.md) establishes direct use and composition of functionality, specific computational contributions, owner interaction, and reuse of earlier work.
- [Architecture](../ARCHITECTURE.md) establishes interchangeable family implementations, native-code Routines, ordinary retained information, and the use of rules, algorithms, statistics and models where appropriate.
- [North Star](../../NORTHSTAR.md) establishes the target of useful assistance on ordinary hardware, including CPU-only machines, under owner control.
- [Stage 1](../../STAGE-1.md) establishes the working playground with real built-ins, editable Routines, inspectable calls, reuse of results retained by earlier executions, and owner interaction.
- [PR #15, milestone 2a](https://github.com/DidacLL/escorIA/pull/15) calls for the logical callable model. [Callable model](CALLABLES.md) records the agreed relationships. The names and examples below come from the design discussion and are proposals derived from the repository’s broader requirements.

A candidate earns its place by supplying a distinct result that a Routine can use independently or combine with other calls. A family contract must be specific enough for real substitution. Two implementations can share a family when callers can use the same input types and assign the same meaning to the result. A common operation name can describe related jobs that still need different contracts.

## Obtain usable observations

| Candidate | Motivation |
|---|---|
| **Measure** | Derive a quantity from an observation, such as duration, extent, or signal strength. The caller can reuse the measured value for a comparison, a check, or a later computation. |
| **Locate** | Return the position or extent of a feature in supplied material. The caller can inspect surrounding material, act on a region, or use the location for extraction. |
| **Segment** | Divide material into usable units, such as intervals, image regions, or sections. Later calls can work on one unit at a time. |
| **Extract** | Obtain requested values or passages from supplied material so the caller can use them directly. Rules and learned extractors can serve the same job where their contracts match. |
| **Recognize Text** | Recover text from an image so an image can supply material to existing text-processing Routines. |
| **Transcribe Speech** | Recover words from audio for subsequent extraction, comparison, or other work. Speech and image recognition have different input domains. |
| **Normalize** | Put equivalent representations into a consistent form, such as common units, scales, or identifiers, so later calls can work with them consistently. |

## Evaluate and combine evidence

| Candidate | Motivation |
|---|---|
| **Compare** | Report a relationship between supplied items on a specified basis. A Routine can use the same relationship in several decisions. |
| **Verify** | Check a supplied criterion against the available evidence. A Boolean can be a useful result. The Routine decides how to act on the check. |
| **Rank** | Order supplied alternatives. The caller can use several of them, try them in order, or pass that ordering to another call. |
| **Choose** | Resolve one decision among supplied alternatives. A built-in can do this directly, and a Routine can implement the same job by composing ranking and checking. |
| **Match Across Sets** | Find correspondences between collections where pairings may constrain each other. The caller can reuse the resulting correspondence across later work. |
| **Reconcile** | Combine records or observations that correspond and make unresolved differences available to the caller. A Routine can match first and decide how to use the reconciled result later. |
| **Group** | Form groups from relationships in supplied material. An earlier execution can prepare groups for later work with a subset of the data. |

## Estimate, detect and construct

| Candidate | Motivation |
|---|---|
| **Estimate** | Infer an unknown quantity, such as an offset or underlying rate, from noisy or incomplete observations. Later calls can use the estimate. |
| **Detect Change** | Locate a shift in a series of observations so the caller can split the series or examine the affected interval. |
| **Detect Anomaly** | Surface observations that depart from expected behavior so the caller can investigate or use them in another check. |
| **Forecast** | Estimate a future quantity from earlier observations. A Routine can prepare this information ahead of a later decision. |
| **Infer From Rules** | Derive consequences from explicit facts and rules. The caller can feed the consequences into a check or use them to construct alternatives. |
| **Find a Feasible Assignment** | Construct an arrangement that satisfies constraints. This is useful when enumerating every candidate for a chooser would be impractical. |
| **Optimize an Assignment** | Construct a feasible arrangement with reference to a stated objective, such as lower cost or shorter duration. The objective gives the caller an additional basis for using the result. |
| **Find a Route** | Produce a sequence through known states. The caller can inspect or use that sequence through ordinary code. |

## Make results usable

| Candidate | Motivation |
|---|---|
| **Summarize** | Reduce supplied material for a purpose while preserving the relevant content, such as significant intervals and extremes in a series or main points in a document. |
| **Reformulate** | Express supplied information in a different requested form, so a later call or the owner can use it in that form. |
| **Ask for an Answer** | Obtain owner-supplied information where the Routine needs it to proceed. |
| **Ask for a Choice** | Obtain the owner’s selection from alternatives supplied by the Routine. The result can be used immediately or retained for future work. |

A measurement Routine could segment observations, measure and normalize each segment, then detect and summarize changes. A later Routine could use the retained measurements to estimate a quantity and verify it against a criterion. Another composition could extract values from records, match and reconcile them, then construct a feasible assignment. These are examples of what the building blocks can compose into.

Ordinary code supplies loops, collections, arithmetic, library calls, data access, and OS facilities. For example, a Routine can take the first few items returned by **Rank** or keep items for which **Verify** succeeds. Both are ways to produce a shortlist using the existing building blocks.
