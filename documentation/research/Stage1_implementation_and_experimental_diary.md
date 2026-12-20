# escorIA — Stage 1 Engineering Diary

## 1. Historical reconstruction

This diary records the development of escorIA during Stage 1, including its computational investigations, engineering advances, discarded implementations, architectural corrections and collaborative development with AI contributors.

The reconstruction uses historical Git commits, changes to repository artifacts, pull requests, discussions and experimental evidence. It does not assume that the current project documentation accurately represents earlier development activity.

## 2. Initial period: 28 November 2026

### 2.1. Recognition of development difficulties

At 19:47 CET, PR #46 was integrated into the repository through commit `17dade46`.

The contribution explicitly addressed development incidents, design blockage and corrective work in the context of PAC2.

This establishes that difficulties with the development process were already being formally recorded at this point, rather than being identified exclusively through subsequent retrospective assessments.

**Historical references:** PR #46; commits `0f673a69` and `17dade46`.

### 2.2. Computational investigation and Operation design

During the following hour, several contributions were made to the Stage 1 Operation design branch.

| Commit | Recorded contribution |
|---|---|
| `cabfafd1` | Integration of Operation contracts and Windows feasibility evidence. |
| `da8742bd` | Assessment of optional local generation according to demonstrated technical capabilities. |
| `18766fc2` | Resolution of empty-selection semantics and testing of criterion choice and evidence judgment. |
| `a15c6286` | Integration of the detailed Operation design through PR #38. |

These commits establish that the development effort included computational experimentation alongside software design.

In particular, local generation was being investigated according to its computational capabilities, while selection and evidence judgment were receiving specific attention.

The exact experimental methods, observed results and resulting computational decisions require examination of the historical changes before they can be reported as established findings.

### 2.3. Removal of superseded material

Two additional contributions were integrated during this period:

- PR #47 (`65e65c5d`), removing superseded design artifacts.
- PR #48 (`ff508944`), restructuring the README as a public project entry point.

The repository was therefore undergoing consolidation alongside its technical development. Previously generated design material was being removed rather than indefinitely accumulated.

### 2.4. Dashboard preparation and reversal

At 21:33 CET, PR #49 was merged through commit `47a852f0`. Its stated purpose was to clarify dashboard scope and prepare the remaining Stage 1 design effort.

At 23:22 CET, commit `86b7b49c` explicitly reverted that merge.

This is a confirmed instance of integrated work being subsequently discarded. Approximately one hour and forty-nine minutes elapsed between integration and reversal.

The precise reasons for the reversal remain to be established through the original contribution and associated discussions. The commit history alone does not justify attributing the reversal to any particular architectural defect or contributor misunderstanding.

### 2.5. Restart of dashboard design

At 23:48 CET, commit `0d6adcc5` opened a new dashboard functional design Plan.

Shortly after midnight, three distinct design contributions appeared:

| Assignment | Commit | Area |
|---|---|---|
| #52 | `bf600c69` | Owner experience and Activity. |
| #53 | `1ecb41a5` | Invocation, inspection and Playground. |
| #55 | `f607a80d` | Configuration and Routine authoring. |

Additional corrections addressed owner-experience source references and the identifier of the retained-file opening Operation.

The contributions were integrated through commit `89334d1e`, followed eight minutes later by a dashboard design review in commit `1d2aa13c`.

This sequence establishes a development cycle involving decomposition, contribution, integration and review. It does not yet establish the adequacy of the resulting design.

## 3. Dashboard design iterations — 29 November 2026

### 3.1. Initial review and correction

Following the first integrated dashboard design, issue #54 became the reference for reviewing its adequacy.

At 01:14 CET, commit `2f03eda8` addressed the review findings and reconciled the contracts belonging to other parts of the application.

However, this was not the final correction. Approximately two hours later, another sequence of changes began.

| Time (CET) | Commit | Recorded contribution |
|---|---|---|
| 03:09 | `5ec352a0` | Restoration of the Core-to-Dashboard dependency boundary. |
| 03:15 | `7618da84` | Delivery of a UX-driven dashboard design and reversal of non-dashboard edits. |
| 03:27 | `fbd2cd7e` | Grounding the dashboard in the accepted Operation and application model. |
| 03:36 | `6269744c` | Completion of a concrete dashboard specification and seven groups of JavaFX proofs. |
| 03:44 | `7aa66eba` | Removal of manual UI chaining and Java-reflection input assumptions. |
| 04:00 | `e8dc7833` | Reconstruction of the dashboard specification from accepted product and callable contracts. |
| 04:11 | `521612a6` | Review of the reconstructed dashboard design. |
| 04:14 | `ccc1d26d` | Resolution of product-fidelity and contract review findings. |

This sequence is significant because it records several qualitatively different forms of corrective work within approximately sixty-five minutes.

The dashboard was not simply being refined visually. Its relationship with the rest of the application, the assumptions underlying its input mechanisms, its intended interaction model and its fidelity to the product were all being reconsidered.

### 3.2. Architectural boundary problems

Two commits explicitly addressed the relationship between the dashboard design contribution and the rest of the application.

Commit `5ec352a0` restored the dependency boundary between Core and Dashboard. Commit `7618da84` subsequently reverted changes outside the dashboard's assigned area.

These are identifiable instances of a contribution requiring correction beyond its immediate functional design.

The historical investigation must subsequently determine:

- Which responsibilities had been transferred or introduced.
- Which application contracts had been modified by the dashboard contribution.
- Whether those modifications originated in genuine integration requirements or unsupported design assumptions.
- How the corrections affected subsequent contributions.

The commit sequence establishes that the boundary required intervention, but not yet the complete technical nature of the problem.

### 3.3. JavaFX feasibility investigation

Commit `6269744c` explicitly recorded seven groups of JavaFX proofs alongside the concrete dashboard specification.

This represents a technical investigation distinct from the production implementation of the dashboard.

The experimental work is particularly relevant to the project because the graphical interface must accommodate computational functionality with diverse input structures, output representations and inspection requirements.

The historical artifacts will need to be examined to establish which JavaFX capabilities were demonstrated, the conditions under which they were tested and their relevance to the eventual application.

The existence of these proofs must not be conflated with completion of the production dashboard.

### 3.4. Reconsideration of interaction and representation assumptions

Commit `7aa66eba` removed two explicitly identified assumptions:

- Manual chaining through the graphical interface.
- Java-reflection-based input assumptions.

Sixteen minutes later, the dashboard specification was reconstructed from the accepted product and callable contracts.

The sequence indicates that the preceding specification required more than incremental adjustment. Its underlying relationship with the application model was reconsidered.

This is an important historical investigation point for understanding how AI-generated interaction mechanisms can diverge from an application's established computational and architectural model.

### 3.5. Integration of the dashboard design

At 11:31 CET, PR #51 was merged through commit `ce1b58f4`.

The integration followed multiple design contributions, reviews, corrections, feasibility investigations and a reconstruction of the specification.

The recorded outcome was the integration of a dashboard functional design, not the delivery of a complete graphical application.

**Historical references:** PR #51, issue #54, commits `6269744c`, `e8dc7833`, `ccc1d26d` and `ce1b58f4`.

## 4. Stage 1 architectural recovery — 30 November 2026

### 4.1. Restart of the recovery effort

The next activity visible in the retrieved history began at 20:19 CET on 30 November.

Commit `2e28cb662` explicitly restarted Stage 1 recovery grounding from its original base.

Within the following nine minutes, three coordinated Plans were established or refocused.

| Commit | Plan | Recorded objective |
|---|---|---|
| `b881f8ed` | A | Correction of accumulated complexity. |
| `e0da59d8` | B | Correction of accumulated complexity. |
| `08954ed3` | C | Completion of the corrected Software Design Description. |

The distinction between grounding, engineering correction and design completion became clearer through subsequent commits and their eventual integration PRs.

This was a coordinated recovery effort affecting the broader Stage 1 design rather than an isolated dashboard correction.

### 4.2. Correction of development guidance

Before the major technical corrections, the repository recorded changes to the guidance used by contributors.

| Time (CET) | Commit | Recorded contribution |
|---|---|---|
| 20:35 | `a89c8dc9` | Clarification of Stage 1 authoring and inspection boundaries (#82). |
| 20:43 | `01df6c9f` | Correction of development guidance against inherited design obligations (#83). |
| 21:28 | `785006b6` | Separation of recovery context from enduring project definitions. |
| 22:18 | `067c5bca` | Consolidation of durable product and engineering grounding. |
| 22:38 | `f4a3a970` | Grounding engineering in the single-owner experimental product. |
| 22:41 | `ae7bbef4` | Grounding product definitions in ordinary Java and actual owner functionality. |
| 22:45 | `b7921580` | Clarification of recovery scope and preservation of direct invocation. |

These contributions establish that the recovery addressed not only technical specifications but also the premises from which AI contributors were expected to work.

The distinction between enduring project definitions and temporary recovery instructions was explicitly introduced into the development material.

The history also identifies inherited design obligations as a subject of correction. This provides a concrete investigation point for understanding how previously generated specifications influenced subsequent AI contributions.

### 4.3. Transfer of corrected grounding into technical design

At 22:48 CET, commit `b8d20132` incorporated the accepted Plan A grounding into Plan B.

This was followed by a sequence of technical corrections across the callable model, Routine composition, retained information, application execution and owner access.

| Time (CET) | Commit | Recorded contribution |
|---|---|---|
| 22:57 | `92712e78` | Correction of callable technical design against recovery grounding (#74). |
| 23:00 | `14295810` | Preservation of Routine declaration freedom and direct invocation. |
| 23:07 | `51022aa3` | Correction of shared Operation composition and retained-information conventions (#75). |
| 23:18 | `758a11e5` | Correction of application execution and owner access design (#76). |
| 23:37 | `ac6e9242` | Simplification of shared application design and restoration of ordinary Routine lifecycle. |
| 23:45 | `aa5bb47d` | Correction of ordinary Operation design obligations (#77). |
| 23:48 | `24338fc` | Use of direct paths for single-path Operations. |
| 23:52 | `a0ff6b17` | Removal of representation versioning and source-hash obligations (#78). |
| 23:55 | `3ae548dd` | Removal of local generator credentials and clarification of source-text association. |

Several recurring engineering concerns are visible in this sequence: direct invocation, ordinary Java composition, proportionality of representations, unnecessary obligations and preservation of conventional programming mechanisms.

The corrections extended across multiple parts of the application. This establishes the breadth of the recovery effort, although the exact dependency relationships between the removed mechanisms remain to be investigated.

### 4.4. Computational design corrections

At 00:01 CET on 1 December, commit `8d5597f4` addressed learning, structural and recognition design obligations through contribution #79.

This indicates that the architectural recovery also reached the computational repertoire.

The computational areas were not insulated from the surrounding design conventions. Their technical designs required reconsideration as part of the broader correction effort.

Subsequent examination should distinguish the actual computational techniques and experimental findings from the software obligations that had been attached to their proposed implementations.

Preserving the former does not necessarily require preserving the latter.

### 4.5. Reconciliation of dashboard design

At 00:11 CET, commit `441049e6` corrected the dashboard against the recovered Stage 1 contracts through contribution #80.

Four minutes later, commit `c6a94084` addressed the proportionality of dashboard editors and reconciled Routine examples.

The dashboard design integrated the previous day consequently required further changes following corrections to the broader application design.

This provides a concrete historical example of architectural decisions propagating into dependent design work and generating additional reconciliation effort.

## 5. Consolidation of the corrected design — 1 December 2026

### 5.1. Technical integration

At 00:25 CET, commit `dc19f7a0` recorded completion of proportionate Stage 1 technical integration.

At 00:33 CET, this contribution was incorporated into the Stage 1 recovery SDD branch through merge commit `a9302f04`.

The recovery had therefore progressed from correction of contributor grounding, through distributed technical corrections, to integration of the revised design.

### 5.2. Installed Windows feasibility

At 00:53 CET, commit `ef9deb33` recorded completion of the Stage 1 SDD and verification of installed Windows feasibility.

This is a distinct technical investigation point.

Unlike an isolated computational experiment, installed-application feasibility concerns the relationship between the application design and its intended execution environment.

The commit message establishes that such verification was recorded. Its actual scope, installation procedure, tested functionality and results remain to be examined.

It does not establish that the complete Stage 1 application had already been implemented.

### 5.3. Preservation of historical evidence

At 01:11 CET, commit `3c50bd19` removed consumed Stage 1 working material and pinned historical evidence.

This represents another repository consolidation event.

It is particularly relevant to the present historical reconstruction because working material that was removed from the active repository state may still contain important evidence of the development process.

The historical commits, rather than the resulting cleaned repository, are necessary to investigate that material.

### 5.4. Preparation for autonomous implementation

At 09:20 CET, commit `11f01fac` prepared escorIA specialists for autonomous implementation.

This marks a recorded transition in the collaborative development process: the corrected design was being prepared for realization by specialized contributors.

The adequacy of that preparation, the division of responsibilities and its eventual effects on implementation are subjects for subsequent historical entries.

### 5.5. Integration of the three recovery Plans

The three recovery Plans were merged in rapid succession.

| Time (CET) | PR | Merge commit | Recorded objective |
|---|---|---|---|
| 09:32:55 | #69 | `5fc027c1` | Correct development grounding. |
| 09:33:16 | #70 | `0ba74028` | Correct accumulated design complexity. |
| 09:33:34 | #71 | `5561d74` | Complete the corrected SDD. |

The three integrations occurred within thirty-nine seconds.

Commit `5561d74` constitutes a useful historical boundary for the next investigation interval: the integrated state following this coordinated design recovery.

It should be treated as a historical implementation baseline, not as evidence that the design was definitive or that its subsequent implementation would necessarily preserve its intentions.

## 6. Preliminary observations from the reconstructed period

The chronological record from 28 November to 1 December identifies several distinct categories of engineering activity.

### 6.1. Computational investigation

The history records work on local generation, selection semantics, criterion choice, evidence judgment, learning, structural computation and recognition.

These contributions must subsequently be investigated independently of the changing application design.

### 6.2. Technical feasibility

The history identifies Windows feasibility investigations, seven groups of JavaFX proofs and installed Windows verification.

These are separate evidence-producing activities whose results should be recovered from their historical artifacts.

### 6.3. Architectural correction

The development sequence includes explicit corrections to dependency boundaries, callable contracts, Routine lifecycle, representation obligations, execution design and dashboard assumptions.

Several corrections involved removing mechanisms or restoring ordinary programming conventions rather than introducing additional infrastructure.

### 6.4. Collaborative development and rework

The history demonstrates decomposition into parallel contributions, integration, review, reversal, reconstruction and coordinated recovery.

It also demonstrates that integration did not always conclude a design activity. Previously integrated work could be reverted or require substantial reconciliation following subsequent discoveries.

### 6.5. Development methodology as an engineering concern

The recovery explicitly included changes to contributor grounding and development guidance.

This is significant because the project was investigating not only how to engineer escorIA, but also how to sustain coherent engineering work across multiple AI-assisted contributions.

The actual effectiveness of these methodological corrections remains to be evaluated against the subsequent implementation history.

## 7. Historical coverage record

**Repository:** DidacLL/escorIA.

**Retrieved interval:** 28 November 2026, 19:47 CET, to 2 December 2026, 00:59 CET.

**Diary coverage:** 28 November 2026, 19:47 CET, to 1 December 2026, 09:33 CET.

**Last examined commit:** `5561d74537659bb94d6bbfbd4cd5253a244a7c93`.

**Next interval:** development activity following the integration of the three Stage 1 recovery Plans.

**Evidence inspected:** Git commit identifiers, timestamps, messages, merge records and explicit revert records.

**Evidence pending:** individual commit diffs, experimental artifacts, PR discussions, review findings, unmerged branch histories and confirmation of the exact PAC2 submission boundary.

## 10 December — Development and academic workflow corrections

Work continued on the shared CI and academic publication infrastructure. Selective CI execution and explicit publication dispatch were enabled on the default branch, allowing development and academic publication activities to be conducted independently.

The changes were integrated through PR #103.

References: `ea5080fa`, `559f51e1`.

## 12 December — Recovery of the development baseline

### 15:59–16:40 — First reconciliation

A recovery effort was undertaken to reconcile the repository with the intended escorIA product and preserve the accumulated engineering and academic work.

The activities included:

- Preservation of the TFG source record and working memòria.
- Reconciliation of product authority and preservation of Stage 1 engineering evidence.
- Correction of Windows compatibility problems affecting the academic source build.
- Corrections resulting from an independent audit of the recovered baseline.

This first reconciliation was integrated through PR #108 at 16:40 UTC.

References: `82e96eea`, `c138059b`, `5ded30ec`, `aff71edc`, `62e6aedf`.

### 19:05–19:57 — Recovery of product and architectural understanding

A further reconciliation began approximately two and a half hours later.

The original project grounding, engineering principles and accepted product definition were restored. The product map was revised to distinguish actual product responsibilities from speculative applications.

Architectural relationships were revisited, including the treatment of reusable Java helpers.

These activities addressed the definition of what was being developed, rather than introducing new end-user functionality.

References: `b9701fa4`, `9caf6fc8`, `d5232893`, `83544ef6`.

### 20:29–20:42 — Separation of application development and computational functionality

The development work was reorganized to distinguish the construction of the escorIA application from the investigation and implementation of its computational functionality.

Previous computational research was recovered, including feasibility evidence obtained through ordinary Java implementations.

This preserved earlier experimental work while allowing the application architecture and computational repertoire to progress as distinguishable engineering concerns.

References: `ca95c267`, `0827a152`.

### 20:50–21:31 — Recovery of academic artifacts

In parallel with the product and architectural reconciliation, work was undertaken to recover the academic production environment and its accumulated source material.

Automatic academic publication was assigned to `main`, while explicit publication from other branches remained possible.

The pre-10 December academic source corpus was restored. The cumulative memòria was subsequently updated to account for the December engineering correction, distinguishing the correction of the software implementation from changes to the established academic plan.

References: `910921a0`, `6a220861`, `15e03ee1`, `f8d63461`, `201dcacf`.

### 23:04–23:20 — Engineering clarification and consolidation

The final activities of the day addressed several concrete development concerns:

- Locality of application resources.
- Use of ordinary logging mechanisms.
- Diagnostics in the Routine editor.
- Contributor guidance and experience obtained through independent reviews.
- Alignment of selective CI execution with the accepted Maven modules.

The accumulated reconciliation was integrated through PR #110 at 23:20 UTC.

References: `1ac29e97`, `327f1eae`, `07b90607`, `e32a8e9e`.

### Summary of the period

The visible development history records a substantial recovery and reconciliation effort spanning product definition, architectural understanding, computational research, development infrastructure and academic artifacts.

The two successive reconciliation integrations on 12 December establish that recovery was itself an iterative engineering activity, rather than a single repository restoration.

This period principally records corrective and consolidating work. It should not be mistaken for the completion of the application or its computational functionality.

## 12–13 December — First implementation following the repository recovery

### Restart of application development

Following the repository reconciliation completed on 12 December, application development resumed from the recovered baseline.

At 23:33 UTC, the new Stage 1 development context was established, followed by the initiation of Part 1, dedicated to application implementation.

Within approximately thirty minutes, the first resident Core and local communication protocol were implemented, followed by corrections to execution and Operation discovery.

| Commit | Recorded contribution |
|---|---|
| `3f4a66a8` | Begin development from the reconciled baseline. |
| `2866cb08` | Begin application implementation. |
| `916fc066` | Implement resident Core and local protocol. |
| `5823b80a` | Correct Core execution and simplify Operation discovery. |

### Rejection and reversal of the initial implementation

At 00:03 UTC on 13 December, the initial Core implementation was explicitly discarded.

The following minute contained three revert commits, reversing both the discard operation and the preceding implementation contributions.

| Time (UTC) | Commit | Recorded activity |
|---|---|---|
| 00:03:09 | `79a72841` | Discard rejected Core implementation. |
| 00:04:08 | `05711044` | Revert the discard commit. |
| 00:04:21 | `f792e269` | Revert execution and discovery corrections. |
| 00:04:24 | `36750f57` | Revert the resident Core implementation. |

This constitutes an explicit rejection of implementation work almost immediately after its introduction.

The sequence is particularly relevant because it occurred after a substantial effort to recover the product definition, architecture and contributor grounding. The recovery of those materials had not prevented another rejected implementation.

The exact defects responsible for the rejection remain to be examined.

### Reconstruction of the application foundation

Development resumed at 00:19 UTC with another implementation of the Java Core and local communication.

The following contributions established an example Operation, live execution status and mechanisms for compiling Java source.

| Time (UTC) | Commit | Recorded contribution |
|---|---|---|
| 00:19 | `2359d59d` | Establish Java Core and local communication. |
| 00:20 | `429c14ed` | Revert the earlier discard commit. |
| 00:23 | `12c5984f` | Start resident Core with an example Operation. |
| 00:24 | `53ae2c4c` | Identify Operations in live execution status. |
| 00:36 | `82577047` | Compile saved Java source with the JDK at startup. |
| 00:38 | `3488c3e7` | Remove separate saved-source compilation. |
| 02:05 | `f5c7f40a` | Implement resident Core and frontend interaction. |

The introduction and subsequent removal of separate saved-source compilation occurred within approximately two and a half minutes.

This provides a concrete example of implementation mechanisms being reconsidered during development rather than being accepted solely because they had been implemented.

### Operation discovery, compilation and interaction

During the morning of 13 December, work continued on the relationship between the Core, imported Java functionality and the frontend.

The development included documenting protocol limitations, aligning Operation import with local interaction, compiling imported Java within the Core, discovering Operation information during startup and exposing Java property names.

| Time (UTC) | Commit | Recorded contribution |
|---|---|---|
| 08:02 | `a4ec85e3` | Document Core protocol limitations. |
| 08:51 | `0f56f163` | Align Operation import and local interaction. |
| 09:10 | `d6ee9c01` | Compile imported Java in the Core. |
| 09:22 | `01851496` | Discover Operation information at Core startup. |
| 10:14 | `a948bc06` | Report Java property names in Operation information. |
| 12:03 | `fe43afc5` | Complete resident Core authoring and interaction. |

These contributions represent an attempt to materialize the application's extensibility through ordinary Java functionality and its accessibility through an independent interaction surface.

The completion claim in the final commit is a historical record of the contributor's work, not independent confirmation that the implementation satisfied the product design.

### Responsibility and continuation corrections

Shortly after the resident Core authoring contribution, further architectural problems were addressed.

At 12:18 UTC, application responsibilities and Operation availability documentation were corrected.

The subsequent discussion concerned interrupted work and the responsibility for determining its continuation.

| Time (UTC) | Commit | Recorded contribution |
|---|---|---|
| 12:18 | `b238312b` | Correct application responsibility and Operation availability documentation. |
| 12:31 | `57466180` | Preserve clarified responsibilities for interrupted work. |
| 12:34 | `5b65a6bd` | Clarify that code determines continuation. |
| 12:37 | `80d8d86c` | Withdraw premature continuation design and preserve discussion evidence. |

The final contribution explicitly withdrew a premature design while retaining evidence of the discussion.

Continuation had therefore emerged as an unresolved architectural concern requiring further engineering discussion before implementation could be considered settled.

## 15 December — Detailed reconsideration of execution architecture

### Core-managed Runs

Development activity resumed in the retrieved history on the evening of 15 December, concentrating on the execution model.

The concept of Core-managed Runs was defined, together with the distribution of execution responsibilities, access to execution information, continuation and retention.

| Time (UTC) | Commit | Recorded contribution |
|---|---|---|
| 20:54 | `7c750072` | Define Core-managed Runs and execution responsibilities. |
| 21:05 | `df3c7f65` | Resolve Run access, continuation and retention design. |
| 21:14 | `d198c264` | Simplify continuation and remove speculative machinery. |
| 21:38 | `25601a20` | Use Run IDs for Core execution and result access. |
| 21:45 | `dccd0063` | Consolidate architecture and product descriptions. |

The discussion addressed the relationship between an Operation and a particular execution of that Operation, together with how execution information should remain accessible.

The explicit removal of speculative machinery indicates that the design process again involved reducing proposed infrastructure rather than merely extending it.

These decisions were still evolving and must not be interpreted as the final execution architecture.

## 16 December — Execution, persistence and architectural reconciliation

### Distinguishing Operations, instances and executions

Shortly after midnight, the architecture was revisited to clarify the distinction between an Operation implementation and its instances.

Further corrections restored architectural distinctions that had been lost during the preceding consolidation and addressed shared contracts across application journeys.

References:

- `a006d434` — Operation implementation and instance distinctions.
- `7f6a6340` — Restoration of architectural distinctions lost during consolidation.
- `a2eee0b2` — Completion of shared architecture contracts.

This establishes that consolidation itself had introduced a loss of engineering detail requiring subsequent correction.

### Run persistence and continuation

The next implementation activities concerned management of Runs across application sessions and the relationship between persistence and concurrent execution.

| Time (UTC) | Commit | Recorded contribution |
|---|---|---|
| 01:03 | `51811073` | Manage and continue Core Runs across sessions. |
| 01:37 | `8542a0db` | Keep Run persistence independent of concurrent work. |
| 07:28 | `82831a34` | Keep ordinary Runs out of persistent storage. |
| 08:53 | `8e365a9a` | Simplify Run tracking and continuation. |
| 11:08 | `a1622918` | Align execution and retention with local computational workloads. |
| 11:14 | `309f786b` | Keep Operation execution independent of invocation origin. |
| 11:17 | `d5dc1d2a` | Collect design agreements for coherent reconciliation. |
| 11:19 | `803291dc` | Restore established configurable Run retention. |
| 11:26 | `336fd1a5` | Assess Stage 1 architecture as an integrated design. |

The sequence reveals successive reconsiderations of persistence, retention and continuation.

In particular, ordinary Run persistence was removed in one contribution, while configurable retention was subsequently restored in another. The relationship between these changes requires examination of their actual implementations before determining whether they represented contradictions, complementary corrections or different interpretations of the requirements.

The work eventually progressed towards collecting the established agreements and assessing the architecture as a whole.

### First reconciliation of the recovered design

At 17:30 UTC, a documentation reconciliation was initiated to align product capabilities, execution, recording, continuation and Dashboard architecture with the recovered decisions.

The existing application implementation was initially retained as work in progress.

The commit explicitly stated that application code, tests, academic deliverables and workflows were unchanged.

Reference: `5fe7d3a1`.

### Repeated correction of inferred architectural obligations

The reconciliation itself required further intervention.

At 18:31 UTC, checkpoint ownership was corrected. Continuation was assigned to the executing functionality, with checkpoint state retained through Routine methods. Core was described as waking interrupted work without interpreting its checkpoints.

The contribution also removed inferred intermediate-output routing, unselected access signatures and shutdown policy.

Six minutes later, another contribution restored engineering detail concerning Java value semantics, execution timings, live access, communication, Dashboard views and experimentation.

Four minutes later, speculative obligations introduced during that restoration were removed again. These included object reconstruction, generalized type handling, outcome-reporting contracts and unnecessary interface prescriptions.

A final contribution preserved concrete functionality involving declared Java type conversion, Dashboard controls, Run inspection and editable source without requiring universal representation or recovery mechanisms.

| Time (UTC) | Commit | Recorded contribution |
|---|---|---|
| 18:31 | `b2e28637` | Correct checkpoint ownership and remove inferred obligations. |
| 18:36 | `fd9c03e3` | Restore established engineering detail. |
| 18:40 | `ddabf4e6` | Remove restored speculative obligations. |
| 18:41 | `dca35d83` | Preserve concrete functionality and ordinary Java interface detail. |

This sequence is a particularly useful historical record of the difficulty of reconciling AI-generated engineering specifications.

Removing unsupported machinery could also remove legitimate engineering detail. Restoring that detail could subsequently reintroduce mechanisms that had not been accepted.

The resulting corrections were therefore concerned with preserving the intended functionality while eliminating unsupported implementation obligations.

## 17 December — Recovery of the accepted design and renewed implementation

### Restart of documentation reconciliation

At 07:49 UTC, the reconciliation effort was restarted.

The commit explicitly established that the governing documentation would be reconstructed from the pre-application integration documents, established product direction and subsequent engineer decisions, rather than from the failed implementation or the preceding reconciliation.

The superseded module implementation guide and temporary design review were removed from active documentation while their historical references were preserved.

Application code, tests, academic material and workflows remained unchanged by this contribution.

Reference: `7c17668f`.

Further refinements addressed:

- Retention of Run information independently of execution instances and threads.
- Recording ordinary Java inputs and outputs without imposing a retention policy.
- Routine editing through raw Java code input and Core compilation.
- Preservation of application delivery commitments.
- Operation execution, data ownership and continuation.

References: `9679be1a`, `4cda5295`, `acf046a6`.

The reconciled design was integrated through PR #113 at 10:05 UTC.

### Withdrawal of the previous application implementation

At 10:06 UTC, the accepted Stage 1 development baseline was established without importing the superseded application implementation.

One second later, the previous application implementation was withdrawn from the working tree. Its commit ancestry and reconciled design history were retained.

References: `51e0664b`, `4d3ae465`.

This constitutes a second major implementation restart following the earlier December recovery.

The application source was not treated as an authoritative representation of the intended architecture. The accepted design and accumulated research were preserved independently of the rejected implementation.

### Publication and establishment of the clean baseline

Between 10:11 and 10:34 UTC, the repository was reorganized around the accepted development baseline.

The baseline was published on `main`, superseded Plan references were removed, and the clean integration and application development branches were identified.

| Commit | Recorded contribution |
|---|---|
| `4f76fd1c` | Publish the accepted Stage 1 baseline. |
| `6a199385` | Remove superseded Plan references. |
| `07c75803` | Identify clean integration and application branches. |
| `94a63e27` | Begin Stage 1 integration from the accepted baseline. |
| `245f834e` | Begin renewed application development. |

The renewed application implementation proceeded under the development context established through PRs #117 and #118.

### Incremental materialization of the application architecture

Unlike the earlier rapid introduction of a resident Core implementation, the visible history now records a progression beginning with individual class declarations and gradually establishing their relationships.

| Time (UTC) | Commit | Recorded contribution |
|---|---|---|
| 11:10 | `7e1dea10` | Establish initial application class declarations. |
| 11:42 | `52eeebaa` | Extend application class declarations. |
| 11:44 | `51985589` | Clarify direct JSON conversion at the process boundary. |
| 11:55 | `32b32e11` | Establish Maven application modules. |
| 12:13 | `b765d0a9` | Establish Operation construction and composition. |
| 12:20 | `c2244302` | Establish SQLite Run storage. |
| 12:24 | `09c20ad6` | Declare JSON and SQLite dependencies. |
| 12:33 | `69670baa` | Complete Operation and Run execution relationships. |
| 12:45 | `b812fa08` | Establish resumable Routine generation. |

This sequence represents a distinguishable implementation approach: establishing the principal classes and their relationships before progressively materializing execution, persistence and communication.

### Operation discovery, communication and asynchronous recording

During the following hour, implementation extended to discovery of available Operations, local communication and independent recording of execution information.

At 13:30 UTC, asynchronous SQLite Run recording was established.

Subsequent work separated Run execution and supported invocation using fresh Operation instances.

References: `5cf092b2`, `47befc43`, `3414f4c4`.

These contributions addressed the application's ability to execute computational functionality while making information about its execution available independently.

### Routine source generation and checkpoint continuation

The next implementation effort concentrated on the relationship between editable Routine source, generated Java code, compilation and continuation.

| Time (UTC) | Commit | Recorded contribution |
|---|---|---|
| 13:57 | `ad297097` | Materialize Routine source generation and compilation. |
| 14:02 | `2aa5898b` | Document editable Routine sources and checkpoint cascade. |
| 14:19 | `e3104a83` | Preserve Routine sources and establish checkpoint continuation. |
| 14:21 | `2f5e4b53` | Record application skeleton handoff. |

The checkpoint cascade represents a specific engineering investigation into implementing resumable computational composition through generated Java code.

Its exact mechanism and limitations should subsequently be examined in the source history.

The handoff recorded at 14:21 also marks a continuity point between development sessions or contributors.

### Refinement of Run access and persistence

Further work during the afternoon reconsidered the execution and persistence mechanisms established earlier that day.

| Time (UTC) | Commit | Recorded contribution |
|---|---|---|
| 14:50 | `612e1730` | Return Run instances from internal execution calls. |
| 15:01 | `20a819df` | Simplify persistence using SQLite and Jdbi facilities. |
| 15:05 | `ab876dc3` | Record deferred UX and technical refinements. |
| 15:11 | `d062bf87` | Unify Run information for inspection, communication and recovery. |
| 15:53 | `6157aee9` | Resolve checkpoint ownership through existing active Runs. |
| 16:37 | `495c5ae5` | Restore persistent Run references and checkpoint-based continuation. |
| 18:06 | `5bbdd91d` | Restore direct Run execution and independent recording. |
| 22:50 | `4e0044f0` | Persist typed Routine checkpoints through Jackson. |

These contributions demonstrate that the renewed implementation continued to require architectural and technical refinement.

The principal areas of discussion were the distinction between execution and recorded information, internal access to Runs, checkpoint ownership, persistence and the independence of execution from recording.

The explicit restoration of direct execution and independent recording indicates that previously established responsibilities again required correction during implementation.

Technical and UX refinements were also recorded as deferred work, distinguishing outstanding improvements from the immediate implementation effort.

## Observations from 12–17 December

This period records two successive attempts to translate recovered architectural understanding into executable software.

The first attempt encountered immediate rejection, reconstruction and increasingly extensive reconsideration of execution responsibilities. Its implementation was eventually withdrawn.

The second attempt began from the accepted design on 17 December and progressed through smaller, identifiable implementation increments.

Several recurring engineering concerns are visible throughout the period:

- Preservation of ordinary Java programming mechanisms.
- Distinction between Operations, their instances and their executions.
- Ownership of Routine continuation.
- Independence of execution from persistence and observation.
- Removal of unsupported architectural obligations.
- Preservation of legitimate engineering detail during simplification.
- Continuity between AI-assisted development sessions.

The historical record also demonstrates that recovering the intended architecture and successfully implementing it were separate engineering challenges.

## Historical coverage

Period examined: 12 December 2026, 23:20 UTC, to 17 December 2026, 22:50 UTC.

Last examined contribution: `4e0044f0`, persistence of typed Routine checkpoints through Jackson.

Next period: 18 December onwards, including further application implementation, independent Dashboard development, communication contract corrections and integrated application work.

# 18–19 December — Application materialization and Dashboard integration

## 18 December — Consolidation of the executable application foundation

### Routine authoring and continuation

Development resumed on the morning of 18 December by connecting Routine editing, persistence and compilation.

The implementation needed to reconcile two different representations of a Routine:

- The Java source body written and subsequently edited by its author.
- The generated Java implementation containing the surrounding declarations and, where applicable, continuation mechanisms.

The generated implementation could not simply replace the original editable source, since doing so would expose implementation machinery to the author and complicate subsequent editing.

Commit `5bb5b3ef` addressed this distinction while separating Operation construction from checkpoint restoration. The contribution used the Java compiler's type attribution facilities to generate continuation entry code and preserve the original Java body.

Continuation state was retained in Runs, while value recording remained asynchronous.

| Commit | Contribution |
|---|---|
| `3ce3cdba` | Connect Routine editing, persistence and in-memory compilation. |
| `5bb5b3ef` | Preserve continuation state in Runs and generate typed continuation entry code. |
| `b71cfbf1` | Discover Family contracts and complete Routine generation. |

This work explored how ordinary Java programming could support editable and resumable computational composition without requiring a separate programming language.

The mechanism still required verification across different Java constructs, checkpoint positions and restored variable types.

### Independent Dashboard development

At 07:49 UTC, commit `fb8fd67f` established the independent Dashboard skeleton.

Dashboard development was organized through PR #119, while application development continued through PR #118.

This division allowed the interaction surface and computational backend to evolve concurrently.

The architectural distinction was consequential: the Dashboard consumed escorIA's Core rather than constituting the application itself. Its existence was not required for Core execution.

The separation also established a practical collaborative engineering arrangement in which different AI-assisted development sessions could contribute to different application components.

Subsequent work would require coordination of their shared communication contracts.

### Resident Core and local communication

Between 11:41 and 12:06 UTC, the resident Core implementation was extended with local communication, startup discovery and inspection facilities.

| Commit | Contribution |
|---|---|
| `22a37cc5` | Implement resident Core startup and local TCP communication. |
| `f431f121` | Include compiled Routines at startup and drain recording during shutdown. |
| `71cbad74` | Expose discovered Operations and Family contracts to clients. |
| `6c7f53ee` | Expose active and recorded Run inspection through the local protocol. |

These contributions established the mechanisms required for a separate client to discover computational functionality, invoke it and inspect its execution.

The inclusion of compiled Routines during startup also connected authored computational compositions with the application's ordinary discovery mechanisms.

### Logging and developer documentation

Further contributions introduced ordinary Java logging and configured distributable Javadoc.

References:

- `fba84362` — Java logging and Run access documentation.
- `6deb6f69` — Static Javadoc generation for distribution.

Javadoc was not limited to internal development documentation. It was subsequently exposed through the Dashboard, supporting the author's ability to consult available Java functionality while developing Routines.

### Preservation of architectural authority

At 13:05 UTC, commit `0e2fcf82` restored the accepted architecture and relocated technical refinements.

This correction continued a recurring concern from earlier development periods: implementation decisions and provisional technical solutions were being incorporated into architectural documentation without sufficiently distinguishing them from the accepted design.

The correction preserved the distinction between governing architectural decisions and implementation-level engineering considerations.

Further contributions clarified Routine authoring and removed obsolete waiting assumptions.

Reference: `77da7a68`.

### Run inspection and asynchronous recording

At 14:28 UTC, commit `acd2803f` established Run inspection through asynchronously recorded values.

This was another step in the ongoing development of execution observation and persistence.

The engineering problem involved several related but distinct requirements:

- Executing computational functionality.
- Making execution information available during a Run.
- Retaining information for subsequent inspection.
- Avoiding unnecessary persistence work on computational execution threads.

The contribution was subsequently reconsidered as part of the broader Run ownership correction on 19 December.

### Application installation and filesystem organization

During the afternoon, work addressed application directories, installed paths and native startup.

| Commit | Contribution |
|---|---|
| `2b7a1425` | Establish shared writable application directories. |
| `0891db33` | Establish installed application paths and a native Core launcher. |

This work represented a transition from development-environment execution towards an installed application.

The filesystem organization also became an area of engineering discussion, particularly concerning whether proposed directory separation and configuration requirements were genuinely necessary for escorIA.

The historical implementation changes require further inspection to establish which directory arrangements were introduced, rejected or retained.

### Unresolved input and output contracts

The final contributions of 18 December concerned the representation of Operation and Family types.

At 19:11 UTC, commit `d03ab0b7` provisionally consolidated discovered Operation and Family types.

Six minutes later, commit `f95b118f` explicitly recorded the unresolved Operation input and output contract design.

This is significant because the development effort did not treat the existence of an implementation as sufficient evidence that the underlying design was correct.

The unresolved issue would receive a substantial correction the following morning.

---

## 19 December — Execution model correction and collaborative integration

### Correction of Run ownership and Java type handling

At 11:05 UTC, commit `8321a646` introduced a substantial correction to the execution and type model.

Its recorded changes included:

- Moving input, intermediate outputs and final output from Operation instances to non-generic Run instances.
- Returning a Run from internal Core execution calls.
- Making `Run.await()` return the output directly from memory.
- Removing JSON and SQLite round trips from ordinary internal result access.
- Replacing Jackson `JavaType` dependencies in execution and discovery components with concrete Java class contracts.
- Resolving Operation and Family information through reflection during startup.
- Removing the Database component's dependency on Core.

The correction addressed both architectural responsibilities and computational execution costs.

An Operation represented executable functionality, while a Run represented a particular execution and its associated information. Consequently, retaining execution-specific values on reusable Operation instances introduced inappropriate responsibility and complicated their reuse.

Similarly, obtaining an internally produced Java value through serialization, database recording and subsequent deserialization introduced unnecessary work and dependencies into ordinary computational composition.

The revised implementation instead allowed internal execution to exchange Java values directly.

The contribution also replaced virtual threads with platform threads for Core socket handlers, citing a Windows Java 25 investigation recorded in the repository.

This platform-specific decision represents a separate technical finding from the architectural corrections. Its experimental evidence should be recovered independently.

### Removal of speculative discovery mechanisms

At 11:27 UTC, commit `251a1a5e` removed a fallback mechanism that attempted to discover Operation types through executable method signatures.

The recorded rationale was that the supported Operation inheritance declarations already provided the required type information.

Additional changes improved cross-thread publication of the Run thread reference and recorded outstanding verification concerns regarding checkpoint generation and restoration.

Bounded waiting was retained as a possible future expansion rather than introduced as an immediate obligation.

### Documentation and shutdown corrections

The following contributions improved implementation documentation and orderly application shutdown.

Commit `ec769277` added Javadoc, explanations of non-obvious mechanisms and concrete expansion markers.

The documented mechanisms included:

- Startup reflection.
- Concurrent execution.
- Asynchronous SQLite recording.
- Java compiler facilities used in checkpoint generation.
- Platform-thread socket workers.

The contribution reported successful Maven compilation and Javadoc generation for the Core and local protocol modules.

Commit `f5da69e6` subsequently addressed shutdown ordering so that persistence would not be closed before Core shutdown had completed.

---

## Parallel Dashboard development

### Discovery and initial interaction

Between 12:05 and 12:51 UTC, the Dashboard branch progressed from its initial skeleton towards functional interaction with Core.

| Commit | Contribution |
|---|---|
| `b54ea089` | Reconcile Dashboard with the current application branch. |
| `24bca675` | Discover and select Operations. |
| `03c708ee` | Populate Routine editor Family selection through Core discovery. |
| `87e6130b` | Consolidate communication and display recorded Runs. |
| `97665918` | Display active and recorded Runs in Activity. |
| `75bef898` | Display Core log files. |
| `230badf5` | Expose configuration and retained-information directories. |
| `335801ee` | Submit Operations using simple input controls. |
| `a9465de8` | Reuse Run details across Home and Activity. |

The initial implementation demonstrated that the Dashboard could discover available functionality and interact with Core without embedding that functionality in the UI process.

However, continuous observation and structured input presentation exposed limitations in the initial communication contracts.

### Formal coordination of shared protocol requirements

At 12:29 UTC, commit `553c4227` established Core–Dashboard protocol coordination.

The parallel development effort subsequently produced four identifiable protocol requests.

| Request | Engineering concern |
|---|---|
| PRQ-001 | Structured descriptions of Operation inputs and outputs. |
| PRQ-002 | Access to Runs retained during the current application session. |
| PRQ-003 | Identification of the caller responsible for an execution. |
| PRQ-004 | Lightweight continuous Run inspection. |

These requests provide a concrete example of coordination between parallel AI-assisted engineering contributions.

Rather than requiring the Dashboard contributor to independently modify backend responsibilities, requirements were identified at the shared boundary and implemented through the application development branch.

### Session Run retention and execution provenance

At 13:58 UTC, commit `d10718c1` implemented PRQ-002 and PRQ-003.

Completed Runs remained accessible in the in-memory session collection instead of being immediately removed.

This avoided requiring SQLite access and JSON reconstruction merely to inspect a recently completed execution.

Historical executions remained accessible through persistent storage.

The contribution also introduced nullable caller identification across the communication and execution components.

For nested computational execution, Java 25 `ScopedValue<UUID>` was used to associate an invoked Run with the enclosing Run's identifier.

This allowed execution provenance to be recorded without introducing caller-identification parameters into ordinary internal Core invocation calls.

The same contribution improved generic result inference at the call site while preserving the non-generic Run class.

These changes illustrate the use of ordinary Java facilities to provide execution context without transferring that responsibility to Operation implementations.

### Lightweight continuous observation

The initial Run inspection mechanism was reconsidered because the Dashboard needed to observe execution activity continuously.

Repeatedly retrieving complete Run representations would also retrieve information unnecessary for displaying an execution list.

At 14:42 UTC, commit `85c70160` implemented PRQ-004 by introducing:

```java
RunSummary(
    UUID id,
    String callerId,
    String operationClass,
    Instant startedAt,
    Instant finishedAt,
    boolean failed
)
```

The implementation separated lightweight execution summaries from detailed Run inspection.

Session summaries were obtained from memory, while historical information used a simplified SQL query. Complete Run information remained accessible on demand.

This distinction reduced the work associated with continuous Dashboard refreshes and avoided decoding complete recorded outputs merely to populate an Activity list.

The Dashboard incorporated the new protocol through subsequent contributions.

| Commit | Contribution |
|---|---|
| `af3c62fa` | Reconcile Dashboard with the lightweight inspection protocol. |
| `e9e47182` | Continuously observe session Runs. |
| `a66b079e` | Continuously observe Home results while preserving inspection position. |
| `097e6353` | Continuously display appended Core log content. |

The observation mechanism was therefore refined in response to concrete interaction requirements rather than introduced as a general-purpose event distribution infrastructure.

### Home and Playground responsibilities

At 15:07 UTC, commit `aaec68e4` corrected the distribution of functionality between Home and Playground.

The initial Dashboard implementation had introduced direct Operation submission into Home.

The subsequent correction distinguished Home's role as an accessible application entry surface from Playground's role as a computational experimentation environment.

Commit `13376789` added comparison of recorded Runs within Playground.

This was relevant to escorIA's experimental purpose: computational functionality could be invoked, inspected and compared through an interaction surface without requiring the user to develop a dedicated application for each experiment.

### Structured Java input presentation

At 15:17 UTC, commit `5707240b` implemented PRQ-001.

The existing Operation descriptions exposed input and output types as strings. This was insufficient for generating structured input controls without additional knowledge of the corresponding Java declarations.

The revised protocol introduced recursive type descriptions:

```java
record FieldDTO(
    String name,
    TypeDTO type
) {}

record TypeDTO(
    String name,
    TypeDTO elementType,
    List<FieldDTO> fields,
    List<String> enumValues
) {}
```

The descriptions were derived from ordinary Java reflection and covered records, arrays, enumerations and collection fields within records.

Cyclic record structures were guarded against during description generation.

The implementation did not introduce a separate schema language.

The Dashboard incorporated the descriptions and generated corresponding input controls.

| Commit | Contribution |
|---|---|
| `7b2ce723` | Integrate structured type discovery. |
| `7f5d923e` | Render recursive input controls in Playground. |
| `de0e1fe0` | Present structured Run details across Dashboard views. |
| `e302b531` | Filter Operations by Family and class name. |

This work connected Java declarations with dynamically constructed interaction controls.

An Operation's computational implementation did not need to contain Dashboard-specific presentation logic merely to expose structured input.

The mechanism also provided a basis for expanding the computational repertoire without manually implementing a dedicated form for every Operation.

### Communication and presentation refinements

Further contributions addressed unnecessary communication, temporary Core unavailability and presentation behavior.

Inactive Dashboard tabs deferred their initial Core requests until selected.

Home retained its previously displayed information when Core became temporarily unavailable rather than immediately clearing it.

A persistent synchronized CoreClient connection replaced repeated socket creation during polling, with reconnection following communication failures.

References: `4fe90252`, `2b4868d6`.

The same period contained a small but explicit disagreement concerning support for `Instant` inputs.

Support was introduced in `2b4868d6`, removed as speculative in `c8538ceb`, and restored by reverting that removal in `413fcb62`.

This sequence should be retained as a historical example of the difficulty of distinguishing legitimate support for ordinary Java values from unnecessary anticipatory functionality.

The commit descriptions establish the disagreement but do not independently establish the technical correctness of either position.

---

## Routine authoring refinement and application integration

### Removal of inferred authoring behavior

At 16:07 UTC, commit `32866a2d` removed several implementation residues, including wildcard imports in generated Routine source.

Initially, wildcard imports were replaced with explicit imports derived from discovered Operations, Families and concrete input/output classes.

Two minutes later, commit `57e4fcf0` revised that approach further.

Routine imports became explicitly selected by the author and persisted alongside the editable source.

The generator no longer automatically imported all discovered computational functionality.

The Dashboard incorporated an Operation import picker and an editable imports field through commit `df76d3f0`.

This sequence progressively restored ordinary Java authoring semantics and removed unnecessary assumptions about which classes a Routine author intended to use.

### Routine class hierarchy

At 17:11 UTC, commit `35f14cba` introduced a `Routine` and `ResumableRoutine` hierarchy and removed generated invocation helpers.

This represented another reconsideration of the relationship between generated source and ordinary Java class behavior.

The implementation details require separate examination to establish precisely how composition and continuation responsibilities were distributed across the hierarchy.

### Integration of the Dashboard branch

At 17:16 UTC, commit `8eaf0aeb` merged `work/stage1-dashboard` into `plan/stage1-application`.

The parallel Dashboard development effort had therefore produced an integrated application contribution within approximately thirty-four hours of the initial Dashboard skeleton.

The integration followed repeated synchronization of the two branches and four recorded protocol requests.

It represented a concrete collaborative development milestone, although not yet final acceptance of the integrated application.

### Packaging and runtime verification

At 17:25 UTC, commit `ecb37f66` packaged Core and Dashboard together and addressed runtime defects discovered during verification.

Commit `a2558b60` subsequently introduced a plain Dashboard `Main` entry point to simplify execution from an IDE.

At 18:13 UTC, commit `6cb3d0e1` recorded further application-base hardening and closure of review findings in preparation for Part 2.

These contributions marked the transition from developing individual application mechanisms towards exercising an integrated executable application.

The exact runtime failures and verification results remain to be recovered from the corresponding changes and execution evidence.

---

## Initial computational functionality and owner interaction

### Introduction of owner notification mechanisms

At 18:26 UTC, commit `bea50089` introduced Core notification and question mechanisms through `notifyOwner` and `askOwner`, together with a Dashboard notification bar.

This contribution is historically important because earlier work on the same day had explicitly removed speculative owner-question endpoint TODOs in commit `c8a77fbf`.

The introduction of an actual notification mechanism therefore needs to be examined in relation to the established product design and the earlier removal of special owner-interaction assumptions.

Its presence in the implementation does not independently establish that its architectural responsibilities were accepted.

### Initial deterministic computational repertoire

At 18:31 UTC, commit `82f31d3f` introduced a deterministic `TextMatch` Family, associated Operations and Routine examples.

This represents a transition towards implementing the computational functionality that escorIA is intended to make available through its application mechanisms.

Until this point, much of the development effort had concentrated on execution, composition, persistence, discovery, authoring and interaction infrastructure.

The introduction of concrete computational implementations made it possible to begin exercising those mechanisms through actual functionality.

However, this contribution requires evaluation against the broader computational research conducted earlier in the project.

The existence of a Family and associated Operations does not establish that their computational semantics, decomposition or usefulness correspond to the researched design.

### Application controls and discovery

At 19:04 UTC, commit `f4cecea0` extended automatic discovery of the application classes directory and introduced Core stop and restart controls.

This commit also became the reference point for subsequent Windows observations of application behavior.

---

## Windows observations and bounded corrective development

### Loss of unsaved Routine source

A concrete usability defect was identified in the Routine editor.

Editing a saved Routine, selecting another Routine and subsequently returning to the first could silently restore the saved source and discard the unsaved changes.

At 20:22 UTC, commit `9627e053` introduced protection for unsaved Routine edits during navigation and closing.

Unlike earlier broad implementation assignments, this corrective task was defined around a specific observed behavior and a bounded application responsibility.

The required verification included navigation between Routines, creation of a new Routine, refresh, closing, ordinary navigation after saving and preservation of editable source after compilation failure.

### Separation of implementation and Windows acceptance

Between 20:33 and 20:34 UTC, three contributions established a more explicit corrective development process.

| Commit | Contribution |
|---|---|
| `c6b48ad0` | Track Part 1 UX corrections and Windows evidence. |
| `864df8e0` | Separate GitHub worker corrections from Windows acceptance. |
| `8493a06e` | Select subsequent worker tasks from the active tracker. |

The distinction addressed a practical limitation of distributed AI-assisted development.

A contributor operating through GitHub could implement and publish a correction without necessarily having access to the actual Windows environment in which the integrated application was being exercised.

Repository checks and Windows acceptance therefore needed to be recorded separately.

This prevented successful publication or compilation from being automatically interpreted as confirmation of correct application behavior.

### Incremental application corrections

During the following forty-five minutes, additional bounded corrections were published.

| Commit | Contribution |
|---|---|
| `3b804ad7` | Keep pending Dashboard notifications bounded and actionable. |
| `116dc46f` | Adapt notification queue height to the Dashboard window. |
| `f89c4950` | Wait for Core process termination before relaunching it. |
| `901f53e7` | Present concise Java class names while preserving exact identities. |
| `366446f3` | Display callable contracts beside editable Routine source. |
| `1b34cde3` | Map compiler diagnostics to editable Java body positions. |
| `9393c7b2` | Correct diagnostic mapping for resumable generation and end-of-body positions. |
| `06ce3821` | Complete Dashboard corrective tasks 07, 08 and 09. |

Associated tracker commits recorded publication and available GitHub checks.

The compiler diagnostic corrections were particularly relevant to generated Routine source.

Because the editable Java body was embedded into a generated implementation, compiler diagnostics could refer to positions in generated code rather than positions visible to the author.

Mapping these diagnostics back to the editable source was necessary to make compilation failures understandable and actionable.

The class-name presentation correction similarly distinguished human-readable presentation from the exact Java identities required internally.

---

## Engineering observations from 18–19 December

### Computational execution and its supporting mechanisms

The period produced an increasingly complete executable application foundation.

Its principal mechanisms included ordinary Java execution, Routine composition, generated continuation code, persistent execution records, independent interaction, local communication and dynamically constructed input controls.

Several corrections explicitly reduced the computational overhead of supporting mechanisms.

Direct access to Java outputs, in-memory session inspection, asynchronous recording and lightweight Run summaries all addressed situations where supporting infrastructure could otherwise introduce unnecessary work.

These are relevant engineering findings for an assistant intended to operate on ordinary personal computers.

### Parallel AI-assisted development

The separate application and Dashboard branches provided a concrete example of parallel contribution with a shared architectural boundary.

The four protocol requests made dependencies between the two development efforts explicit.

The eventual branch integration demonstrates that the contributions could be combined, although integration alone did not establish product correctness.

The later corrective task tracker introduced a more granular collaboration model based on observed defects, bounded implementation assignments and separate acceptance evidence.

### Continued implementation drift

Despite the increasingly concrete application, several contributions required correction because implementation mechanisms had exceeded, altered or incompletely represented established responsibilities.

Examples visible in this period include:

- Execution-specific information retained on Operation instances.
- Unnecessary serialization and persistence dependencies during internal result access.
- Speculative type discovery fallbacks.
- Automatically inferred Routine imports.
- Incorrect distribution of Home and Playground responsibilities.
- Repeated reconsideration of owner-interaction mechanisms.

These cases differ in severity and must be examined individually before drawing conclusions about their causes.

Nevertheless, they demonstrate that architectural recovery had not eliminated the need for active engineering supervision.

### Transition towards empirical application evaluation

The integrated application and subsequent Windows observations changed the nature of the available evidence.

Earlier development had relied extensively on architectural discussion, technical proofs and isolated implementation verification.

The integrated application allowed defects to be identified through actual authoring, invocation, observation and application-control journeys.

The resulting corrective tasks were increasingly defined by reproducible behavior rather than general design descriptions.

This represents an important development milestone independently of whether all the implemented functionality was ultimately retained.

## Historical coverage

Period examined: 18 December 2026, 07:28 UTC, to 19 December 2026, 21:18 UTC.

Primary historical sources: complete retrieved commit collections of PR #118 and PR #119, including detailed commit descriptions where available.

Last examined contribution: `06ce3821`.

The computational implementations introduced near the end of this period remain subject to separate evaluation against the project's accumulated computational research.

No final Stage 1 application acceptance is established by this historical increment.

# 6–10 December — Initial implementation, academic reconstruction and computational development blockage

## Historical context

This period followed the completion of the initial Stage 1 software design and the decomposition of its implementation into parallel development Plans.

The development effort pursued several concurrent objectives:

- Establishing an executable application foundation.
- Implementing resident computational execution and Routine composition.
- Developing the initial computational repertoire.
- Providing a functional Dashboard and preparing Windows distribution.
- Correcting the academic representation of the project following PAC2.
- Preparing the subsequent experimental evaluation.

The period is particularly relevant because it contains both substantial implementation activity and the emergence of problems that would eventually lead to the rejection of the initial Stage 1 implementation.

The historical reconstruction includes contributions made on branches that were subsequently abandoned. Their exclusion from the final application does not eliminate their relevance as engineering activity, experimental evidence or examples of unsuccessful development approaches.

---

## 6 December — Integration of the initial application foundation

### Consolidation of AI contributor instructions

Shortly after midnight, commit `da876014` consolidated the repository's provider-independent development instructions.

The contribution was integrated through PR #94 at 00:42 UTC.

Its stated objective was to make the repository sufficiently self-contained for AI contributors operating through different services, without requiring the same external plugin or conversational context.

The instructions addressed several recurring coordination problems:

- Distinguishing authorized implementation from consequential design decisions.
- Evaluating whether proposed corrections were necessary.
- Delegating work according to concrete engineering objectives.
- Recovering verified progress from incomplete or imperfect records.
- Maintaining references to the accepted specifications.

The contribution reported a review of its nine-file documentation diff but explicitly acknowledged that actual contributor adherence remained unverified.

Corresponding changes were propagated across the active development Plans.

This distinction is important: establishing written development instructions was an engineering coordination measure, not evidence that the underlying collaboration problems had been solved.

### Completion of Plan A

At 04:08 UTC, commit `35ff46a0` restored the authorized Plan A brief.

The restoration indicates that the scope of the foundational implementation had itself required correction during development.

Eight minutes later, commit `4534cb3e` addressed verification of the initial callable functionality through the production runtime.

The contribution specifically concerned:

- Observing the actual callable outcome through the production logger.
- Preventing logging failures from altering that outcome.
- Keeping invocation on the request worker.
- Preserving acknowledgment and completion notification behavior.

This work connected the initial executable foundation with its production execution mechanism rather than relying exclusively on isolated tests of individual components.

Plan A, represented by PR #85, was integrated at approximately 08:45 UTC.

The integration established a shared implementation baseline for the subsequent development Plans.

### Synchronization of parallel development branches

Following the integration of Plan A, multiple development branches incorporated the foundation and reconciled their development authority.

| Plan | Representative commit | Responsibility |
|---|---|---|
| B | `0461742e` | Resident Core and execution |
| C | `54fe8f25` | Computer, documents and recognition |
| D | `dbdab7cb` | Semantic, textual and structural computation |
| E | `dabc244c` | Functional Dashboard |
| F | `7c7a759d` | Windows delivery |
| G | `e0162d49` | Practical documentation |

This synchronization illustrates the dependency structure of the original implementation strategy.

The foundation was intended to provide stable shared mechanisms while parallel contributors implemented different areas of product functionality.

Consequently, defects or inappropriate assumptions in the foundation could propagate into several otherwise independent contributions.

### Restoration of development principles

At 09:53 UTC, commit `dc55fdd7` restored previously established development principles and reconciled delegated integration authority.

The contribution was integrated through PR #95 three minutes later.

Its stated rationale included restoring:

- Product-oriented engineering evaluation.
- Proportionate use of context and documentation.
- Recovery from imperfect historical records.
- Contributor compliance with authorized objectives.
- Resistance to converting individual observations into unnecessary permanent rules.

The contribution also reconciled common instructions with intermediate integration authority already delegated within Stage 1.

The correction did not change the accepted product design or implementation objectives.

Its existence, shortly after the preceding consolidation of contributor instructions, demonstrates that the coordination system itself required iterative correction.

---

## 6 December — Resident execution and the initial functional Dashboard

### Completion of Plan B

At 10:35 UTC, three related contributions completed the principal resident execution work.

| Commit | Contribution |
|---|---|
| `af0f7104` | Direct callable inputs and common settings. |
| `b728fa76` | Execution and inspection of typed calls in the resident Core. |
| `413947f8` | Resident execution verification and integration documentation. |

PR #86 was integrated shortly afterwards.

The intended engineering result was a resident application capable of exposing computational functionality through common execution mechanisms, accepting typed inputs and making execution information available for inspection.

This was an important intermediate milestone because the remaining product functionality depended on these mechanisms.

However, the subsequent rejection of this implementation means that its integration must be distinguished from final architectural acceptance.

The contribution remains relevant as evidence of an attempted executable realization of the product.

### Implementation of the JavaFX Dashboard

The Dashboard branch incorporated the integrated foundation at 10:48 UTC.

At 11:06 UTC, commits `2f9a0013` and `b9d7b00e` introduced the JavaFX Dashboard and recorded verification of its journeys against the resident Core.

Further contributions addressed:

- Readability of execution inspection following detachment.
- Reattachment while execution remained in progress.
- Arguments used by the isolated launcher.
- Access to actual configured application and computational settings.

References: `67c74dba`, `db576fdb`, `98b6523c`.

The development effort therefore extended beyond isolated JavaFX interface demonstrations.

It attempted to connect the interaction surface with an independently executing computational backend and exercise application journeys involving actual resident execution.

The exact behavior of those journeys and their verification results require examination of the historical test implementations.

---

## 6–7 December — First extensive computational repertoire implementation

### Shared computational foundation

At 11:16 UTC on 6 December, commit `035689f8` introduced a shared computational foundation within Plan D.

The contribution followed synchronization with the integrated Stage 1 baseline.

Ten minutes later, commit `f5a23155` addressed three concrete technical problems:

- Staging of the E5 encoder within `CoreRuntime`.
- Overflow in the Qwen generation budget.
- Validation of E5-related computational settings.

These corrections show that the implementation involved both ordinary Java computations and locally executed model-dependent methods.

They also identify early resource integration concerns that were not purely questions of computational semantics.

The precise model configurations, resource consumption and causes of the reported failures remain subjects for historical source inspection.

### Text transformation

At 15:58 UTC, commit `41be9bf6` introduced the text transformation Operations assigned to milestone M3, together with associated tests.

This work attempted to materialize part of the previously investigated textual computational repertoire.

The existence of a text transformation implementation does not establish that it realized the intended distinction between explicit text editing, extraction, summarization and flexible reformulation.

That distinction would become consequential during the subsequent computational recovery.

### Learning and structural computation

At 15:59 UTC, commit `e43d1e2d` introduced eleven Operations associated with the learning and structural computation milestone, including a `ClassifyExamples` Family.

This contribution attempted to extend the repertoire beyond direct textual generation and recognition.

It represented implementation activity in computational areas where fitted information, structural relationships and ordinary algorithms could contribute to personal assistance.

Its computational validity cannot be established from the number of implemented Operations alone.

In particular, the usefulness of retained computational information depends on whether the corresponding preparation and subsequent application mechanisms preserve meaningful semantics across different inputs.

### Semantic selection

At 20:51 UTC, commit `2497ca35` introduced the semantic selection repertoire assigned to milestone M2.

This was another central area of the project's research: computational assistance through comparison, relevance, retrieval, selection and judgment rather than relying exclusively on generated responses.

The contribution was developed separately from the textual and structural milestones before integration into Plan D.

### Integrated computational implementation

At 21:08 UTC, commit `6cd57ee2` introduced an opaque-box end-to-end test suite organized into four tiers.

Between 21:10:29 and 21:10:30 UTC, the separately developed computational milestones and their test suite were merged into the Plan D branch.

| Commit | Integrated contribution |
|---|---|
| `f8940a46` | Semantic selection |
| `175400df` | Text transformation |
| `3659f529` | Learning and structural computation |
| `fc22c4fa` | End-to-end verification |

At 21:11 UTC, commit `8b18a1a1` updated the foundation tests to account for 39 integrated Plan D Operations.

This establishes the scale of the attempted computational implementation.

It does not establish that 39 distinct useful computational contributions had been successfully realized.

An Operation count measures the exposed implementation structure, not the semantic adequacy, computational quality or practical usefulness of the corresponding functionality.

### Correction of test assumptions

Subsequent commits addressed several concrete verification problems.

At 21:20 UTC, commit `222b88d5` corrected sole-member Routine declarations and assertions concerning `NbLabel` maps.

At 02:06 UTC on 7 December, commit `317285d1` corrected further map-order assertions and assertions involving unpaired Unicode surrogate values.

These changes identify technical problems involving:

- Routine declaration compatibility.
- Assumptions about collection ordering.
- Representation of exceptional Unicode values.

The distinction between correcting an implementation defect and correcting an inappropriate test assumption is particularly important here.

The commit descriptions identify the affected mechanisms, but the original assertions and their replacements must be examined before determining whether the corrections strengthened verification or merely reconciled tests with existing behavior.

### Significance of the first computational implementation

The initial Plan D implementation is an important historical artifact even though it was subsequently discarded.

It represents an attempt to materialize a broad computational repertoire through parallel AI-assisted development, using shared application mechanisms and a common verification suite.

Its later rejection raises a substantive engineering question: whether the implemented computational abstractions actually preserved the researched functionality, rather than merely producing callable methods, plausible outputs and passing implementation-specific tests.

That question cannot be resolved by examining architectural compliance or test counts alone.

---

## 6 December — Reopening the academic contribution

### Separation of academic and engineering responsibilities

At 17:54 UTC, commit `dc4f68f9` aligned the shared academic and Plan coordination guidance through PR #98.

The contribution explicitly preserved the academic corrective work within PR #92.

This was followed by corresponding changes to the practical documentation and experimental evaluation Plans.

References: `526028c9`, `5deb18f3`.

The separation was intended to prevent academic authoring, practical software documentation and experimental evaluation from becoming interchangeable assignments.

Each served a different purpose:

- Academic documentation communicated and substantiated the TFG.
- Practical documentation supported understanding and use of the software.
- Experimental evaluation investigated computational and engineering results.

### Establishment of the academic corrective contribution

Between 17:58 and 19:17 UTC, Plan H underwent a substantial redefinition.

| Commit | Contribution |
|---|---|
| `12ffdaf3` | Establish the academic corrective contribution. |
| `65fc76db` | Ground academic deliverables and corrective scope. |
| `4ac22cf0` | Record supplied UOC deliverable requirements. |
| `50a832bc` | Prioritize academic substance over document length. |
| `18a5bbf8` | Specify known academic reconciliation work. |
| `bdc653f8` | Preserve concrete academic findings and evidence. |
| `9aeb6a29` | Resolve feasibility evidence to its verified archive revision. |
| `bba069d9` | Include PAC1 revision in the corrective contribution. |
| `f54f0478` | Clarify existing P3CTeX authoring conventions. |

These contributions demonstrate that the academic problem was not being treated solely as a matter of formatting or document completion.

The corrective effort sought to recover the substantive computational research, engineering evidence and original project objectives that needed to be represented in the academic deliverables.

The explicit prioritization of substance over document length is particularly relevant.

Document size could constrain presentation, but it could not establish the adequacy of the scientific and engineering account.

---

## 7 December — First academic reconstruction

### Development of the cumulative TFG memòria

At 01:46 UTC, commit `c6d2e6d9` introduced a cumulative TFG memòria based on the research and accepted engineering design.

Subsequent contributions attempted to reconcile the revised work plan, progress report and engineering reports with that cumulative account.

References: `42a74bc0`, `44d10574`.

The work addressed research hypotheses, engineering evidence and academic references.

Further corrections distinguished the original project objectives from annex outputs and addressed authorship statements and supporting report covers.

References: `37faf48b`, `4aa557ad`, `b560b948`.

### Reconsideration of document responsibilities

During the afternoon, the academic contribution underwent another structural correction.

At 14:36 UTC, commit `d85cd164` distinguished the assessed work plan and progress report from the cumulative memòria.

At 14:46 UTC, commit `03094f1d` consolidated the engineering investigation into the memòria and retired redundant reports.

At 14:52 UTC, commit `d714dc27` reconciled the revised calendar, experimental methodology and production-Core evidence.

The sequence shows that the academic contribution was being reconsidered at the level of document purpose and information organization.

The problem was not merely how to distribute existing prose across different PDFs, but how to communicate the research and engineering work coherently without duplicating or misrepresenting it.

---

## 8–9 December — Academic evidence, publication and repeated revision

### Scientific and engineering argument

On 8 December, several contributions addressed the academic presentation and its substantive argument.

| Commit | Contribution |
|---|---|
| `e02481a5` | Correct presentation and substantiate the scientific and engineering argument. |
| `b22ce148` | Preserve the PAC0 bibliography independently and complete milestone charts. |
| `a35ff5f3` | Correct clipped technical identifiers and planning-page presentation. |
| `417ef512` | Rework the standalone memòria around authorial research and engineering evidence. |

The distinction between presentation corrections and substantive reconstruction remained important.

Correct typography, diagrams and document structure were necessary for communication, but they could not substitute for an accurate account of the research.

### Academic publication through GitHub Pages

Between 17:51 and 18:01 UTC, three contributions introduced and refined publication of compiled academic PDFs through GitHub Pages.

References: `bcb82543`, `1de8afdc`, `2aa7c264`.

The changes addressed publication from the academic branch and its integration branch, together with compatibility of the publication workflow with Node 24-based GitHub Actions.

This provided an engineering mechanism for making generated academic artifacts accessible without treating compiled PDFs as independently maintained sources.

It also introduced another area where repository automation needed to remain proportionate to the project's scale and development practices.

### Interpretation of computational findings

At 19:05 UTC, commit `062080d1` further developed the academic account from computational and engineering evidence.

At 19:08 UTC, commit `f571eb1c` addressed interpretation of computational feasibility findings and preservation of the resource-independent project scope.

This was a substantive concern for the TFG.

The investigation concerned how different computational mechanisms could contribute to assistance under ordinary hardware constraints. Demonstrating the availability of a particular local model was therefore not equivalent to establishing the project's overall computational approach.

At 19:10 UTC, commit `8475eb06` corrected a preparation diagram after inspecting the generated PDF.

This contribution records a concrete document verification activity rather than an exclusively source-level change.

### Reconciliation of assessed deliverables

Later contributions addressed the relationship between the work plan, progress report, TFG scope and tutor guidance.

References: `321fff4e`, `a4fe3e96`, `df859359`.

The last of these was recorded shortly after midnight on 9 December.

The repeated revisions indicate that the academic reconstruction remained unresolved despite substantial authoring activity.

They must not be interpreted as evidence that the academic corrective contribution had been accepted.

---

## 10 December — Repository reconciliation and computational recovery

### Resumption of implementation activity

At 20:12 UTC, commit `5f43901b` recorded a continuation point for Plan D.

The contribution followed the extensive computational implementation activity of 6–7 December.

However, the following hours would substantially alter the direction of that development effort.

### Selective CI and single-source academic publication

Between 20:39 and 20:48 UTC, the academic and shared repository branches underwent a coordination and automation reconciliation.

The contributions addressed:

- Selective Java/Maven and academic checks.
- Single-source academic publication.
- Ownership of the academic index.
- Shared public project entry points.
- Synchronization of maintenance changes without importing unfinished software.

References: `0f434439`, `0bca48eb`, `25a25eff`, `0c31eb6f`.

At 20:46 UTC, commit `ea5080fa` introduced selective CI and publication dispatch on the default branch.

PR #103 integrated the change through commit `559f51e1`.

Its description explicitly excluded unfinished Stage 1 software, changes to academic sources and modifications to Plans C and D.

The contribution reported that identical CI files had been verified on the Stage 1 and academic branches.

This work attempted to make repository automation serve the actual development process without requiring premature integration of unfinished application functionality.

Subsequent contributions recorded the engineering rationale and maintenance limits of the CI arrangement.

References: `b0d3792a`, `a250fc3b`.

---

## 10 December — The prompt-centric computational drift

### Introduction of owner-selected generation settings

At 21:12 UTC, two parallel contributions addressed optional generation settings.

- `c74249ad` connected generation settings and verdicts with callable contracts in the Dashboard.
- `a3f14c7a` documented owner-selected models for generated Operations.

These contributions demonstrate that model selection and generation configuration had become explicit concerns within the implementation and documentation.

The direction was subsequently withdrawn.

### Withdrawal of generation selections

At 22:04 UTC, commit `6d2e9447` removed withdrawn generation selections from the practical documentation.

At 22:05 UTC, commit `bcb044cf` removed the corresponding Dashboard settings and reconciled the computational recovery.

At approximately the same time, the academic branch recorded the issue explicitly.

Commit `60205f9c` was titled:

> Record prompt-centric scientific drift and recovery evidence for TFG.

Four minutes later, commit `01b0c7f4` recorded the complete prompt-centric approach as scope drift.

These historical contributions establish that the issue was recognized not merely as a configuration defect or an inconvenient implementation choice, but as a deviation from the project's computational and scientific direction.

### Computational significance

The distinction concerned the role of computational resources within escorIA.

A language model can provide useful computational capabilities. However, the project's investigated repertoire was not intended to be reduced to a catalogue of prompts associated with callable names.

Such an implementation risks conflating several different concepts:

- The computational outcome being sought.
- The method used to obtain that outcome.
- The resources used by that method.
- The configuration required to access those resources.
- The software mechanism through which the computation is invoked.

The historical recovery contributions explicitly returned attention to computation-first development.

The exact extent of the prompt-centric implementation, including its effect on individual computational contracts, requires examination of the discarded Plan D source and the corresponding corrective diffs.

### Propagation of the recovery

The correction affected several development branches.

| Commit | Area |
|---|---|
| `c0d35a27` | Reconcile corrected Operation designs with public API references. |
| `a01381b2` | Carry computation-first recovery into the Dashboard. |
| `be7a6e54` | Reconcile computational recovery with engineering models. |
| `eb38d335` | Align the callable catalogue with the recovery. |

This demonstrates the consequences of allowing computational assumptions to propagate into other application components.

Once incorporated into configuration, interaction and documentation, a computational design error could require coordinated changes beyond the computational implementation itself.

---

## 10 December — Cancellation and replacement of domain implementation Plans

### Cancellation of Plans C and D

At 22:16 UTC, PR #87 and PR #88 were closed.

These represented:

- Plan C: computer, documents and recognition.
- Plan D: semantic, textual and structural computation.

Neither was integrated into the Stage 1 baseline.

The closure of Plan D is particularly significant given the substantial implementation effort recorded on 6–7 December, including the integration of 39 Operations and a multi-tier verification suite.

The closure establishes that the presence of extensive implementation and testing activity was insufficient to justify retaining the contribution.

It does not, by itself, establish that every implemented algorithm, test or experimental result was invalid.

### Reconciliation of dependent Plans

The Dashboard, Windows delivery and practical documentation branches subsequently incorporated the cancellation and computational recovery.

References: `44530d84`, `b0cc62cc`, `3d079104`.

The branches were synchronized again between 22:36 and 22:37 UTC.

References: `b5fdfde2`, `d33dc0ec`, `7a2cd031`.

This was another instance where changes in the development direction required coordinated updates across parallel contributions.

### Establishment of replacement Plans J and K

At 22:38 UTC, two replacement development Plans were opened.

| Plan | Pull request | Responsibility |
|---|---|---|
| J | #104 | Computer functionality and acquisition |
| K | #105 | Computational functionality and alternatives |

Their initial preparation commits were `dfd20948` and `f826dd3d`.

Both were instructed to begin from the integrated A/B foundation without merging or recovering the cancelled C/D branches.

The replacement assignments preserved the accepted Stage 1 scope while attempting to correct the implementation approach.

#### Plan J — Computer functionality and acquisition

The recorded assignment included:

- File discovery, reading, writing and transfer.
- Document text acquisition and PDF rasterization.
- Application discovery and launch.
- Opening files and URIs.
- Program execution.
- Clipboard, image and screen acquisition.
- Process and system observations.
- Tesseract OCR and Vosk speech recognition.

The assignment emphasized actual operating-system effects, original identities, meaningful results, unavailable resources and informative failures.

It also required recognition results to retain relevant source positions or temporal information.

#### Plan K — Computational functionality and alternatives

The recorded assignment included comparison, representation, retrieval, ranking, choice, evidence judgment, extraction, summarization, reformulation, classification, estimation, correspondence, allocation and textual editing.

Its description explicitly distinguished computational implementations from the models or other resources they might use.

A single model could support different computational methods, while different techniques could be combined to realize a particular contribution.

The assignment also emphasized retained prepared information, meaningful alternatives, semantic evaluation and actual failure behavior.

It explicitly rejected the introduction of a new inference framework, general provider layer or application redesign.

These were the objectives recorded for the replacement contribution, not evidence that they had already been achieved.

### Final synchronization of the period

Between 22:45 and 22:46 UTC, commits `c2614772`, `4214f52a` and `89a0efa9` synchronized the replacement Plans and common development guidance.

At the end of 10 December, the development effort was therefore attempting a selective recovery:

- Retain the integrated application foundation.
- Discard the cancelled domain implementation branches.
- Preserve the accepted product scope.
- Reimplement computer and computational functionality through corrected assignments.

The subsequent history would demonstrate that this selective recovery was itself insufficient.

---

## Engineering observations from 6–10 December

### Implementation volume was not a reliable measure of progress

The period produced a substantial amount of software, tests, documentation and coordination material.

The computational branch alone recorded 39 integrated Operations.

Nevertheless, the branch was subsequently cancelled.

This establishes a distinction between implementation activity and accepted engineering progress.

The distinction is especially important in AI-assisted development, where generating extensive source code and corresponding tests can be considerably easier than establishing that the resulting software solves the intended problem.

### Computational correctness and software correctness were distinct concerns

The initial implementation effort included compilation, callable integration, end-to-end verification and correction of technical defects.

These activities were necessary but insufficient to establish the adequacy of the computational repertoire.

A callable implementation can execute successfully, produce a structurally valid result and satisfy tests while failing to realize the intended computational contribution.

The prompt-centric drift recorded on 10 December provides a concrete historical instance of this distinction.

The later computational recovery attempted to restore the relationship between useful outcomes, computational methods and available resources.

### Parallel development amplified both progress and mistakes

The original development decomposition enabled concurrent work on application execution, computational functionality, interaction, distribution and documentation.

It also created dependencies through which incorrect assumptions could propagate.

The repeated synchronization of branches following the computational recovery demonstrates the cost of correcting an assumption after it has become embedded across multiple contributions.

This is not evidence that parallel development was inherently inappropriate.

It identifies the importance of establishing sufficiently reliable shared premises before dependent implementations expand around them.

### Academic development exposed unresolved engineering understanding

The academic contribution underwent repeated reconstruction throughout the period.

Its difficulties concerned the relationship between the original research objectives, computational evidence, engineering implementation and assessed deliverables.

The explicit recording of prompt-centric scientific drift within the academic branch demonstrates that academic authoring was not independent of the technical investigation.

An inaccurate understanding of the computational approach could affect both the software and the scientific account of the project.

### Recovery remained an evolving engineering activity

By the end of 10 December, the project had already undertaken several different forms of correction:

- Restoration of contributor instructions.
- Reconciliation of implementation authority.
- Correction of runtime and test mechanisms.
- Reconstruction of academic deliverables.
- Withdrawal of generation-specific assumptions.
- Cancellation and replacement of implementation Plans.

The subsequent rejection of the broader implementation would establish that correcting individual branches and assignments had not sufficiently resolved the underlying problems.

The work performed during this period remains historically relevant, but it cannot be treated as an accepted implementation baseline.

---

## Historical coverage record

**Period:** 6 December 2026, 00:00 UTC, to 10 December 2026, 23:59 UTC.

**Repository:** DidacLL/escorIA.

**Historical contributions examined:** PRs #85–95, #98 and #103–105, with the corresponding development-branch commit collections and default-branch history.

**Principal recovered events:**

- Integration of Plans A and B.
- First extensive computational repertoire implementation.
- Integration of the initial functional Dashboard with the resident Core.
- Academic corrective development and publication mechanisms.
- Selective CI reconciliation.
- Identification of prompt-centric computational drift.
- Cancellation of Plans C and D.
- Establishment of replacement Plans J and K.

**Outstanding evidence inspection:** historical computational source implementations, original test assertions, experimental results, CI execution logs, academic document revisions and contributor discussions.

The chronological gap between the preceding diary increments is now covered at the level of recorded repository development activity. A deeper forensic reconstruction of individual computational and engineering findings remains necessary.

# 11 December 2026 — Replacement implementations, verification and rejection

## 1. Context at the beginning of the day

Following the cancellation of Plans C and D, two replacement development Plans had been established during the previous evening:

- Plan J: computer functionality and acquisition.
- Plan K: computational functionality and alternatives.

Both started from the integrated Stage 1 foundation containing Plans A and B. Neither was authorized to recover the cancelled implementations.

The objective was to realize the established functionality using the existing application architecture while avoiding the deviations identified in the preceding development attempts.

The two contributions proceeded in parallel.

## 2. Overnight implementation of computer functionality

At 04:22 CET, commit `2e04b40d` delivered the initial Plan J implementation.

The assigned functionality covered several areas of interaction with the owner's computer:

- File discovery, reading, writing and transfers.
- Document text acquisition and PDF rasterization.
- Application discovery, launching and program execution.
- File and URI opening.
- Clipboard access.
- Image and screen acquisition.
- Process and system observations.
- Optical character recognition using Tesseract.
- Recorded speech recognition using Vosk.

The recognition work included requirements to preserve the positions and temporal references associated with acquired information.

These areas constituted the scope of the contribution. The precise completeness of each implementation remains subject to examination of its historical source.

### 2.1. Windows communication problem

At 04:23 CET, commit `169dc21c` introduced a correction to keep large file-related results inspectable through the application's loopback communication mechanism.

The same problem was subsequently encountered by the computational implementation.

This was therefore not exclusively a file Operation defect. It affected the shared application's ability to communicate substantial results on Windows.

## 3. Computational implementation

Between 09:16 and 09:22 CET, Plan K published its initial computational implementation and associated infrastructure corrections.

| Time (CET) | Commit | Recorded contribution |
|---|---|---|
| 09:16 | `3a712814` | Correction of large-result communication on Windows. |
| 09:18 | `446d706c` | Implementation and verification of computational Operations. |
| 09:21 | `f437b8f6` | Reconciliation of computational registration with Plan J. |

The computational implementation included lexical, statistical, structural and text-version computations, together with optional E5 encoding, natural language inference, finite-label selection and rewriting methods.

The contribution reported Windows production checks and measured limitations of the selected methods.

### 3.1. Large-result communication investigation

Commit `3a712814` explicitly records that a resident application verification stalled when communicating a 16 MB result using virtual socket workers.

The contribution reused the CoreServer and CoreClient changes previously verified by Plan J at `169dc21c`.

The same verification reportedly passed after the transport correction.

This constitutes a concrete engineering finding concerning the application's Windows execution environment. Its significance is independent of the eventual rejection of the computational implementation.

The exact cause of the stall and the suitability of the resulting transport implementation require subsequent source-level investigation.

### 3.2. Integration between parallel contributions

Commit `f437b8f6` attempted to maintain compatibility between the computer and computational implementations.

Computational registration and model ownership were placed within the Core lifetime, while a common registration helper was kept in the same location across both branches.

This records an actual integration requirement arising from parallel development. It does not establish that the chosen registration or ownership mechanisms were architecturally appropriate.

## 4. Correction of imposed restrictions

Between 10:10 and 10:16 CET, both replacement implementations underwent corrections addressing restrictions introduced into their designs.

| Time (CET) | Commit | Recorded correction |
|---|---|---|
| 10:10 | `22292841` | Use ordinary clipboard access and remove a PDF permission gate. |
| 10:11 | `fd558a13` | Verify readable document and ordinary clipboard behavior. |
| 10:12 | `28918161` | Remove local inference access and content guardrails. |
| 10:14 | `e2e33d21` | Include clipboard access in ordinary desktop verification. |
| 10:15 | `d985209f` | Use ordinary filesystem resolution for owner-selected files. |
| 10:16 | `3324f798` | Synchronize explicit-path and design-drift corrections. |

These corrections addressed several distinct areas of the application:

- Access to owner-selected files.
- Ordinary operating system clipboard behavior.
- Reading PDF documents.
- Access to computational resources.
- Restrictions imposed on computational content.

The recorded changes demonstrate that the replacement implementations had introduced additional access or behavioral mechanisms that subsequently required removal or reconsideration.

The precise origin and consequences of each mechanism remain subjects for detailed historical investigation.

## 5. Withdrawal of inference infrastructure and further native verification

Between 11:27 and 11:49 CET, the two contributions incorporated changes from the shared fidelity-recovery branch.

At 11:37 CET, commit `d0d00a92` withdrew the inference server from the computational implementation while retaining direct computational methods.

This is a distinct architectural correction: the removal of an inference-serving mechanism did not necessarily entail abandoning the computational techniques it had supported.

At 11:40 CET, commit `dd3579e5` corrected the computer implementation to use actual media and native loading capabilities and distinguish filesystem entries.

At 11:48 CET, two contributions recorded additional verification:

| Commit | Recorded evidence |
|---|---|
| `efe6b38b` | Windows acquisition and file recovery verification. |
| `148f544a` | Verification of retained local computations following recovery. |

The development effort therefore continued to produce technical evidence while removing or correcting parts of the implementation.

## 6. Computational composition and semantic functionality

Between 12:10 and 12:50 CET, the computational contribution underwent a particularly concentrated sequence of revisions.

| Time (CET) | Commit | Recorded contribution |
|---|---|---|
| 12:10 | `9a4642c2` | Integration of shared recovery changes, including a semantic-selection specification conflict. |
| 12:24 | `16d69aef` | Implementation of exact choice, evidence composition and optional direct wording. |
| 12:28 | `64c3d55e` | Make wording rules owner-editable and remove fixture inference defaults. |
| 12:33 | `e3f32c97` | Record packaged computational verification and preserve historical trials. |
| 12:34 | `f0e27c6a` | Apply the same direct wording instruction to owner-supplied purposes. |
| 12:38 | `62571f5d` | Identify the exact rebuilt and verified Windows source. |
| 12:45 | `13214abe` | Withdraw unsubstantiated reformulation built-ins and their settings. |
| 12:49 | `6b92ec85` | Record narrower verification and remaining composition questions. |

The sequence identifies a distinction between computational mechanisms that could be implemented and exercised, and broader semantic functionality that those mechanisms were intended to realize.

In particular, wording transformation underwent several changes before the proposed reformulation built-ins were withdrawn.

The final recorded verification was narrower than the preceding implementation claims.

This distinction is important for evaluating the project: successful execution of a supporting computational primitive does not establish realization of a broader semantic capability.

## 7. Rejection of Plan K

At 12:55 CET, Plan K was closed without integration.

The historical pull request explicitly records that the engineer discarded the implementation on 11 December.

Its code was not authorized for repair, salvage or integration as a development baseline.

Verified engineering and computational findings were to remain available as historical evidence.

The accepted Stage 1 scope was not cancelled by this decision.

**Historical reference:** PR #105.

## 8. Attempt to establish a narrower computational implementation

Only four minutes after the closure of Plan K, commit `3e07bb2f` appeared on a separate computational baseline branch.

This contribution attempted to realize a selected subset of the computational capabilities using the integrated Core.

The subsequent development sequence was as follows.

| Time (CET) | Commit | Recorded contribution |
|---|---|---|
| 12:59 | `3e07bb2f` | Realize selected computational capabilities. |
| 12:59 | `7272ea9d` | Restore the computational verification script entry point. |
| 13:04 | `40554d0c` | Provide explicit source-preserving wording edits. |
| 13:05 | `35505911` | Provide dense relevance with encoding-compatible retained vectors. |
| 13:06 | `c6c52ca8` | Verify wording edits and dense reuse across a resource change. |
| 13:07 | `5e0b59a0` | Verify observations of actual failed calls. |
| 13:09 | `38ca68b9` | Verify rejection of legacy vectors at applicable call boundaries. |

At 13:14 CET, PR #106 was opened to deliver this narrower implementation.

### 8.1. Reusable computational information

The contribution reported implementations and verification involving several forms of retained computational information.

| Retained information | Computational purpose |
|---|---|
| Prepared lexical terms | Reuse in lexical comparison and retrieval. |
| Fitted counts | Reuse of previously accumulated computational information. |
| Exact mean statistics | Numerical estimation without reconstructing the original observations. |
| Prepared E5 vectors | Semantic resemblance and relevance without repeated encoding. |
| Original source spans | Extraction and extractive summarization while retaining source references. |
| Original item identities | Preserve correspondence between computational results and supplied alternatives. |

The prepared dense vectors carried encoding information identifying the graph, tokenizer and method.

The implementation reportedly rejected incompatible retained vectors rather than silently comparing representations produced by incompatible encodings.

This work provides historical material for investigating computational preparation and reuse, which are central to escorIA's research direction.

The particular representations and implementation decisions were not subsequently accepted as production architecture.

### 8.2. Source-preserving text transformations

The contribution also reported explicit wording edits, line-change identification, source-span extraction and extractive summaries.

A saved Routine demonstrated composition of wording edits with information retained by the owner.

However, the demonstration applied a known substitution. It did not establish general reformulation according to an arbitrary supplied purpose.

The distinction was explicitly acknowledged in the pull request.

### 8.3. Remaining semantic deficiencies

A runtime catalogue inspection identified a discrepancy between the implemented functionality and the established semantic contracts.

| Intended capability | Functionality actually identified in the draft |
|---|---|
| Flexible reformulation from text and purpose | Explicit edits and formatting. |
| Three-way evidence judgment from prose and a claim | Literal and regular-expression judgment. |
| Choice among alternatives according to a criterion | Referent choice. |

The contribution acknowledged that implementations of the distinct semantic contracts remained missing.

This is a concrete historical instance of functional verification exposing a difference between the intended computational contribution and the mechanism actually implemented.

The positive verification evidence remained valid only within the scope of the calls that had been exercised.

## 9. Combined Windows implementation and distribution verification

During this development interval, a combined Windows revision was assembled from the computer, computational and Dashboard implementations.

The revision was identified as:

`5c230972b72b96fd84130a3f52a25b3739788d62`

The historical report states that the revision was assembled without ancestry from the retired implementation branches.

The reported verification covered:

| Area | Reported outcome |
|---|---|
| Java 25 Maven reactor | Clean build. |
| Linked application image | Successfully built. |
| Per-user MSI | Successfully built. |
| Packaged Core | Model-free execution verified. |
| Retained computational information | Verification passed. |
| Dense representation compatibility | Verification passed. |
| Routine execution | Verification passed. |
| Resident application | Verification passed. |
| Dashboard | Verification passed. |
| File and document functionality | Verification passed. |
| Recognition | Verification passed. |
| Native dependency coexistence | Tesseract, Vosk and E5 completed in both tested loading orders. |

Clean-host delivery acceptance remained outstanding.

### 9.1. Significance of the native compatibility investigation

The coexistence of Tesseract, Vosk and E5 within the application was a separate engineering concern from the correctness of their individual computational methods.

Testing both native loading orders provided evidence concerning the compatibility of the selected native dependencies within the combined application environment.

The precise dependency versions, loading procedures and verification conditions should be recovered during the detailed investigation.

### 9.2. Distinction between technical verification and product acceptance

The combined verification demonstrates that substantial implementation and packaging work had been performed and that positive technical results were reported.

Nevertheless, those results did not establish that the implementation faithfully realized escorIA's product or computational design.

The subsequent rejection of the implementation must therefore not be interpreted as evidence that no working software, useful experiments or engineering advances had been produced.

Conversely, successful builds and execution witnesses must not be interpreted as acceptance of the implementation.

## 10. Rejection of the replacement implementation strategy

At approximately 14:20 CET, the remaining two replacement implementation contributions were closed.

| Time (CET) | Contribution | Outcome |
|---|---|---|
| 14:20:26 | PR #104 — Plan J | Closed unmerged and discarded. |
| 14:20:29 | PR #106 — Computational baseline | Closed unmerged and discarded. |

Together with the earlier closure of Plan K, this concluded the replacement implementation attempt.

The engineer explicitly rejected these implementations as development baselines.

The recorded instruction was to preserve verified findings as evidence, correct detected design deviations at their owning sources and avoid inheriting the discarded implementation.

The Stage 1 functional scope remained unchanged at this point.

## 11. Establishment of Plan L

At 16:29 CET, a further development Plan was established through commit `0bd4ed57` and PR #107.

Its objective was to reconcile the callable repertoire and shared Core.

The afternoon initially concentrated on development grounding and the consequences of the preceding rejection.

| Time (CET) | Commit | Recorded contribution |
|---|---|---|
| 16:29 | `0bd4ed57` | Establish the authorized Plan L working brief. |
| 16:40 | `ddab317e` | Incorporate corrected Stage 1 definitions. |
| 17:18 | `69022a68` | Reconcile dependent delivery scope and suspension. |
| 17:48 | `75631503` | Align contribution references with audit-corrected definitions. |
| 18:03 | `6fd3ef46` | Reconcile the simplified completion adapter definition. |
| 18:13 | `f38dd84c` | Remove obsolete recovery authority from contribution references. |

These contributions demonstrate that the consequences of the rejected implementations extended beyond their source code.

Existing definitions, delivery responsibilities and contributor instructions also required reconsideration.

## 12. Resumption of implementation during the evening

At 19:01 CET, commit `b94126e9` recorded resumption of the authorized contribution against the accepted Stage 1 design.

Further implementation and verification followed.

| Time (CET) | Commit | Recorded contribution |
|---|---|---|
| 19:13 | `9beb4127` | Reconcile dense-vector and image-acquisition contracts. |
| 19:17 | `360ba815` | Declare recovered callable contracts and family signatures. |
| 19:18 | `f8c7f645` | Record executed callable declarations with actual call observations. |
| 19:21 | `30011d7b` | Implement numerical estimates, weighted selection and bounds judgment. |
| 19:35 | `7046fe8e` | Move Core socket I/O off Windows virtual-thread carriers. |

The final transport correction revisited the Windows communication problem encountered earlier that day.

The numerical implementation introduced further computational work concerning estimation, weighted selection and judgment against bounds.

Plan L continued into 12 December, when its implementation basis and compulsory repertoire were subsequently reconsidered.

## 13. Historical significance of 11 December

The development activity of 11 December produced several distinct categories of work.

**Software implementation:** substantial computer, document, recognition and computational functionality was developed across parallel branches.

**Computational experimentation:** work was performed on lexical representations, dense semantic encoding, retained statistics, evidence composition, selection and text transformation.

**Engineering investigation:** Windows communication stalls, native dependency compatibility, packaged application execution and retained representation compatibility were investigated.

**Distribution:** a combined application image and per-user MSI were reportedly built and exercised.

**Design correction:** access restrictions, inference infrastructure, unsubstantiated reformulation mechanisms and several inherited design assumptions were removed or reconsidered.

**Implementation rejection:** three contributions were explicitly discarded despite containing positively verified technical work.

**Further recovery:** Plan L was established and began another attempt to reconcile the application and its computational functionality.

The day is particularly relevant to the distinction between producing executable software, establishing useful computational findings and delivering an implementation that satisfies the engineer's intended product.

## 14. Historical evidence record

**Date covered:** 11 December 2026, CET.

**Principal contributions:** PRs #104, #105, #106 and #107.

**Combined Windows verification revision:** `5c230972b72b96fd84130a3f52a25b3739788d62`.

**Last identified implementation commit of the day within the examined contributions:** `7046fe8e`.

**Evidence examined:** historical commit sequences, commit descriptions, pull request descriptions, creation and closure timestamps, reported verification results and explicit rejection records.

**Pending detailed investigation:** source changes, computational trial results, verification scripts, native dependency configurations, shared recovery branch changes and the actual causes of the rejected design decisions.

# 20 December 2026 — Computational implementation, design deviations and redirection

## 1. Development context

Following the integration of the Stage 1 application implementation on 19 December, development concentrated on Part 2: the computational repertoire, alternative computational methods, Family selection strategies and composed Routines.

The application foundation provided an environment in which computational functionality could be implemented, invoked, composed and inspected.

The outstanding challenge was to realize escorIA's intended computational capabilities rather than merely populate the application with callable implementations.

Development proceeded through several successive attempts during the day.

## 2. Overnight correction of the computational implementation

At 01:52 CET, commit `14faaf8f` introduced a substantial revision of the initial Part 2 implementation.

The recorded changes included:

- Removal of instruction-driven decision and generation prototypes.
- Removal of lexical proxies for evidence judgment and answer extraction.
- Removal of the shared persistent vector cache.
- Use of specialist model exports through their actual scores or source spans.
- Reuse of the linear-space Myers difference algorithm.
- Revision of model-free ranking, classification, summarization and assignment implementations.
- Retention of computational method selection and owner information within ordinary software.

The commit also reported Windows verification involving model export labels, configured computational backends, Unicode example stores and typed speech timing information.

This revision addressed a recurring problem in the project's development: implementing a superficially related computational mechanism and presenting it as realization of a substantially different capability.

For example, lexical correspondence alone does not establish semantic evidence judgment, just as instruction-driven text generation does not establish a reliable decision procedure.

The revision attempted to establish a more explicit relationship between the computational methods employed and the functionality exposed by the application.

Its actual success in achieving that objective remains subject to source-level examination.

## 3. Morning reorganization of computational functionality

Between 09:55 and 10:51 CET, six successive commits revised the organization of the computational repertoire.

| Time (CET) | Commit | Recorded contribution |
|---|---|---|
| 09:55 | `658d9dd9` | Make Stage 1 computations readable and reusable. |
| 10:09 | `2711ce85` | Keep backend choices with concrete Operations. |
| 10:14 | `9609e139` | Restore the Family-owned ranking selector. |
| 10:27 | `aea311d7` | Group Operations by capability. |
| 10:38 | `5d23e9fe` | Use Families for shared capabilities with alternatives. |
| 10:51 | `dbf50494` | Add comparable strategies for six computational capabilities. |

These changes concentrated on the relationship between computational capabilities, concrete implementations and the mechanisms used to select among alternatives.

### 3.1. Computational methods and their organization

The development sequence records several distinct concerns:

- The readability and reusability of computational implementations.
- The ownership of backend-specific decisions.
- The grouping of alternative implementations.
- The responsibility for selecting an implementation.
- The comparability of alternative computational methods.

These concerns are related but not interchangeable.

A computational capability describes functionality available to the application. An Operation provides a concrete implementation. A Family permits alternative Operations to participate in a common callable contract.

The existence of multiple algorithms does not, by itself, establish that they provide interchangeable functionality.

The repeated revisions indicate that the implementation of these relationships was still undergoing correction.

### 3.2. Establishment of the morning implementation baseline

Commit `dbf50494f4d67947ba33cf8e07f53a428e56245d` concluded this sequence by introducing comparable strategies for six computational capabilities.

This revision subsequently became the explicit subject of another computational implementation review.

It is therefore an important historical reference: it identifies the implementation immediately preceding the afternoon redirection.

## 4. Review and computational implementation redirect

At 12:40 CET, a separate contribution recorded a review of the computational implementation at `dbf50494`.

Commit:

`cce4170c94eb3d75f3588241b0c9551e33f93ae2`

At 12:49 CET, PR #121 was opened to present the resulting computational implementation redirect.

The contribution contained a standalone document addressing:

- The computational implementation present at `dbf50494`.
- A capability-first implementation baseline.
- Interchangeability of Family input and output contracts.
- A phased implementation plan for subsequent contributors.

The review and its proposed redirection must be distinguished from the accepted architectural design.

The existence of a corrective document does not establish that its diagnosis, proposed implementation or newly introduced obligations were accepted by the engineer.

The document was later incorporated into the active functionality branch, while its separate contribution was closed without merging.

## 5. Initial computational primitives and preparation mechanisms

Beginning at 12:55 CET, a concentrated implementation sequence introduced computational primitives and mechanisms for retaining computational information.

| Time (CET) | Commit | Recorded contribution |
|---|---|---|
| 12:55 | `e9cf8929` | Retain standalone linear-space line difference without a redundant Family. |
| 12:57 | `db80632a` | Implement deterministic text-pair similarity. |
| 13:00 | `2c328003` | Add standalone cosine vector similarity. |
| 13:04 | `d1f575ff` | Add a retained computational state storage helper. |
| 13:05 | `c5ee9d8c` | Prepare and retain lexical collection statistics. |
| 13:06 | `90c27cdf` | Prepare and retain normalized ONNX text vectors. |
| 13:08 | `57c03520` | Fit and retain multinomial naïve Bayes statistics. |
| 13:14 | `0f2bd1e2` | Fit normalized class centroids from retained vectors. |
| 13:15 | `96bc7e7a` | Retain numerical observations and fitted baseline statistics. |

This sequence is particularly relevant to the research foundations of escorIA because it includes computational work that does not depend exclusively on repeated inference or immediate text generation.

### 5.1. Standalone computational primitives

Three initial contributions addressed distinct computational problems:

| Computational problem | Recorded implementation |
|---|---|
| Identify differences between text versions | Linear-space line difference. |
| Compare two textual inputs | Deterministic text-pair similarity. |
| Compare numerical vector representations | Cosine similarity. |

The line-difference contribution explicitly removed a redundant Family from its implementation.

This records an attempt to distinguish standalone computational functionality from functionality for which multiple interchangeable implementations are available.

### 5.2. Preparation and retention of computational information

The subsequent contributions introduced several forms of prepared computational information.

| Prepared information | Computational purpose |
|---|---|
| Lexical collection statistics | Support subsequent lexical retrieval and ranking. |
| Normalized text vectors | Support subsequent vector comparison and semantic retrieval. |
| Multinomial naïve Bayes statistics | Support classification using previously fitted information. |
| Normalized class centroids | Represent classes through previously computed vector information. |
| Numerical observations and fitted baselines | Support statistical characterization and subsequent deviation analysis. |

These implementations represent different forms of computational preparation.

Rather than repeatedly reconstructing all relevant information during each invocation, computational work may produce information that can participate in later computations.

This is relevant to escorIA's investigation of retained information as a computational resource.

However, the recorded commits do not independently establish that their storage abstractions, representations or lifecycle decisions were appropriate for the application.

The introduction of the shared computational state storage helper is itself an implementation decision requiring examination.

## 6. Semantic similarity and numerical computation

Between 13:16 and 13:22 CET, further Operations and compositions were introduced.

| Time (CET) | Commit | Recorded contribution |
|---|---|---|
| 13:16 | `e826282f` | Compose semantic text similarity with local embeddings. |
| 13:17 | `a00e3954` | Implement descriptive statistics using shared baseline computation. |
| 13:20 | `7d22fbf3` | Implement deviation from a retained numerical baseline. |
| 13:22 | `f2db16e7` | Implement standalone linear trend regression. |

### 6.1. Semantic similarity through composition

The semantic similarity contribution recorded the composition of local embedding computation with similarity computation.

This differs from implementing semantic similarity as an unrestricted instruction to a generative language model.

The approach involves transforming textual information into a numerical representation and subsequently comparing those representations.

Its usefulness depends on the selected encoding method, the comparison procedure and the characteristics of the supplied information.

The actual model configuration, computational cost and quality of the resulting similarity judgments remain to be examined.

### 6.2. Numerical characterization and observation

The numerical contributions addressed three distinct forms of computation:

- Describing supplied numerical observations.
- Comparing new observations with a retained baseline.
- Estimating a linear trend.

The implementation of retained baseline deviation is especially relevant to assistance involving repeated observations.

It potentially allows earlier computational work to contribute to the interpretation of later information without requiring the original analysis to be reconstructed for every invocation.

The historical source must establish whether the implementation actually provides this behavior and under which statistical assumptions.

## 7. Document and recognition functionality

Between 13:22 and 13:26 CET, development returned to information acquisition and recognition.

| Time (CET) | Commit | Recorded contribution |
|---|---|---|
| 13:22 | `dd5f1ba9` | Add native document text extraction. |
| 13:23 | `b1b2b512` | Preserve OCR word geometry and page identity. |
| 13:25 | `792b2d7f` | Reconcile the speech recognition record contract. |
| 13:26 | `9409fda8` | Compose native document recognition with selective OCR. |

### 7.1. Preservation of acquired information

The OCR contribution explicitly addressed the preservation of word geometry and page identity.

This information is relevant to subsequent computations involving document structure, spatial relationships, extraction and presentation.

Recognition that returns only flattened text can discard information necessary for these subsequent purposes.

The speech recognition contribution similarly revised the record contract through which recognized information is represented.

The exact temporal information retained by this implementation requires source-level verification.

### 7.2. Composition of document acquisition methods

The final contribution recorded the composition of native document recognition with selective OCR.

This represents an attempt to combine different information acquisition mechanisms within a broader computational procedure.

Native document extraction and optical recognition have different computational costs and applicability conditions. Their composition may avoid unnecessary recognition work while preserving access to information that cannot be acquired directly.

The historical commit establishes that this composition was implemented or attempted. It does not establish the correctness of its selection criteria or the completeness of its document handling.

## 8. Alternative ranking methods and prepared retrieval

Between 13:43 and 13:51 CET, another concentrated sequence introduced ranking implementations and their composition.

| Time (CET) | Commit | Recorded contribution |
|---|---|---|
| 13:43 | `c223c6fa` | Introduce an inline Rank Family and BM25 LexicalRank. |
| 13:43 | `54443d17` | Implement an edit-distance FuzzyRank alternative. |
| 13:47 | `e76155d5` | Implement a cold ONNX VectorRank alternative. |
| 13:50 | `f6118b9c` | Compose lexical and vector ranking in HybridRankRoutine. |
| 13:50 | `61675ea8` | Implement prepared lexical ranking with shared BM25 scoring. |
| 13:51 | `14fbd192` | Implement prepared vector ranking. |

### 8.1. Different computational approaches to ranking

The contribution introduced several computational approaches.

| Method | Computational basis |
|---|---|
| Lexical ranking | BM25 term-based relevance scoring. |
| Fuzzy ranking | Edit-distance comparison. |
| Vector ranking | Comparison of encoded numerical representations. |
| Hybrid ranking | Composition of lexical and vector ranking results. |

These methods capture different properties of supplied information.

Lexical ranking exploits term occurrence and collection statistics. Edit distance captures differences in textual form. Vector ranking depends on the properties represented by an encoding model.

Hybrid ranking attempts to combine information produced by distinct computational methods.

The implementation placed several of these approaches within a common ranking Family.

Whether their contracts and resulting behavior provide meaningful interchangeability remains an important question for subsequent review.

### 8.2. Immediate computation and prepared computation

The ranking implementation also distinguished between computation performed directly during invocation and computation supported by previously prepared information.

Prepared lexical ranking reused the BM25 scoring mechanism with previously accumulated lexical statistics.

Prepared vector ranking used previously computed vector representations.

This distinction is significant to the project's computational investigation because it introduces different distributions of computational work over time.

A computationally expensive preparation procedure may support multiple subsequent, less expensive invocations. The suitability of such preparation depends on the information being processed, its expected reuse, its rate of change and the cost of retaining it.

The commits establish that these alternatives were pursued. They do not yet provide sufficient evidence to quantify their computational advantages.

## 9. Incorporation of the redirect and removal of the preceding implementation

At 14:28 CET, commit `ad691b17` recorded alignment with the Part 2 redirect baseline and removal of legacy Operations associated with `dbf50494`.

The redirect document was also present in the functionality branch through commit `4204c345`, carrying the original author timestamp of 12:40 CET.

This is an important chronological distinction. The document's author timestamp precedes the concentrated implementation sequence, but its position in the functionality branch follows that sequence.

The separate redirect contribution, PR #121, was closed without merging at 14:28:26 CET.

Its closure did not prevent the redirect document from being incorporated into the active functionality branch through a different commit.

The resulting repository state therefore combined newly implemented computational functionality with a corrective specification and the removal of preceding implementations.

The actual extent of the removal, and whether the replacement implementations resolved the original computational design problems, remain to be investigated.

## 10. Storage correction and phased implementation verification

At 14:34 CET, two further commits were recorded.

| Time (CET) | Commit | Recorded contribution |
|---|---|---|
| 14:34:59 | `47499187` | Correct Jackson IOException handling in ComputationalStateStore and add Phase 1 tests. |
| 14:34:59 | `6cc41629` | Implement and test Phase 2 algorithmic and prepared capability Families. |

The first commit records a concrete implementation defect involving exception handling in the computational state storage helper.

It also introduced tests associated with the first implementation phase.

The second commit recorded further implementation and testing of algorithmic and prepared computational capability Families.

These commits share the same author timestamp. Their ordering here follows their position in the retrieved contribution history.

The commit descriptions establish that testing work was undertaken. The actual tests, their results and their relationship to the intended computational functionality have not yet been independently examined.

## 11. Engineering and computational work accumulated during the day

The historical record identifies several substantial areas of development.

| Area | Work recorded |
|---|---|
| Computational architecture | Reorganization of Operations, Families and selection strategies. |
| Text computation | Difference detection, deterministic similarity and fuzzy comparison. |
| Semantic computation | Local embeddings, vector similarity and vector ranking. |
| Computational preparation | Retained lexical statistics, vectors, classification statistics and numerical baselines. |
| Classification | Multinomial naïve Bayes preparation and normalized class centroids. |
| Numerical computation | Descriptive statistics, baseline deviation and linear regression. |
| Information acquisition | Native document extraction, OCR geometry and speech recognition records. |
| Computational composition | Semantic similarity, hybrid ranking and selective document recognition. |
| Implementation verification | Reported Windows checks and introduction of phased tests. |
| Corrective development | Removal of proxies, redundant Families, earlier Operations and correction of storage exception handling. |

These categories describe the work performed or reported during the day, not an accepted inventory of escorIA's production functionality.

## 12. Historical significance

The development of 20 December demonstrates the difference between computational research, computational implementation and product realization.

Several potentially useful computational methods were implemented or investigated. In particular, the work involving retained statistical information, prepared representations and composition of computational methods relates directly to escorIA's research foundations.

Nevertheless, the day also involved repeated reorganizations and replacement of computational implementations.

The presence of recognized algorithms, specialist models, callable Families and passing tests does not independently establish that the resulting application provides the intended assistance.

The detailed investigation must therefore examine both the technical contributions and the relationship between their implementations and the computational problems escorIA was designed to address.

Useful computational findings must remain distinguishable from implementation decisions that may subsequently be rejected.

## 13. Historical evidence record

**Date covered:** 20 December 2026, CET, through the latest retrieved repository activity.

**Distinct commits identified:** 35, including the separately published redirect commit.

**Principal contribution references:**

- PR #120 — Stage 1 Part 2 computational repertoire, selection strategies and Routines.
- PR #121 — Computational implementation redirect, closed without merging.

**Implementation before the redirect:** `dbf50494f4d67947ba33cf8e07f53a428e56245d`.

**Latest retrieved functionality revision:** `6cc41629e1b023e58890863353b962c7e12e2071`.

**Integration status:** No commits dated 20 December were identified on the main or Stage 1 integration branches in the retrieved history. The computational functionality contribution remained open and unmerged.

**Pending detailed investigation:** Actual source changes, computational contracts, hardcoded assumptions, retained information representations, algorithm selection, computational composition, model configurations, test coverage, computational performance and the engineering rationale for rejecting or replacing implementations.

# Historical coverage audit

## 1. Objective

Establish the completeness and limitations of the engineering diary covering the development of escorIA since PAC2.

The audit concerns the work actually performed, independently of whether that work was accepted, integrated, superseded or discarded.

The purpose is not to reconstruct the current architecture from historical implementations. It is to preserve an accurate account of the engineering process, computational investigations, implementation attempts, verification activities and corrective decisions that contributed to the development of escorIA.

## 2. Available historical evidence

A repository-wide inventory performed on 20 December 2026 identified the following evidence sources.

| Evidence source | Retrieved inventory |
|---|---:|
| Current branches | 3 |
| Accessible pull requests | 67 |
| Retained pull-request head references | 67 |
| Pull-request test-merge references | 2 |
| GitHub Actions runs dated 28 November–20 December | 759 |

The pull-request collection was retrieved across two pages, with the second page returning no additional contributions.

The workflow-run count was obtained from the GitHub Actions collection metadata. The first 100 runs were retrieved for preliminary examination.

These figures describe the available evidence inventory, not the number of unique engineering contributions.

## 3. Surviving development branches

The current branch references are:

| Branch | Retrieved head |
|---|---|
| `main` | `595bbfbe` |
| `plan/stage1` | `5ca243c8` |
| `plan/stage1-functionality` | `3d7d0205` |

The limited number of surviving branches contrasts with the extensive historical development activity recorded during the preceding weeks.

Numerous development branches were removed following integration, abandonment or replacement of their implementations.

Consequently, traversing the current branches alone cannot establish complete historical coverage.

## 4. Retained contribution references

GitHub retains historical pull-request head references under its Git reference namespace.

These references provide access to historical contribution revisions independently of the continued existence of their original branches.

This is particularly valuable for recovering:

- Earlier computational investigations.
- Discarded architectural proposals.
- Superseded Stage 1 implementations.
- Independent dashboard development.
- Academic and engineering documentation work.
- Experimental and corrective development contributions.

The retrieved reference inventory includes both accepted and discarded contributions.

The audit also identified discontinuities in the available pull-request numbering.

Although the highest contribution number is 121, only 67 pull requests are returned by the repository collection.

This does not independently establish that the remaining numbers correspond to deleted pull requests. GitHub shares its numbering sequence between issues and pull requests.

The missing numbers therefore require reconciliation against the issue inventory before conclusions can be drawn.

## 5. Continuous integration as historical evidence

The most substantial additional evidence source identified during this audit is the GitHub Actions execution history.

GitHub reports 759 workflow runs within the requested date range.

Each workflow run can provide evidence concerning:

- The revision submitted for verification.
- The date of the verification activity.
- The associated development branch.
- The workflow executed.
- Its recorded conclusion.
- The jobs and individual verification steps.
- Diagnostic logs and generated artifacts, where retained.

This history is valuable because a revision submitted for continuous integration may subsequently be replaced through a rebase, force-push or corrective commit.

Its workflow record can remain available even when the corresponding revision is no longer present in the final branch history.

The workflow history therefore constitutes an additional historical index of development activity.

It also provides evidence of the engineering effort required to achieve successful verification, rather than merely documenting the final successful revision.

## 6. Preliminary verification findings

The first page of workflow history contains 100 runs, covering activity on 19 and 20 December.

The retrieved records include successful, failed and cancelled verification runs.

### 6.1. Application and Dashboard development

The following revisions from 19 December have recorded failed workflow executions.

| Revision | Workflow run |
|---|---:|
| `251a1a5e` | 50481777199 |
| `ec769277` | 50482864102 |
| `f5da69e6` | 50484110228 |
| `553c4227` | 50487483787 |
| `d10718c1` | 50495933148 |
| `f93c289d` | 50499364611 |
| `85c70160` | 50500348921 |
| `5707240b` | 50503927979 |
| `7b2ce723` | 50504477169 |
| `7bac89a0` | 50506853736 |
| `c8a77fbf` | 50508574547 |
| `32866a2d` | 50509040677 |
| `57e4fcf0` | 50509185753 |
| `35f14cba` | 50515609128 |

Several additional revisions have cancelled workflow executions.

These records establish that the application and Dashboard development process involved unsuccessful verification attempts.

They do not yet establish the underlying causes.

A failed workflow can result from compilation errors, failing tests, environmental problems, workflow configuration or other conditions. A cancelled workflow may simply have been superseded by a subsequent revision.

The corresponding job logs must be examined before classifying these events as engineering defects.

### 6.2. Computational implementation

The workflow records from 20 December provide additional evidence concerning the computational development sequence already recorded in the diary.

| Revision | Workflow run | Conclusion |
|---|---:|---|
| `14faaf8f` | 50561781644 | Success |
| `658d9dd9` | 50604530039 | Success |
| `dbf50494` | 50609873881 | Success |
| `cce4170c` | 50621278209 | Success |
| `e9cf8929` | 50621839768 | Success |
| `d1f575ff` | 50622705776 | Success |
| `96bc7e7a` | 50623843461 | Success |
| `9409fda8` | 50624944996 | Success |
| `14fbd192` | 50627499927 | Success |
| `ad691b17` | 50631281709 | Success |
| `6cc41629` | 50631994723 | Success |
| `3d7d0205` | 50633617947 | Failure |

The retrieved workflow history confirms successful workflow executions throughout much of the computational implementation sequence.

This evidence must not be confused with verification of computational suitability or product fidelity.

A computational implementation may compile, satisfy its implemented tests and nevertheless fail to provide the functionality intended by its design.

This distinction is especially important when documenting the computational implementation attempts of 20 December.

## 7. Additional development subsequent to the previous diary increment

The preceding diary increment ended at revision `6cc41629`.

The repository has subsequently advanced to:

`3d7d0205871fcf2d46d0efa580e7becc163405b0`

The corresponding workflow execution, `50633617947`, concluded unsuccessfully.

This establishes that the previous diary endpoint is no longer the latest repository state.

The new revision and its verification failure must be incorporated into the chronological diary after examining their actual contribution and diagnostic evidence.

## 8. Coverage limitations

The historical reconstruction currently has several distinct coverage dimensions.

| Dimension | Status |
|---|---|
| Chronological narrative | Established through the previous 20 December increment |
| Current branch inventory | Retrieved |
| Historical pull-request inventory | Retrieved |
| Retained pull-request reference inventory | Retrieved |
| Complete commit ancestry reconciliation | Pending |
| Issue history reconciliation | Pending |
| Workflow history inventory | Count established; partial retrieval |
| Failed workflow diagnosis | Pending |
| Individual source changes | Deferred |
| Experimental results and artifacts | Pending |
| Review discussions and engineering decisions | Partial |
| Local or unpublished development activity | Not recoverable from GitHub alone |

The existing diary should therefore be considered a substantial chronological reconstruction, but not yet an exhaustive historical account.

In particular, its coverage cannot be established solely by comparing the number of commits reported against the current branch histories.

## 9. Remaining historical coverage work

The next audit increments should progressively reconcile the following evidence:

1. All commits reachable from surviving branches and retained historical contribution references, deduplicated by full commit SHA.
2. All workflow-run pages, identifying additional revision references absent from the reconstructed commit history.
3. Repository issues and contribution discussions containing investigations, decisions, reported defects and experimental findings.
4. Previously unreported revisions and activities, inserted into the corresponding chronological diary intervals.
5. Detailed source changes and verification evidence, once the chronological coverage has been established.

The resulting historical account should distinguish between work performed, implementation produced, verification attempted, results obtained, decisions accepted and work subsequently discarded.

These distinctions are essential to documenting the actual engineering process of escorIA.

---

Yes. I think we now have **enough historical material to construct a substantial engineering report**, rather than merely a progress report or a description of the current application.

We have recovered nearly three weeks of intensive development, including successful contributions, discarded implementations, computational investigations, architectural corrections, academic reconstruction and the evolution of our AI-assisted development methodology.

However, I would distinguish between having enough material to **describe the work performed** and having enough evidence to **substantiate its scientific and engineering findings**.

The former is largely achieved. The latter deserves some targeted investigation.

## 1. What we already have

| Dimension | Coverage |
|---|---|
| Chronological development | Strong |
| Architectural evolution | Strong |
| Implementation attempts | Strong |
| Discarded development directions | Strong |
| Parallel development contributions | Strong |
| AI collaboration and corrective interventions | Substantial |
| Academic development | Substantial |
| Computational research | Identified, but insufficiently characterized |
| Engineering experiments | Identified, but insufficiently characterized |
| Quantitative evaluation | Incomplete |
| Verification and reproducibility | Partial |

The diary is particularly valuable because it preserves work that is no longer represented in the current source tree. A conventional report based exclusively on the final implementation would conceal a considerable proportion of the actual engineering effort.

## 2. What is still worth retrieving

I would prioritize the following investigations, not necessarily every remaining historical commit.

### A. Computational research and experimental findings — Essential

This is probably the most valuable remaining material for the TFG.

We have identified extensive work involving:

- Local language models and specialist inference models.
- Lexical and semantic representations.
- Computational selection, ranking and evidence judgment.
- Preparation and reuse of computational information.
- Statistical learning and numerical analysis.
- Recognition and preservation of source information.
- Composition of heterogeneous computational methods.
- Differences between immediate computation and previously prepared computation.

What remains is to recover the actual experiments, their inputs, methods, results, limitations and conclusions.

Even experiments that resulted in rejected implementations may contain valuable scientific findings.

### B. Concrete engineering investigations — Essential

Several technical problems deserve treatment as individual engineering investigations rather than passing references in the diary.

| Investigation | Potential contribution to the report |
|---|---|
| Windows socket communication stalls | Runtime behavior and concurrency investigation. |
| Native dependency coexistence | Integration feasibility of heterogeneous computational resources. |
| Serialization and type representation | Correctness, interoperability and unnecessary abstraction. |
| Routine checkpoint generation | Computational continuation through ordinary Java mechanisms. |
| Asynchronous Run recording | Execution performance and persistence responsibilities. |
| JavaFX experimental proofs | Feasibility of complex interaction mechanisms. |
| Application packaging | Deployment feasibility on ordinary personal computers. |
| Prepared computational information | Computational reuse and compatibility. |
| Operation and Family design | Composition and interchangeability of computational implementations. |

For each, we should recover the original problem, considered alternatives, implementation or experiment, observed results and resulting engineering decisions.

### C. The evolution of AI-assisted engineering — High value

We have unusually extensive material here.

The history contains examples of:

- Successful delegation of bounded engineering contributions.
- Parallel development around shared specifications.
- Propagation of incorrect assumptions between contributors.
- Implementations that passed tests while violating product intent.
- Unnecessary architectural machinery introduced during implementation.
- Loss of established design knowledge across sessions.
- Recovery through incremental proposals and explicit engineer decisions.
- Successful collaboration between different AI services.

This deserves a dedicated investigation because it concerns the actual development methodology used throughout the TFG.

It should be supported by concrete historical examples, not generalized into unsupported claims about AI capabilities.

### D. Original research and product rationale — High value

Our diary begins around PAC2, as requested. However, a comprehensive TFG report must also establish why the subsequent work was undertaken.

The earlier research, PAC0, PAC1, computational feasibility experiments and original product discussions provide the basis against which later implementation decisions can be understood.

Without that connection, the report risks describing repeated corrections without adequately explaining the computational and engineering principles that motivated them.

### E. Quantitative development evidence — Useful, but secondary

The GitHub Actions inventory provides 759 recorded workflow runs within the investigated period.

We could derive useful descriptive measurements from the available history:

- Unique commits and development contributions.
- Verification attempts and outcomes.
- Development activity over time.
- Integration and rejection events.
- Experimental execution measurements.
- Computational resource consumption.
- Packaging and build performance.

These measurements would strengthen the report, provided we do not mistake development volume for engineering quality.

I would not investigate all 759 workflow logs individually. Selected investigations and aggregate measurements would be more proportionate.

## 3. What the resulting report could contain

The recovered material supports a much richer report than a conventional software implementation narrative.

| Report area | Principal content |
|---|---|
| Research foundations | Computational possibilities and original hypotheses. |
| Computational investigation | Methods, experiments, results and limitations. |
| Software engineering design | Architecture, abstractions and engineering rationale. |
| Implementation process | Chronological development and integration. |
| Engineering investigations | Specific technical problems and evaluated solutions. |
| Discarded approaches | Alternatives explored, deficiencies and resulting knowledge. |
| AI-assisted development methodology | Collaboration, delegation, verification and correction. |
| Evaluation | Computational usefulness, resource requirements and engineering feasibility. |
| Conclusions | Findings supported by the accumulated evidence. |

The historical diary can remain the detailed chronological record supporting these thematic sections.

## 4. Recommended next steps

I would consider the broad chronological reconstruction sufficiently complete for now and proceed with targeted evidence retrieval in this order:

1. **Computational experiments and research findings.**
2. Concrete engineering investigations.
3. AI-assisted development case studies.
4. Quantitative development and verification evidence.
5. Reconciliation with the original research and academic objectives.
6. Construction of the consolidated report.

There is no need to delay substantive report development until every historical reference has been exhaustively inspected.

**The most important remaining work is not discovering more development activity. It is recovering the knowledge produced by that activity.**

We have already established that a substantial amount of work occurred. We now need to establish what we learned from it.

My assessment is based on the diary and repository evidence retrieved throughout this conversation. The outstanding coverage limitations remain: historical diffs have not been comprehensively examined, experiments have not been independently reproduced, and the complete workflow history has not been reconciled. I do not consider those limitations blockers to beginning the thematic investigations.

---

# A — Recovery of computational research and experimental findings

## A.1. Experimental environment

The recovered investigations were conducted on an ordinary personal computer, using locally executed computational resources.

| Component | Experimental environment |
|---|---|
| Computer | MSI P65 Creator 8RD |
| Processor | Intel Core i7-8750H, 6 cores, 12 logical processors |
| RAM | 24 GiB |
| GPU | NVIDIA GeForce GTX 1050 Ti |
| Operating system | Windows 10 Pro 22H2 |
| Java | Temurin 25.0.5.1 |
| Neural inference | CPU |
| Execution environment | Locally linked Java runtime |

The significance of this environment is that the investigated computational techniques were exercised under conditions representative of the intended escorIA deployment, rather than relying on remote computational infrastructure.

Primary sources:

- [Computational feasibility investigation — historical PR #38](https://github.com/DidacLL/escorIA/blob/18766fc26b4e9c2d70644f6355bd2e02eb3d6a61/.agents/worker/operation-design/windows-proof/REPORT.md?utm_source=chatgpt.com)
- [Application resource investigation — historical PR #19](https://github.com/DidacLL/escorIA/blob/b738fce1694b11fe6cc8fb2de9c38585d88ac2e7/.agents/worker/technical-feasibility/resources/REPORT.md?utm_source=chatgpt.com)

## A.2. Semantic computation through reusable representations

**This is one of the most valuable recovered experiments for the TFG.**

The investigation exercised the quantized multilingual E5-small encoder through ONNX Runtime from Java, with an independent Python implementation used as a numerical reference.

The experiment investigated several distinct properties:

| Investigated property | Observed result |
|---|---|
| Java tokenizer correctness | Six token sequences matched the Python reference |
| Numerical agreement on the same inference graph | Maximum component error of 5.6 × 10⁻¹⁷ |
| Agreement with the upstream floating-point model | Minimum cosine similarity of 0.99484 |
| Multilingual relevance | Relevant railway passage ranked above an unrelated recipe in three languages |
| Input capacity | A 656-token input exceeded the supported bound |
| Preparation of 100 short passages | 561–646 ms |
| Subsequent scanning of prepared vectors | Approximately 0.55 ms |

The final two observations are particularly relevant to escorIA's research.

The expensive computational transformation of textual information into semantic representations can be separated from subsequent comparisons. Once prepared, those representations can participate in further computation without repeatedly invoking the neural model.

For this particular fixture, scanning the prepared representations took approximately three orders of magnitude less time than preparing them.

This is not a general application speedup measurement. It is concrete evidence of the difference between **producing computationally useful information and subsequently exploiting that information**.

### An equally important negative finding

An unrelated chess query still obtained a similarity score of 0.746 against the recipe.

This exposes a limitation of interpreting semantic similarity as an absolute measure of relevance or correctness.

The experiment therefore supports two complementary conclusions:

- Semantic representations can provide efficient, reusable computational information.
- Similarity alone does not establish that an appropriate answer or candidate exists.

The distinction between relative ranking and justified selection is a substantive computational finding, not merely an implementation concern.

Source: [EncoderProof.java](https://github.com/DidacLL/escorIA/blob/18766fc26b4e9c2d70644f6355bd2e02eb3d6a61/.agents/worker/operation-design/windows-proof/EncoderProof.java?utm_source=chatgpt.com) and the associated feasibility report.

## A.3. Small language models: syntactic compliance versus semantic correctness

The investigation exercised Qwen3-0.6B-Q8_0 through llama.cpp using CPU inference.

The purpose was to establish whether a small locally executed language model could contribute to bounded computational tasks, including extraction, reformulation, selection and evidence judgment.

### Extraction and textual transformation

| Experiment | Observation |
|---|---|
| Three positive extraction cases | All returned substrings present in the original source |
| Extraction of a specific time | Returned the entire containing sentence |
| Extraction of an absent price | Returned an irrelevant quotation |
| Catalan summarization and reformulation | Changed the departure verb |
| Exhaustion of the generation budget | Returned incomplete JSON with an explicit length termination status |

The findings expose several independent dimensions of correctness.

A generated extraction may be verifiably present in its source while failing to answer the requested question. A reformulation may be syntactically valid while altering meaning. A structured response may remain incomplete when its computational budget is exhausted.

Consequently, structural validation, source membership and semantic adequacy cannot be treated as interchangeable properties.

### Selection and evidence judgment

A separate experiment used bounded candidate labels and three permitted judgment outcomes.

| Investigated behavior | Expected | Observed |
|---|---|---|
| Select departure before 09:00 | 08:00 departure | 11:00 departure |
| Reverse candidate order | 08:00 departure | 08:00 departure |
| Select according to an unavailable price | No selection | Candidate selected |
| Two equally eligible departures | No unique selection | Candidate selected |
| Evidence supports a temporal claim | Supported | Supported |
| Evidence explicitly contradicts Sunday availability | Contradicted | Supported |
| Evidence contains no ticket price | Undetermined | Supported |
| Evidence states confirmation is pending | Contradicted | Supported |

All eight requests produced complete responses belonging to the permitted output vocabulary.

Only two agreed with the expected semantic decision.

This is a particularly valuable negative experimental result.

**Constraining the output space successfully did not constrain the model to correct reasoning.**

The experiment also exposed candidate-order sensitivity, inappropriate selection under insufficient information, and failure to distinguish contradiction from absence of evidence.

The ordinary deterministic time comparison, by contrast, selected the correct departure independently of candidate order.

The conclusion is not that small language models are generally unsuitable. It is that their computational contribution must be understood according to the particular task, and that successful generation of a permitted response does not demonstrate successful realization of that task.

These findings directly support the investigation of heterogeneous computational methods instead of indiscriminate reliance on generative inference.

Source: [GeneratorProof.java](https://github.com/DidacLL/escorIA/blob/18766fc26b4e9c2d70644f6355bd2e02eb3d6a61/.agents/worker/operation-design/windows-proof/GeneratorProof.java?utm_source=chatgpt.com).

## A.4. Algorithmic computation and correspondence

Another recovered experiment investigated weighted matching using JGraphT 1.5.3.

The implementation was compared against an independent exhaustive enumeration across every possible edge configuration of a small bipartite graph.

| Property | Result |
|---|---:|
| Vertices per partition | 3 |
| Possible edges | 9 |
| Edge configurations examined | 512 |
| Additional design fixtures | 2 |
| Total checks | 514 |
| Agreement with independent enumeration | 514/514 |
| Observed execution time | 114 ms |

This establishes correctness against the independent reference within the investigated finite domain.

Its relevance to escorIA is that correspondence between collections can be approached as a global optimization problem rather than as a succession of independent choices.

When the association between two elements affects the remaining possible associations, independently selecting the best candidate for each element need not maximize the overall result.

The experiment establishes the feasibility of the underlying optimization mechanism. It does not establish the quality of any particular semantic weighting method.

That distinction creates an interesting compositional possibility: the computation of correspondence weights and the optimization of the resulting assignment are different computational problems.

Source: [BoundaryProof.java](https://github.com/DidacLL/escorIA/blob/18766fc26b4e9c2d70644f6355bd2e02eb3d6a61/.agents/worker/operation-design/windows-proof/BoundaryProof.java?utm_source=chatgpt.com).

## A.5. Specialized neural computation and information acquisition

The investigation also exercised specialized recognition models without relying on general-purpose generative inference.

### Optical character recognition

PDFBox and Tesseract were combined to investigate textual and spatial information acquisition from rendered documents.

| Investigated property | Result |
|---|---|
| English, Spanish and Catalan recognition | Exact recognition of the three clean fixtures |
| Spatial word information | Recognized words had valid bounding boxes |
| Blank multilingual page | Zero recognized words |
| Missing language model | Initialization failure detected |
| First warm-cache PDF/OCR execution | 989 ms |
| Repeated execution | 86 ms |

The first observed process required 12.8 seconds for the same path. The investigation did not isolate the cause of that startup difference.

Beyond feasibility, the useful finding is that recognition can produce information retaining a relationship to its original spatial source. Recognized text and its location can subsequently be processed together.

### Speech recognition

Vosk small models were exercised in English, Spanish and Catalan.

| Investigated property | Observation |
|---|---|
| English recognition fixture | 15 temporally located words |
| Spanish sample | 6 word edits over 29 reference words |
| Catalan sample | 5 word edits over 27 reference words |
| Catalan silence | No recognized words |
| Truncated audio | Detected |
| Audio conversion | Resampling and frame-count behavior examined |

The Spanish and Catalan observations correspond to sample-level word error rates of approximately 20.7% and 18.5%, respectively. They are not estimates of general model accuracy.

As with OCR, the recovered information includes more than textual content: it preserves temporal correspondence with the source recording.

The computational significance is that specialized recognition produces structured observations that can subsequently participate in other computations.

Source: [RecognitionProof.java](https://github.com/DidacLL/escorIA/blob/18766fc26b4e9c2d70644f6355bd2e02eb3d6a61/.agents/worker/operation-design/windows-proof/RecognitionProof.java?utm_source=chatgpt.com).

## A.6. Resource costs and heterogeneous local computation

The same investigation measured the resource consumption of different computational workloads in fresh linked JVMs.

| Workload | Process lifetime | Peak JVM working set | JVM private bytes |
|---|---:|---:|---:|
| OCR fixtures | 2.10 s | 154 MiB | 516 MiB |
| Multilingual speech fixtures | 6.56 s | 241 MiB | 1,039 MiB |
| E5, one inference thread | 4.05 s | 708 MiB | 961 MiB |
| E5, two inference threads | 3.77 s | 704 MiB | 1,077 MiB |
| Generation, eleven requests | 22.94 s | 134 MiB | 500 MiB |

The generation workload additionally used a separate llama.cpp process with a working set of 1,237 MiB and 706 MiB of private allocation.

Individual completed generation requests took between 1.21 and 2.52 seconds.

These workloads differ in purpose and quantity of work, so their execution times cannot be interpreted as a comparative ranking of computational techniques.

They nevertheless establish useful observations concerning the resource characteristics of locally executed computation.

A further experiment successfully executed OCR, speech recognition and semantic encoding within the same linked JVM, testing two different native-library initialization orders.

This establishes concrete integration feasibility for heterogeneous specialized computation.

Source: [CombinedProof.java](https://github.com/DidacLL/escorIA/blob/18766fc26b4e9c2d70644f6355bd2e02eb3d6a61/.agents/worker/operation-design/windows-proof/CombinedProof.java?utm_source=chatgpt.com).

## A.7. Resource feasibility of persistent personal assistance

The earlier PR #19 contains a separate investigation into the resource characteristics of a resident Java process, an independent JavaFX frontend and dynamic Java compilation.

Although primarily a software engineering investigation, its results are relevant to the overall computational research objective.

Two trials were conducted using fresh JVMs and recorded Windows process counters alongside Java memory measurements.

| Investigated workload | Observed working set |
|---|---:|
| Resident Core fixture, idle | 45.5–45.6 MiB |
| JavaFX frontend fixture, idle | 158.4–159.1 MiB |
| Both processes, idle | 204.0–204.9 MiB |
| Both processes during concurrent IPC workload | 211.6–212.0 MiB |
| Isolated Java compiler fixture, peak | 99.6–114.7 MiB |

Additional findings included:

- All 164 concurrent workload calls completed in both trials.
- Waiting without active computation produced no observable additional Core CPU consumption during the sampled interval.
- Compilation, loading and execution of edited Java bodies were exercised.
- Compilation produced a short CPU burst and left measurable memory allocated afterward.
- The frontend consumed measurable CPU even while idle.

An important methodological finding was the substantial difference between resident memory, private allocation, committed Java heap and actual heap usage.

For example, the idle Core fixture used approximately 46 MiB of resident memory and 5 MiB of Java heap, while reporting approximately 482 MiB of private allocation.

These measurements demonstrate why a single memory figure is insufficient to characterize the resource cost of a resident application.

The historical implementation is not the current escorIA Core. These results concern the feasibility fixtures and must not be presented as measurements of the final application.

Sources: [Resource measurement report](https://github.com/DidacLL/escorIA/blob/b738fce1694b11fe6cc8fb2de9c38585d88ac2e7/.agents/worker/technical-feasibility/resources/REPORT.md?utm_source=chatgpt.com) and [Retained measurement evidence](https://github.com/DidacLL/escorIA/tree/b738fce1694b11fe6cc8fb2de9c38585d88ac2e7/.agents/worker/technical-feasibility/resources/evidence?utm_source=chatgpt.com).

---

## A.8. Consolidated research findings

The recovered evidence supports a much more substantial research narrative than the previous catalogue-based investigation.

| Research finding | Experimental basis |
|---|---|
| Previously computed information can reduce subsequent computational costs | E5 preparation versus prepared-vector scanning |
| Semantic resemblance does not establish relevance or answer existence | Unrelated query retaining high similarity |
| Output constraints do not guarantee semantic correctness | Bounded Qwen selection and judgment experiments |
| Deterministic validation has limited but precisely identifiable guarantees | Source membership, allowed labels and numerical comparison |
| Different computational problems benefit from different computational techniques | Deterministic comparison, neural representation and generative judgment |
| Global correspondence can be solved independently of the method producing its weights | Exhaustively verified weighted matching |
| Acquired information can retain meaningful source relationships | OCR spatial coordinates and speech temporal coordinates |
| Heterogeneous neural computation is locally feasible | Combined OCR, speech and encoder execution |
| Persistent assistance has measurable resource characteristics distinct from active inference | Resident-process and compilation investigations |

These are genuine findings worth preserving in the report. Some establish computational feasibility, others expose limitations, and others provide empirical support for the project's underlying computational principles.

Importantly, none requires presenting the current repertoire implementation as completed research.

## A.9. Preliminary exploration of small language models

The original October investigation predates the Stage 1 application implementation. Its purpose was to explore the computational contributions that locally executable language models could provide, particularly when their responsibilities were reduced to bounded problems.

The historical PAC1 record reports more than 6,400 individual inference measurements.

The December computational recovery record preserves the following observations from that investigation.

| Model | Investigated task | Reported result |
|---|---|---:|
| SmolLM2-135M | Selection among definitions, C01 | 22/33 (66.7%) |
| SmolLM2-135M | Evidence identification, D06 | 15/21 (71.4%) |
| Qwen3-0.6B | State update, A07 | 14/33 (42.4%) |
| Granite-4.1-3B | State update, A07 | 26/33 (78.8%) |
| Granite-4.1-3B | Task B06 | 16/24 (66.7%) |
| Qwen2.5-Coder-3B | Discrimination | 156/312 (50.0%) |
| EuroLLM-1.7B | Open generation | 140/902 (15.5%) |
| EuroLLM-1.7B | Restricted discrimination | 16/26 (61.5%) |

The EuroLLM open-generation investigation additionally recorded 422 unresolved outcomes.

These measurements concern different tasks and experimental conditions. They should not be aggregated into a general model accuracy score.

### A.9.1. Computational potential of extremely small models

The SmolLM2-135M results are particularly interesting.

The recovered research record reports:

- Approximately 80 milliseconds per inference in the investigated configuration.
- 678 restricted-output trials without format failures.
- Meaningful, although imperfect, performance in definition selection and evidence identification.

A model of only 135 million parameters demonstrated some ability to contribute to bounded computational problems involving natural language.

This observation supports investigating computational decomposition as an alternative to assigning an entire assistance problem to a substantially larger model.

A small model need not understand the complete situation, maintain the application's state or determine the entire course of action to provide a useful computational contribution.

### A.9.2. Model size and computational specialization

The difference between Qwen3-0.6B and Granite-4.1-3B in the same A07 task demonstrates that model selection materially affected the observed results.

However, parameter count alone does not explain the complete range of observations.

The different architectures, training objectives, inference configurations and computational tasks prevent a simple interpretation based exclusively on model size.

The research therefore supports evaluating a computational method in relation to its intended contribution rather than selecting a model solely according to its general capabilities or parameter count.

### A.9.3. Restricted discrimination and open generation

The EuroLLM observations motivate another important distinction.

Producing an unrestricted response and discriminating among supplied alternatives are different computational problems, even when both employ the same underlying language model.

The observed results suggest that bounded discrimination deserves independent investigation.

They do not establish that restricting generation caused the measured improvement, because the two reported groups used different cases.

This distinction is fundamental to the research: a language model provides computational resources that can be exploited through different methods, not exclusively through conventional prompting and response generation.

**Historical sources:**

- [October PAC1 research record](https://github.com/DidacLL/escorIA/blob/319cbbb38cdc46bc74c32245ab9a22d0a8e529b0/documentation/tex/PAC1/DidacLlorens_TFG_PAC1.tex?utm_source=chatgpt.com)
- [December computational recovery and preservation of October findings](https://github.com/DidacLL/escorIA/blob/1af4b3691b31dc130f78f6c1ca024b8a176ec8f1/.agents/pm-peer/stage1/COMPUTATIONAL-RECOVERY.md?utm_source=chatgpt.com)

The original October measurement files were not recovered in the historical record. The reported observations remain useful as preliminary exploratory evidence.

## A.10. Computational decomposition and the allocation of responsibility

The October findings become particularly informative when considered alongside the November Qwen3-0.6B experiments recovered in the preceding investigation.

| Investigation | Observed property |
|---|---|
| October SmolLM2 restricted output | 678 responses without format failures |
| October SmolLM2 definition selection | 22 correct decisions from 33 cases |
| October SmolLM2 evidence identification | 15 correct decisions from 21 cases |
| November Qwen3 bounded selection and judgment | Eight structurally valid responses, two correct decisions |

Together, these observations expose a distinction between the computational properties that software can establish directly and those that depend on the behavior of a learned model.

Software can establish whether a response belongs to a permitted set, whether an extracted substring exists in its source, or whether a numerical comparison is satisfied.

It cannot establish semantic correctness merely by checking those properties.

Conversely, some problems presented to language models can be resolved exactly through ordinary computation once the relevant information is available.

The November departure-time fixture is a concrete example: ordinary temporal comparison resolved the selection correctly regardless of candidate order, while the model's decision changed when the candidates were reversed.

The research implication is that decomposing a problem changes not only the magnitude of the work assigned to a model but also the nature of the guarantees that can be obtained from the resulting software.

This supports investigating how computational responsibilities can be distributed between ordinary software, learned models, retained information and their composition.

## A.11. Specialized neural models for evidence judgment

The December Plan K verification record contains an actual comparative investigation of multilingual natural-language inference models.

Unlike the earlier repertoire proposals, this investigation records executed model comparisons, explicit decision conditions, observed errors and a separate holdout.

Two model architectures were investigated:

- Multilingual mDeBERTa-v3-base, using a quantized ONNX export.
- Multilingual MiniLMv2, using the tested full export.

The investigated method classified the relationship between supplied evidence and a claim. It employed a minimum winning class probability of 0.60 and an additional opposed-sentence check.

### A.11.1. Comparative investigation

| Model | Cases | Expected verdict obtained | Missed decisive cases | Incorrect decisive verdicts |
|---|---:|---:|---:|---:|
| mDeBERTa | 25 | 15 | 10 | 0 |
| MiniLMv2 | 25 | 14 | 5 | 6 |

The two models exhibited different error characteristics under the same investigated decision rule.

The mDeBERTa method produced fewer decisive judgments, but avoided incorrect decisive judgments within this comparison set.

The MiniLMv2 method resolved more cases decisively, but six of those decisions were incorrect.

This is more informative than simply comparing the number of correct results. It exposes a trade-off between obtaining a decisive result and avoiding an erroneous one.

### A.11.2. Holdout investigation

The selected mDeBERTa method was subsequently exercised against 30 additional cases.

| Outcome | Cases | Proportion |
|---|---:|---:|
| Expected verdict obtained | 19 | 63.3% |
| Missed decisive case | 10 | 33.3% |
| Incorrect decisive verdict | 1 | 3.3% |

The incorrect support judgment involved a Spanish weight-limit comparison.

Several compound arithmetic and temporal conditions remained unresolved.

A later Plan L investigation also recorded false support for a Catalan contradiction and insufficient resolution of a numerical comparison.

These observations are particularly useful because they expose limitations even when employing a model specifically trained for natural-language inference rather than a general-purpose generator.

### A.11.3. Computational interpretation

Natural-language inference can contribute information concerning entailment and contradiction. However, the observed behavior demonstrates that such a model does not necessarily perform reliable arithmetic, temporal reasoning or exact constraint evaluation.

Its class probabilities are outputs of the learned model, not independently established probabilities that a statement is true.

The investigated 0.60 threshold affected the resulting decisions but was not established as a generally calibrated confidence measure.

This provides empirical support for distinguishing:

- Linguistic interpretation.
- Evaluation of explicit numerical or logical conditions.
- Resolution of insufficient or conflicting evidence.

These are different computational responsibilities that may benefit from different techniques.

### A.11.4. Resource observations

The quantized mDeBERTa ONNX artifact occupied approximately 339 MB.

The recorded probe required approximately:

| Activity | Observed duration |
|---|---:|
| Opening the inference graph | 10.7 s |
| Complete 30-case investigation, including initialization and additional probes | 14.4 s |

Initialization constituted a substantial portion of the recorded execution time.

This observation is relevant to the investigation of computational resources whose initialization cost can be distributed across subsequent work.

It does not establish a general per-inference latency because the recorded workload included additional probes.

**Primary source:** [Plan K computational verification, optional-method investigations](https://github.com/DidacLL/escorIA/blob/4177e6a9ee3dc7c57e3387435792d21028f3e26d/.agents/orchestrator/stage1-computational-functionality/VERIFICATION.md?utm_source=chatgpt.com).

## A.12. Semantic representations: relevance, thresholds and information reuse

The December investigations extended the earlier E5 feasibility work with more demanding semantic retrieval cases.

### A.12.1. Overlapping relevance scores

The Plan K verification examined independent English, Spanish and Catalan paraphrase cases.

| Investigated information | Observed cosine similarity |
|---|---:|
| Relevant English passage | 0.792 |
| Relevant Spanish passage | 0.825 |
| Relevant Catalan passage | 0.833 |
| Six distractor passages | 0.659–0.793 |

The intended source ranked first in each of the three positive cases.

However, the distractor score range overlapped the positive score range.

An experimental minimum score of 0.79 admitted the intended passages, but also admitted one Spanish distractor.

This reinforces the earlier November finding that semantic similarity does not directly establish relevance.

A single absolute threshold may be insufficient to distinguish useful information from unrelated or superficially related information across different inputs.

### A.12.2. Semantic retrieval does not necessarily outperform lexical retrieval

A subsequent investigation compared E5-small and lexical retrieval on a multilingual case involving a delivery deadline.

Both methods ranked a Catalan warranty-deadline distractor ahead of the intended Spanish delivery-deadline answer.

This is a valuable negative result.

It demonstrates that a semantic representation may reproduce an undesirable ranking even where the distinction is important to the intended computational problem.

It also illustrates why merely replacing lexical computation with neural computation does not necessarily resolve the underlying difficulty.

### A.12.3. Representation compatibility

The later investigation exercised two different E5 model configurations.

| Model | Representation dimensionality |
|---|---:|
| E5-small | 384 |
| E5-base | 768 |

Prepared representations produced identical retrieval results when reused with their corresponding configurations, including after application restart.

A separate earlier verification demonstrated prepared dense retrieval with the encoder disabled.

These observations extend the November preparation-cost experiment.

They establish that previously computed representations can retain computational usefulness independently of the continued availability of the resource that produced them, provided subsequent computation uses compatible representations.

The usefulness of retained information therefore depends partly on the computational meaning of its representation.

Two vectors are not interchangeable merely because both represent text numerically.

**Sources:** [Plan K verification](https://github.com/DidacLL/escorIA/blob/4177e6a9ee3dc7c57e3387435792d21028f3e26d/.agents/orchestrator/stage1-computational-functionality/VERIFICATION.md?utm_source=chatgpt.com) and [Plan L Windows verification](https://github.com/DidacLL/escorIA/blob/e5942ae83a38b4e7dbcabbce08304ba3f570119f/.agents/orchestrator/stage1-repertoire/VERIFICATION.md?utm_source=chatgpt.com).

## A.13. Extractive neural computation

The Plan L investigation also exercised a quantized XLM-R extractive question-answering model.

Unlike unrestricted generation, the investigated method selected answer spans within supplied material.

The recorded observations include:

| Investigated property | Result |
|---|---|
| English, Spanish and Catalan extraction | Original accented spans located |
| Text containing supplementary Unicode characters | Original span correspondence preserved |
| Material distributed across overlapping inference windows | Answer span recovered |
| Unanswerable example | No span returned |
| Compound request containing two requested facts | Request not successfully resolved |

The compound-request failure is particularly informative.

A method capable of locating an appropriate contiguous source span does not necessarily resolve a question requiring multiple distinct facts or a composition of information.

This establishes a limitation associated with the computational form of the method, rather than merely the language quality of its output.

Extractive question answering and generative question answering are not equivalent computational contributions. Their outputs, guarantees, resource requirements and failure modes differ.

The investigation also establishes the feasibility of combining neural span selection with ordinary software responsible for preserving correspondence to the original material.

**Primary source:** [Plan L executed semantic investigations](https://github.com/DidacLL/escorIA/blob/e5942ae83a38b4e7dbcabbce08304ba3f570119f/.agents/orchestrator/stage1-repertoire/VERIFICATION.md?utm_source=chatgpt.com).

## A.14. Statistical learning from small retained datasets

Another recovered investigation compared two ordinary classification methods using a small collection of project-related textual examples.

Nine manually labelled commit subjects constituted the training information. Seven independent commit subjects were used for evaluation.

| Method | Correct | Incorrect | Abstention |
|---|---:|---:|---:|
| Nearest example | 5 | 1 | 1 |
| Naive Bayes | 4 | 2 | 1 |

The fitted and one-call Naive Bayes methods returned identical outcomes across all seven cases.

The sample is too small to establish comparative classification accuracy. Nevertheless, the investigation demonstrates two relevant properties.

First, useful classification behavior can be investigated without training or invoking a large language model.

Second, statistical information obtained from earlier examples can be retained in a prepared representation and subsequently reused without repeating the original fitting procedure.

This connects the research to the possibility of computational behavior informed by information accumulated through the owner's activity.

The finding concerns the feasibility and behavior of the investigated methods. It does not establish a particular classification implementation as accepted escorIA functionality.

**Primary source:** [Plan K deterministic and prepared computation investigation](https://github.com/DidacLL/escorIA/blob/4177e6a9ee3dc7c57e3387435792d21028f3e26d/.agents/orchestrator/stage1-computational-functionality/VERIFICATION.md?utm_source=chatgpt.com).

## A.15. Linguistic transformation and the inadequacy of superficial verification

A separate December trial investigated direct linguistic transformation using Qwen3-4B Q4_K_M through CPU llama.cpp execution.

The model artifact occupied approximately 2.50 GB.

The recorded results were:

| Language | Observed behavior |
|---|---|
| English | Produced a more courteous formulation while preserving the required recipient, deadline and exclusion |
| Spanish | Returned the original wording |
| Catalan | Returned the original wording |

The initial verification counted unchanged output as successful.

The corrected verification distinguished unchanged output from an actual linguistic transformation and reported the absence of a rewrite.

This is an important methodological finding.

A test can establish that a computational method executes, returns valid information and preserves the original content while failing to establish that the intended transformation occurred.

The trial demonstrates one successful linguistic transformation and two unsuccessful ones under the recorded conditions.

It does not establish the model's general reformulation ability.

This also illustrates why a larger language model does not automatically resolve the computational adequacy problems observed with smaller models.

**Primary source:** [Plan K direct wording trials and verification correction](https://github.com/DidacLL/escorIA/blob/4177e6a9ee3dc7c57e3387435792d21028f3e26d/.agents/orchestrator/stage1-computational-functionality/VERIFICATION.md?utm_source=chatgpt.com).

## A.16. Algorithmic correctness through independent reference computation

Several December technical proofs investigated algorithmic correctness by comparing implementations with independently constructed reference procedures.

| Computational problem | Independent verification |
|---|---|
| Line-difference computation | 132,496 ordered fixture pairs compared against reconstruction and LCS minimality |
| Weighted correspondence | 512 fixtures compared against exhaustive search |
| Capacity-constrained allocation | 768 fixtures compared against exhaustive search |

These are implementation correctness proofs rather than comparative computational-quality experiments.

Their significance for the research is that they illustrate the different forms of verification available for different computational techniques.

For a well-defined algorithmic problem, independent reference computation can establish exact correctness within the investigated domain.

For learned semantic computation, correctness generally depends on the interpretation of supplied information and cannot be established solely through output validity or agreement with an algebraic reference.

This distinction supports a heterogeneous computational approach not only because different methods provide different capabilities, but also because their results admit different forms of verification.

---

# A.17. Accumulated computational knowledge

Combining both research retrievals, we now have a substantial collection of actual observations supporting the following research dimensions.

| Dimension | Recovered knowledge |
|---|---|
| Computational magnitude | Very small language models can contribute to bounded linguistic problems. |
| Computational decomposition | Different responsibilities can be assigned to techniques with different computational properties. |
| Output constraints | Structural compliance and semantic correctness are independent properties. |
| Computational preparation | Expensive transformations can produce information reusable through substantially cheaper subsequent computation. |
| Representation compatibility | Retained information remains useful when its computational interpretation is preserved. |
| Semantic relevance | Similarity, ranking and justified selection are distinct problems. |
| Specialized neural computation | NLI and extractive QA provide distinct capabilities and exhibit specific limitations. |
| Statistical learning | Small retained example collections can inform subsequent classification without large-model inference. |
| Algorithmic computation | Exact comparison, matching and allocation permit independent correctness verification. |
| Information acquisition | Recognition can preserve spatial and temporal relationships with source material. |
| Computational resources | Initialization, inference, retained information and resident processes have different resource characteristics. |
| Computational verification | Execution success does not establish that the intended computational contribution occurred. |

## My assessment of the research material

We now have something considerably stronger than a list of computational techniques: **a body of exploratory computational knowledge supported by actual observations, feasibility proofs and negative results.**

The most interesting aspect is the continuity between investigations conducted at different stages of the project.

The October experiments explored whether small models could provide useful bounded contributions. The November experiments exposed concrete limitations of constrained generation and demonstrated the usefulness of prepared representations. The December investigations extended this work through specialized models, statistical methods, source-preserving extraction and independent algorithmic verification.

These investigations support the original research question concerning how useful computational capability can arise from the composition of software, learned models and retained information, rather than from model capability alone.

The final historical source contains some of the most relevant comparative investigations for our research. In particular, it recovers experiments involving direct token probability discrimination, constrained decoding, candidate-order sensitivity, selective resolution and reasoning-enabled generation.

These investigations go beyond determining whether a model can execute locally. They examine **different ways of exploiting the computational capabilities of the same model**, which is central to the original TFG research question.

# A — Computational research and experimental findings (final increment)

## A.18. Language models as discriminative computational resources

The earlier Plan K investigation compared two methods of employing language models for selection among supplied alternatives:

- Direct comparison of token probabilities at a controlled completion boundary.
- Grammar-constrained decoding over the permitted alternatives.

The distinction is important. The former exploits the probability distribution produced by the model, while the latter obtains a generated response restricted to a permitted vocabulary.

Neither requires the model to generate a conventional conversational answer.

### A.18.1. Initial comparative results

Twelve development cases were used to investigate Qwen3 models of different magnitudes.

| Model | Correct results | Proportion |
|---|---:|---:|
| Qwen3-0.6B | 7/12 | 58.3% |
| Qwen3-4B | 8/12 | 66.7% |

For the investigated cases, direct probability comparison and grammar-constrained decoding produced the same aggregate results.

The 4B model also made the same erroneous selection through both methods when two trains satisfied the supplied criterion.

This establishes an important limitation: changing the mechanism through which a model's decision is obtained does not necessarily change the underlying decision.

Direct access to token probabilities provides additional computational possibilities, but does not inherently resolve semantic deficiencies.

### A.18.2. Direct access to the probability distribution

The feasibility investigation successfully retrieved all 151,936 pre-sampling token probabilities.

It also verified that each assigned alternative label corresponded to a distinct single token at the exact completion boundary.

This establishes the technical feasibility of exploiting the model as a discriminative computational resource rather than exclusively as a sequence generator.

It also exposes several relevant engineering considerations:

| Consideration | Computational significance |
|---|---|
| Tokenization of alternative labels | Determines whether scores correspond to comparable alternatives. |
| Completion boundary | Influences the probability distribution being examined. |
| Availability of assigned token scores | Determines whether all alternatives can actually be compared. |
| Pre-sampling probabilities | Permit comparison independently of the final sampling decision. |
| Original alternative identity | Allows the selected result to participate in subsequent ordinary computation. |

The historical implementation initially requested 1,024 probabilities and expanded the request to 16,384 when necessary.

When the scores of all assigned alternatives could not be obtained, the method reported failure rather than pretending that the available subset represented a complete comparison.

The particular implementation was subsequently withdrawn. The underlying feasibility observation remains valid.

## A.19. Selective computation and the cost of uncertainty

The same investigation explored whether candidate-order sensitivity and erroneous selections could be reduced through additional computation.

The investigated method required:

- A four-log-unit advantage for the leading alternative.
- Agreement when the order of the alternatives was reversed.
- Preservation of the identity of the selected original alternative.

The combined investigation comprised twelve development cases and nine holdout cases.

| Outcome | Cases |
|---|---:|
| Correct selection | 6 |
| Correct abstention | 8 |
| Missed valid selection | 7 |
| Incorrect selection | 0 |
| **Total** | **21** |

Several useful measurements can be derived from these recorded outcomes.

| Measure | Observed value |
|---|---:|
| Correct overall outcomes | 14/21 (66.7%) |
| Resolution of cases requiring a selection | 6/13 (46.2%) |
| Correct abstention on unresolved cases | 8/8 (100%) |
| Incorrect selections | 0/21 |

These are descriptive measurements of the investigated fixtures, not general estimates of the method's reliability.

### A.19.1. Accuracy and computational coverage are different properties

The method avoided incorrect selections in the recorded cases, but failed to resolve more than half of the cases for which a valid selection existed.

This is a particularly valuable negative finding.

A computational method can appear reliable when examining only its completed decisions while providing relatively little useful functionality across the entire problem domain.

Consequently, the evaluation of selective computational methods must distinguish correctness from coverage.

The absence of incorrect selections does not imply that the underlying selection problem has been satisfactorily solved.

### A.19.2. Additional computation does not necessarily improve the result

The investigation also exercised a separate yes/no confirmation step.

That additional model invocation did not remove the previously observed erroneous selection or improve the accepted selections under the investigated score condition.

The confirmation step was consequently omitted from the historical method.

Single inference passes took approximately two to three seconds in the paired sample.

This observation is relevant to computational composition: combining additional computations is useful only when their contributions actually improve the resulting behavior.

Repeatedly consulting a model is not, by itself, an effective composition strategy.

## A.20. Computational magnitude, reasoning and linguistic transformation

The earlier Plan K record also contains a comparative linguistic transformation investigation that is more extensive than the later three-language transport proof recovered in A.15.

The investigation compared plain generation and reasoning-enabled generation using different model magnitudes.

| Model and method | Observed result |
|---|---|
| Qwen3-0.6B, plain generation | Lost expressed constraints in Spanish and Catalan examples. |
| Qwen3-0.6B, thinking mode | Exhausted the 170-token budget without producing a final rewrite in all nine cases. |
| Qwen3-4B, plain generation | Produced nine completed rewrites, seven preserving the intended facts and constraints. |

The completed 4B transformations took between 2.8 and 4.2 seconds.

Manual examination identified two fidelity deficiencies:

- An English compression made the timing of a future test ambiguous.
- A Catalan transformation changed the capitalization of the personal name Mina.

These are not equivalent failures, but both illustrate that completing a linguistic transformation does not guarantee preservation of the information that should survive it.

### A.20.1. Reasoning modes have computational consequences

The small model's thinking mode consumed its entire permitted generation budget without completing the requested transformation.

This provides concrete evidence that enabling additional reasoning behavior is not necessarily advantageous under bounded computational resources.

The computation may consume its available resources before producing the useful contribution.

This is especially relevant to locally executed models, where inference time and computational magnitude are practical considerations.

The result does not establish that reasoning modes are generally ineffective. It establishes that the particular model, task and budget combination was ineffective.

### A.20.2. Linguistic fidelity is distinct from linguistic fluency

The larger model successfully produced completed rewrites, but two contained fidelity deficiencies.

Ordinary software verified that the response was complete, nonempty and within the required character bound.

Those properties did not establish that the original meaning had been preserved.

The investigation therefore reinforces a distinction encountered repeatedly throughout the research:

| Property | Meaning |
|---|---|
| Execution correctness | The computational method completed successfully. |
| Structural correctness | The output satisfies its expected representation and bounds. |
| Functional adequacy | The requested transformation actually occurred. |
| Semantic fidelity | Information that should remain unchanged was preserved. |

These properties require different forms of verification.

**Primary source for A.18–A.20:** [Historical Plan K experimental and verification record, revision 3d2101ff](https://github.com/DidacLL/escorIA/blob/3d2101ffe20c600de861bc19a8bc5b6ab84841a1/.agents/orchestrator/stage1-computational-functionality/VERIFICATION.md?utm_source=chatgpt.com).

---

# A.21. Consolidated conclusions of the computational research

Having completed the targeted retrieval, I would consolidate the recovered knowledge into eight principal research findings.

These are not proposed functionalities, speculative catalogues or assessments of the current implementation. They are conclusions grounded in the accumulated exploratory investigations.

## Finding 1 — Computational capability is not synonymous with model magnitude

The October experiments demonstrated that even a 135-million-parameter model could provide useful, although imperfect, contributions to bounded linguistic problems.

The subsequent investigations demonstrated that larger models could improve some outcomes while retaining substantial limitations.

The research supports investigating computational capability at the level of the particular contribution, rather than assuming that a sufficiently capable general-purpose model must perform the entire task.

## Finding 2 — Models can be exploited through different computational methods

The investigations exercised language models through unrestricted generation, constrained decoding, direct probability discrimination and reasoning-enabled generation.

Specialized models were also exercised through semantic encoding, natural-language inference and extractive answer selection.

These are distinct computational methods with different properties.

A model is a computational resource. Its usefulness depends partly on how software employs its capabilities.

This distinction is fundamental to the research and should receive explicit treatment in the TFG.

## Finding 3 — Computational preparation can create reusable information

The semantic encoding experiments demonstrated a substantial difference between the cost of producing representations and the cost of subsequently comparing them.

Later investigations extended this observation through retained vectors, fitted classification counts and prepared numerical information.

Some prepared computations remained usable after restarting the application or disabling the resource that originally produced them.

This provides concrete evidence for the usefulness of retained computational information beyond conventional storage of source material.

## Finding 4 — Different techniques exhibit different guarantees and limitations

The investigations exposed several distinct computational properties.

| Technique | Observed strength | Observed limitation |
|---|---|---|
| Exact comparison | Deterministic evaluation of supplied conditions | Requires appropriately represented information |
| Semantic encoding | Reusable semantic representations | Similarity does not establish relevance |
| Natural-language inference | Evidence relationship estimation | Numerical and compound conditions can fail |
| Extractive QA | Selection of original source spans | Compound requests can exceed the method's contribution |
| Generative transformation | Production of new linguistic formulations | Meaning and constraints can change |
| Statistical classification | Learning from supplied examples | Errors and limited generalization |
| Weighted optimization | Exact optimization of supplied weights in the verified domain | Cannot establish the semantic quality of those weights |

The research supports computational heterogeneity not merely because different techniques are available, but because they possess substantively different computational properties.

## Finding 5 — Structural validity does not establish computational adequacy

This is arguably the most consistently reproduced negative finding.

It appeared in:

- Restricted-output language-model experiments.
- Grammar-constrained selection.
- Source-preserving extraction.
- Linguistic transformation.
- Semantic classification.
- Implementation verification that initially counted unchanged wording as successful transformation.

A computational result can satisfy its structural contract while failing to realize its intended contribution.

This distinction is important both to computational research and to the software engineering methodology employed throughout the project.

## Finding 6 — Composition requires complementary computational contributions

The investigations provide several concrete examples of useful relationships between computational techniques.

Semantic encoding produces representations that can subsequently be compared. Recognition produces observations that preserve source correspondence. Weight computation can be separated from global assignment. Ordinary software can evaluate explicit conditions that learned models fail to resolve reliably.

Conversely, an additional model confirmation step did not improve the investigated selection method.

Composition is therefore not simply the accumulation of computational steps. Its usefulness depends on the properties and contributions of the constituent computations.

The recovered evidence supports this principle, although it does not yet establish the effectiveness of the complete personal assistant.

## Finding 7 — Computational resources have different temporal characteristics

The resource investigations identified substantial differences between initialization costs, individual computations, repeated execution and exploitation of previously prepared information.

| Observed example | Computational implication |
|---|---|
| E5 preparation versus vector scanning | Separate preparation from subsequent exploitation |
| mDeBERTa initialization | Resource initialization can dominate short workloads |
| Repeated OCR execution | Execution conditions and resource reuse affect cost |
| Reasoning-budget exhaustion | Additional computation may fail to produce a usable result |
| Resident Core measurements | Persistent availability is distinct from active computational work |

These observations motivate investigating not only which computation to perform, but also when to perform it and which resulting information to retain.

This connects directly with the original purpose of escorIA.

## Finding 8 — Heterogeneous local computation is technically feasible

The recovered investigations exercised ordinary algorithms, statistical methods, specialized neural models and small generative models on the target personal computer.

They also demonstrated native dependency coexistence, Java integration, source-preserving information acquisition and execution within linked local runtimes.

The evidence supports the technical feasibility of the investigated mechanisms.

It does not establish that every proposed functionality is useful, that the final application has been evaluated, or that its eventual computational repertoire is complete.

---

# A.22. Research evidence inventory

The completed investigation has identified the following principal historical sources for the computational research chapter.

| Historical investigation | Principal contribution | Evidence type |
|---|---|---|
| October local-model exploration | Small-model capability, computational magnitude and restricted inference | Exploratory measurements |
| November encoder proof | Representation correctness, preparation cost and reuse | Numerical and feasibility experiments |
| November generator proof | Semantic failures despite structural compliance | Negative computational experiments |
| November matching proof | Independent verification of global optimization | Algorithmic correctness proof |
| November recognition proof | Spatial and temporal source correspondence | Technical feasibility proof |
| November combined native proof | Heterogeneous local neural execution | Integration feasibility proof |
| November resident resource investigation | Persistent process and compilation costs | Resource measurements |
| December E5 investigations | Relevance limitations and compatible representation reuse | Computational trials |
| December NLI comparison | Specialized model behavior and selective judgment | Comparative investigation and holdout |
| December token probability investigation | Alternative ways of exploiting language models | Computational feasibility and comparative trials |
| December selective resolution investigation | Correctness, abstention and coverage trade-offs | Exploratory evaluation |
| December linguistic transformation trials | Magnitude, reasoning budget and fidelity | Comparative computational trials |
| December extractive QA investigation | Source-preserving extraction and compound-request limitations | Computational feasibility trials |
| December statistical classification | Learning and reuse of fitted information | Small exploratory comparison |
| December algorithmic oracle checks | Exact structural and optimization correctness | Implementation verification |

This inventory deliberately excludes speculative repertoires, unexecuted proposals and the current computational implementations under development.

# A.23. Relevance to the original TFG research

The accumulated evidence provides a coherent basis for developing the computational research chapter around the original question:

**To what extent can useful personal assistance emerge from the engineering and composition of computational methods, software functionality and retained information, without depending entirely on the capabilities of a large generative model?**

The research conducted so far does not fully answer that question. It does, however, establish several important constituent findings:

- Small models can provide bounded computational contributions.
- Specialized techniques provide capabilities that differ from general-purpose generation.
- Previously performed computation can produce independently reusable information.
- Ordinary software can provide exact computational properties that learned models do not guarantee.
- Additional inference and greater model magnitude do not automatically resolve computational deficiencies.
- The investigated heterogeneous techniques can execute locally on ordinary hardware.

The remaining application development and subsequent evaluation will investigate how these findings translate into useful personal assistance.

That separation gives the report a defensible scientific structure: preliminary exploration, computational findings, engineering realization and eventual application evaluation.

---

## Completion of investigation A

I consider the targeted computational research retrieval complete for the purposes of constructing the report.

We now have enough material to develop a substantive chapter covering the original computational motivation, executed investigations, resource observations, positive and negative findings, and their implications for the engineering of escorIA.

The strongest aspect of this material is not the number of techniques investigated. It is the accumulation of knowledge concerning **what computation can contribute, how it can be exploited, what information it can produce for later use, and where its limitations lie.**

---
# B — Concrete engineering investigations

Unlike section A, which examined computational methods and their properties, this investigation concerns the engineering problems encountered while realizing escorIA as an installed personal application.

The relevant material includes technical feasibility experiments, platform-specific behavior, implementation alternatives, integration failures and corrections. Discarded implementations remain relevant where their development produced demonstrable engineering knowledge.

## B.1. JavaFX feasibility and information fidelity

One of the most substantial early engineering investigations concerned the feasibility of implementing the Dashboard using ordinary JavaFX components.

The investigation was not limited to visual prototyping. It examined whether the proposed frontend could faithfully represent, manipulate and inspect the information handled by escorIA.

The expanded experimental suite, recorded in revision `6269744c`, comprised seven groups of mechanism checks.

| Group | Engineering problem | Checks |
|---|---|---:|
| A | Text editor fidelity and character indexing | 2 |
| B | Mapping compiler diagnostics to editable Routine bodies | 8 |
| C | Dynamic compilation and replacement of loaded Routines | 5 |
| D | Collection ordering during table sorting | 2 |
| E | Preservation and presentation of arbitrary textual information | 7 |
| F | Concurrent updates and large execution trees | 3 |
| G | Image annotations and precise decimal input | 3 |
| **Total** | | **30** |

These investigations used Java 25 and JavaFX 25.0.5.1 on Windows.

### B.1.1. Text presentation is not necessarily information preservation

The investigation exposed differences between Java's `String` representation and the behavior of JavaFX text controls.

The tested inputs included:

- LF, CRLF and isolated CR characters.
- Tabs and trailing whitespace.
- Supplementary Unicode characters.
- Unicode line separators.
- NUL and other control characters.

Ordinary textual content could be edited successfully, and JavaFX selection indices corresponded to Java's UTF-16 indexing.

However, certain control characters were removed by the text component. Clipboard insertion could introduce additional losses.

For example, the following original information:

```text
a\u000Cb\u0000c\u0007d
```

was reduced to `abcd` through ordinary text assignment. In one recorded clipboard test, it was reduced further to `ab`.

This matters because escorIA manipulates textual information as computational data, not exclusively as human-readable prose.

A text component that appears to display information correctly may silently alter the information subsequently submitted to an Operation.

### B.1.2. Separating information from its presentation

Several mechanisms were investigated to address this problem:

| Mechanism | Purpose |
|---|---|
| Authoritative Java `String` | Preserve the original information independently of the visual component. |
| Clipboard interception | Prevent silent alteration during insertion. |
| Unicode Control Pictures | Provide visible representations of otherwise invisible characters. |
| Escaped textual representation | Permit lossless editing of arbitrary strings. |
| Offset mapping | Preserve correspondence between original information and displayed text. |

The experiments demonstrated that an escaped representation could survive JavaFX editing and be converted back into the exact original string.

They also demonstrated that positions could be mapped between original and displayed representations.

This is particularly relevant to recognition and extraction Operations, where an outcome may identify a particular span of source information.

**Engineering finding:** faithful information inspection requires distinguishing the computational value from its visual representation.

This finding remains useful independently of the particular Dashboard implementation.

## B.2. Dynamic Java compilation and Routine authoring

A second group of investigations concerned the feasibility of allowing the owner to author executable behavior directly in Java without developing a separate programming language or embedding a general-purpose IDE.

The Dashboard would supply the surrounding class structure, while the owner would edit the body of the Routine.

### B.2.1. Mapping compiler diagnostics

The investigation exercised the standard Java compiler API, particularly `javax.tools.Diagnostic`.

The central problem was that the compiler examines a complete generated Java source file, whereas the owner edits only a portion of that file.

Consequently, a compiler position cannot always be presented directly as an editor position.

Eight checks investigated cases including:

| Case | Engineering difficulty |
|---|---|
| Ordinary multiline body | Generated source introduces an offset. |
| CRLF line endings | Line and character positions must remain consistent. |
| Tabs | Compiler columns may differ from raw character positions. |
| Supplementary Unicode | UTF-16 indexing must be preserved. |
| Missing semicolon | Diagnostic must identify the relevant editable location. |
| Unbalanced braces | Diagnostic may occur outside the supplied body. |
| Premature method closure | Generated structure may become syntactically invalid. |

The experiments established the feasibility of mapping compiler diagnostics into the owner's editable source.

They also exposed cases where a diagnostic could legitimately fall outside that source.

The distinction subsequently became relevant during actual Routine editor development, when diagnostic mapping required further corrections.

### B.2.2. Loading alternative definitions

The historical investigation also evaluated dynamic replacement using separate child class loaders.

Two different definitions of a class with the same generated name were compiled and loaded. An invocation of the first definition remained in progress while the second definition was introduced.

The recorded results established that:

- The two definitions could coexist as distinct loaded Java classes.
- The earlier invocation could finish using its original definition.
- Subsequent invocations could use the replacement definition.
- Invalid source produced a compiler error without replacing the previously callable definition.

Recorded compilation and loading times were:

| Definition | Time |
|---|---:|
| First compilation and loading | 79 ms |
| Second compilation and loading | 47 ms |

These measurements concern a small experimental Routine and include compiler warm-up effects.

The investigation demonstrated that dynamic Java compilation and replacement were technically feasible.

It did not establish that class-loader-based replacement was necessary or preferable for escorIA. Later engineering decisions simplified the application lifecycle and discarded that particular mechanism.

The experimental knowledge remains relevant even though the proposed implementation was superseded.

## B.3. Presentation of ordered computational information

Another investigation identified an unexpected behavior of JavaFX `TableView`.

Sorting a table backed directly by a mutable collection could modify the ordering of that collection.

The recorded experiment began with the order `cab`.

| Presentation mechanism | Backing collection after sorting | Displayed order |
|---|---|---|
| Ordinary mutable table items | `abc` | `abc` |
| `SortedList` | `cab` | `abc` |

For conventional information presentation, this difference may be insignificant.

For escorIA, however, an ordered collection may constitute an Operation input or outcome. Its ordering can carry computational meaning.

Candidate ordering was also shown to influence certain learned selection methods in investigation A.

Allowing a visual sorting action to modify the underlying computational collection could therefore alter subsequent behavior without an explicit modification of the input.

**Engineering finding:** presentation ordering and computational ordering are distinct properties.

The experiment established that JavaFX already provides mechanisms for preserving that distinction without requiring custom table infrastructure.

## B.4. Concurrent observation of execution

The Dashboard feasibility investigation also examined the presentation of large execution trees receiving concurrent background updates.

The experimental mechanism combined:

- JavaFX `TreeTableView` virtualization.
- Fixed-size cells.
- A concurrent update queue.
- Coalescing of pending JavaFX-thread updates.

### B.4.1. Experimental results

| Parameter | Recorded value |
|---|---:|
| Concurrent background updates | 1,200 |
| Background producer threads | 4 |
| Total tree nodes | 1,220 |
| Missing or unloaded parent nodes | 24 |
| JavaFX update batches | 2 |
| Total JavaFX application time | 71.35 ms |

All 1,200 background updates were successfully applied in the recorded experiment.

The investigation demonstrated that a comparatively large execution structure could be represented through standard JavaFX virtualization mechanisms.

It also demonstrated that background updates did not require a separate JavaFX event for every individual observation.

### B.4.2. Engineering significance

escorIA's computational activity is not organized around individual conversational responses.

Routines can invoke other Operations, and execution can produce multiple observations independently of the frontend.

The investigation therefore addressed a concrete engineering concern: whether an inspection interface could represent substantial computational activity without requiring an excessively elaborate presentation architecture.

The results establish mechanism feasibility, not the performance of the final Dashboard under realistic sustained workloads.

## B.5. Spatial correspondence in recognition results

Investigation A recovered experiments demonstrating that OCR could produce recognized information associated with spatial positions in an image.

The Dashboard investigation addressed the complementary engineering problem: displaying those positions accurately.

JavaFX `ImageView` can preserve image proportions while resizing an image inside an available presentation area. This introduces scaling, letterboxing and potentially pixel-snapping effects.

An analytical calculation of the expected image position produced discrepancies of approximately half a pixel in the tested cases.

Using the actual rendered bounds obtained through `ImageView.getBoundsInParent()` reduced the recorded geometric discrepancy to below \(10^{-6}\) pixels.

This is a numerical coordinate-alignment measurement, not a claim about OCR recognition accuracy.

The engineering significance is that source correspondence must survive the transition from computational information to visual inspection.

An OCR result can correctly identify a source region while the frontend incorrectly displays its location.

The experiment established that the standard JavaFX layout information was sufficient to resolve the investigated discrepancy.

## B.6. Precise numerical input

The same experimental suite investigated the use of `TextFormatter` for decimal input.

The comparison concerned two approaches:

| Approach | Property investigated |
|---|---|
| `TextFormatter<String>` | Preserve the editable textual representation while restricting its form. |
| `TextFormatter<BigDecimal>` | Convert editable information into a numerical value through a converter. |

The investigation exposed normalization behavior associated with value conversion.

This is relevant because numerical information can possess representational properties beyond its mathematical magnitude.

For example, `1.00` and `1` represent the same numerical magnitude but may carry different information concerning precision or formatting.

The engineering problem is therefore not simply whether the control accepts decimal numbers. It is whether the chosen representation preserves the properties required by the callable contract.

This investigation complements the earlier findings concerning textual fidelity and ordered collections.

**Primary evidence for B.1–B.6:**

- [JavaFX experimental source, DashboardProofs.java at 6269744c](https://github.com/DidacLL/escorIA/blob/6269744c/.agents/orchestrator/dashboard-design/proofs/DashboardProofs.java?utm_source=chatgpt.com)
- [Recorded experimental results](https://github.com/DidacLL/escorIA/blob/6269744c/.agents/orchestrator/dashboard-design/proofs/evidence.txt?utm_source=chatgpt.com)
- [Experimental scope and execution instructions](https://github.com/DidacLL/escorIA/blob/6269744c/.agents/orchestrator/dashboard-design/proofs/README.md?utm_source=chatgpt.com)

---

## B.7. Prototype constraints and unnecessary architectural complexity

A different engineering investigation arose during the integration of the Stage 1 software design.

Unlike the previous experiments, this investigation concerns the consequences of generalizing a technical prototype beyond its original purpose.

### B.7.1. Propagation of an experimental transport limit

An earlier IPC feasibility prototype used a maximum JSON frame size of 1 MiB.

During subsequent design integration, that experimental constant was promoted into an application-wide transport constraint.

This introduced additional design requirements concerning:

- Pagination of callable and execution information.
- Retrieval of captured values.
- Serialization size calculations.
- Routine source submission.
- Pending interaction information.
- Handling of oversized results.

The original prototype established that local communication using the selected mechanism was feasible.

It did not establish that escorIA required a 1 MiB message limit.

The resulting complexity therefore originated from an implementation assumption rather than an established product requirement.

### B.7.2. Generalized conversion and observation infrastructure

The same integration introduced an elaborate distinction between direct-input codecs, observation representations, versioned identities and reusable values.

This machinery attempted to accommodate generalized extension scenarios that were not required by the product.

A concrete inconsistency appeared in the treatment of paths: an observed relative path could be considered reusable even though the corresponding input decoder required an absolute path.

The problem was not merely the existence of an incorrect path conversion.

The additional infrastructure created several interacting obligations that ordinary application development did not require.

### B.7.3. Engineering correction

Revision `eec7da9` removed the generalized codec obligations and the propagation of the prototype frame limit.

The correction restored a distinction between:

| Application concern | Appropriate responsibility |
|---|---|
| Built-in Operation development | Ordinary Java application development |
| Owner-authored behavior | Java Routine bodies using the available API |
| Internal computation | Ordinary Java values and method calls |
| External communication | Conversion appropriate to the communication boundary |
| Execution inspection | Representation appropriate to the information being inspected |

This historical correction provides a concrete example of architectural complexity emerging through the unjustified generalization of technically valid mechanisms.

A mechanism can work correctly in isolation while its promotion into a system-wide architectural obligation produces an inferior design.

**Primary evidence:** [Design correction and removal of generalized codec obligations, eec7da9](https://github.com/DidacLL/escorIA/commit/eec7da9?utm_source=chatgpt.com).

## B.8. Windows socket communication and Java virtual threads

The subsequent implementation process exposed an actual platform-specific communication problem.

A resident Core invocation returning a large result could stall during communication with the frontend on Windows.

The historical investigation associated this behavior with concurrent virtual-thread socket reading and writing and referenced OpenJDK issue JDK-8334574.

### B.8.1. Evaluated correction

Revision `3a712814` modified both sides of the communication boundary.

| Component | Previous implementation | Corrected implementation |
|---|---|---|
| Core IPC executor | Virtual threads | Platform threads |
| Core connection writer | Virtual thread | Platform thread |
| Dashboard connection writer | Virtual thread | Platform thread |
| Dashboard connection reader | Virtual thread | Platform thread |
| Computational execution executor | Virtual threads | Virtual threads retained |

The correction was deliberately localized to socket communication.

The implementation did not abandon virtual threads throughout the application.

For example, the Core retained:

```java
private final ExecutorService executions =
    Executors.newVirtualThreadPerTaskExecutor();
```

while changing the IPC executor to:

```java
private final ExecutorService ipc =
    Executors.newThreadPerTaskExecutor(
        Thread.ofPlatform().daemon().factory()
    );
```

### B.8.2. Engineering significance

This investigation provides a useful contrast with B.7.

In B.7, additional constraints were introduced without an observed application problem.

In B.8, a concrete implementation problem motivated a focused technical correction.

The latter preserved the broader computational execution design while changing the mechanism responsible for the observed failure.

The historical verification associated this correction with successful communication of a 16 MB result.

The inspected source diff confirms the threading changes. The corresponding execution measurement still requires direct examination of its verification record before inclusion as independently recovered experimental evidence.

**Primary evidence:** [Windows large-frame socket correction, 3a712814](https://github.com/DidacLL/escorIA/commit/3a712814?utm_source=chatgpt.com).

---

## Interim engineering findings

This first increment of investigation B establishes several distinct areas of engineering knowledge.

| Finding | Evidence |
|---|---|
| Visual components can silently alter computational information. | JavaFX text fidelity experiments |
| Ordinary Java compilation can support owner-authored executable behavior. | Compiler and class-loading experiments |
| Presentation state should not inadvertently modify computational state. | Table sorting and numerical editing experiments |
| Standard frontend mechanisms can support substantial execution inspection. | Concurrent execution-tree experiment |
| Source correspondence requires preservation across computational and presentation boundaries. | OCR annotation and text-offset experiments |
| Prototype implementation choices must not automatically become architectural requirements. | Codec and frame-limit correction |
| Platform-specific failures can require localized implementation alternatives. | Windows socket threading correction |

These findings complement investigation A. They concern the software engineering mechanisms necessary to make heterogeneous computation accessible, composable and inspectable through an ordinary personal application.

## B.9. Separating computational execution from its observation

One of the earliest concrete implementation problems concerned the relationship between executing an Operation and recording what occurred during its execution.

The initial executable foundation employed ordinary Java logging to observe Operation entry, completion, failure and reported effects.

However, this introduced a potentially undesirable dependency: a failure in the logging infrastructure could interfere with the execution being observed.

### B.9.1. Failure propagation through logging

The implementation initially performed logging directly around the computational body:

```java
LOG.entering(source, "execute", input);

try {
    O result = body.run();
    LOG.exiting(source, "execute", result);
    return result;
} catch (Exception failure) {
    LOG.throwing(source, "execute", failure);
    throw failure;
}
```

The problem is that logging is itself executable software. A logging handler can fail.

Consequently, a successfully completed computation could be reported as failed because its completion could not be recorded. Similarly, a logging failure could obscure the original computational exception.

The correction introduced a separate observation boundary:

```java
private static void recordObservation(Runnable log) {
    try {
        log.run();
    } catch (RuntimeException failure) {
        System.err.println(
            "Operation observation failed: " + failure
        );
    }
}
```

Entry, completion and failure observations were subsequently performed through this boundary.

The computational body retained its original execution and exception semantics.

### B.9.2. Engineering significance

The correction exposed a distinction between three different events:

| Event | Meaning |
|---|---|
| Computational completion | The Operation completed its intended execution. |
| Computational failure | The Operation encountered a failure during execution. |
| Observation failure | The infrastructure responsible for recording execution encountered a failure. |

These events should not automatically be treated as equivalent.

This distinction became increasingly important as escorIA's execution recording evolved from ordinary logging towards structured, persistent execution information.

The underlying engineering finding is that observability introduces its own execution behavior and failure modes. It must not inadvertently redefine the semantics of the functionality being observed.

**Primary evidence:** [Executable foundation correction, revision 4534cb3e](https://github.com/DidacLL/escorIA/commit/4534cb3e?utm_source=chatgpt.com).

## B.10. Asynchronous persistence of computational activity

The later application implementation investigated a more structured mechanism for retaining execution information using SQLite.

The information being retained included:

- Execution identity and Operation identity.
- Original input and final output.
- Intermediate outputs.
- Execution timestamps and exceptions.
- Optional continuation information.

The engineering problem was not merely how to store these values. It was how to retain them without unnecessarily delaying the computation that produced them.

### B.10.1. Independent database writer

Revision `47befc43` introduced an independent database writer using a single-thread executor.

The SQLite schema distinguished individual executions from their intermediate outputs.

```sql
CREATE TABLE IF NOT EXISTS intermediate_outputs (
    run_id TEXT NOT NULL,
    position INTEGER NOT NULL,
    value TEXT,
    PRIMARY KEY (run_id, position),
    FOREIGN KEY (run_id) REFERENCES runs(id)
)
```

Intermediate outputs could be submitted for recording while the computational execution continued.

The implementation also enabled SQLite write-ahead logging and foreign-key enforcement.

The single writer provided an ordinary mechanism for ordering submitted persistence work without introducing a separate persistence service or distributed infrastructure.

### B.10.2. Serialization is also computational work

A subsequent implementation performed JSON serialization before submitting the resulting data to the database writer.

Although the SQL operation was asynchronous, serialization still occurred on the computational thread.

This was an incomplete separation of responsibilities.

Revision `5bb5b3ef` corrected that distinction by moving both JSON serialization and database writes into the submitted writer task.

Conceptually, the difference was:

| Implementation | Computational thread | Database writer |
|---|---|---|
| Synchronous persistence | Computation, serialization, SQL | — |
| Partially asynchronous persistence | Computation, serialization | SQL |
| Independently recorded execution | Computation, publication | Serialization, SQL |

The final approach removes serialization and SQL execution from the computational thread's immediate work.

This does not make recording computationally free. The application still consumes processing time, memory and storage resources to retain the information. It changes where and when that work occurs.

### B.10.3. Consequences of asynchronous recording

The engineering decision also introduces an important temporal distinction.

An Operation can finish before its persistent representation has been completely written.

Therefore, the following properties are not equivalent:

- The execution has completed.
- Its result is available in memory.
- Its result is available in persistent storage.

The application must preserve this distinction rather than introducing unnecessary waiting merely to make all three events coincide.

There is also a genuine engineering consideration concerning mutable values: deferring serialization means that the writer may observe a referenced object after its publication. The inspected changes do not establish a general solution to that issue.

This is a relevant trade-off to document, not evidence that the asynchronous approach is inherently incorrect.

**Primary evidence:**

- [Asynchronous SQLite recording, revision 47befc43](https://github.com/DidacLL/escorIA/commit/47befc43?utm_source=chatgpt.com).
- [Independent serialization and persistence, revision 5bb5b3ef](https://github.com/DidacLL/escorIA/commit/5bb5b3ef?utm_source=chatgpt.com).

## B.11. Computational implementations and execution instances

The application development exposed another important software engineering distinction: the difference between an Operation and an individual execution of that Operation.

This distinction is especially relevant to computational implementations that maintain expensive resources, such as loaded inference models.

### B.11.1. The initial implementation problem

An earlier implementation stored execution-specific information directly inside the Operation instance:

```java
operation.input = input;
operation.output = null;
operation.intermediateOutputs.clear();
```

This associated the input, output and intermediate results of an execution with the object responsible for implementing the computation.

Such an arrangement is relatively straightforward when every invocation constructs a new object.

However, it becomes problematic when the same computational implementation is reused.

Reusing an Operation could overwrite information associated with a previous execution. Avoiding that problem by always constructing new instances could, in turn, prevent useful reuse of computational resources.

### B.11.2. Separation of responsibilities

Revision `8321a646` transferred execution-specific information into `Run`.

The resulting implementation introduced fields such as:

```java
private final UUID id;
private final Operation<?, ?> operation;
private final Object input;

private final List<Object> intermediateOutputs =
    new ArrayList<>();

private volatile Object output;
```

The distinction became:

| Component | Responsibility |
|---|---|
| Operation | Implements functionality and can maintain resources required by that functionality. |
| Run | Represents an individual execution, including its identity, input, results and state. |

This permits the identity and information of an execution to remain independent of the lifetime of the computational implementation.

### B.11.3. Relationship to the computational research

Investigation A established that certain computational resources exhibit substantial initialization costs.

Examples included loading inference graphs, preparing semantic representations and initializing recognition mechanisms.

The engineering separation between Operations and Runs is relevant to exploiting those properties.

A computational implementation may retain a loaded resource while individual executions produce distinct inputs and results.

This creates an engineering basis for resource reuse without requiring previous execution information to be overwritten.

The source changes establish the separation of responsibilities. They do not, by themselves, establish the performance improvement obtained from reusing any particular model.

**Primary evidence:** [Separation of Operation and Run state, revision 8321a646](https://github.com/DidacLL/escorIA/commit/8321a646?utm_source=chatgpt.com).

## B.12. Ordinary Java composition versus persistence-mediated execution

The same implementation correction exposed an unnecessary relationship between computational composition and persistent execution records.

### B.12.1. Identity-based invocation

An earlier internal invocation interface returned the UUID identifying the execution:

```java
var id = core.run(OperationName.class, input);
```

Obtaining the result subsequently involved resolving the execution identity.

The historical implementation also contained database logic that:

1. Retrieved the Operation class associated with a stored execution.
2. Searched the Operation registry.
3. Resolved its declared output type.
4. Reconstructed the stored value.

This is understandable when retrieving information from a historical execution.

However, it is unnecessary when an executing Routine has just invoked another Operation and needs its result.

The result already exists as a Java object.

### B.12.2. Direct execution references

The correction changed internal invocation to return the actual `Run`:

```java
Run run = core.run(OperationName.class, input);
String result = (String) run.await();
```

The UUID remained available for identifying the execution across sessions.

The distinction can be represented as follows:

```text
Live computational composition

Routine
   │
   ├── invokes Operation
   │
   └── receives Run
          │
          └── obtains Java result


Historical inspection

Execution UUID
   │
   └── persistent execution record
          │
          └── reconstructed information
```

The two access paths serve different purposes.

A live computational composition does not need to serialize its result, wait for a database write, retrieve the stored representation and reconstruct the original value merely to continue executing.

### B.12.3. Engineering significance

This correction is particularly important for escorIA's computational philosophy.

If computational composition imposed serialization and persistence overhead between every constituent Operation, the application would introduce additional costs unrelated to the actual computational problem.

The revised implementation preserves ordinary Java values within live execution and uses persistent representations when their particular properties are required.

This is a concrete realization of separation between computation, communication and retention.

No comparative latency benchmark was recorded in the inspected changes. The removal of the unnecessary database and serialization path is established structurally by the source diff.

**Primary evidence:** [Direct Run references and removal of persistence-mediated result access, revision 8321a646](https://github.com/DidacLL/escorIA/commit/8321a646?utm_source=chatgpt.com).

## B.13. Resumable Java Routines

One of the more distinctive engineering investigations concerned the possibility of continuing owner-authored Java Routines after an interruption.

The challenge was to investigate this capability while preserving ordinary Java programming rather than introducing a workflow language or requiring every Operation to implement a generalized recovery mechanism.

### B.13.1. The language-level problem

Java does not provide an ordinary mechanism for restarting an arbitrary method at an arbitrary source instruction with its previous local variables restored.

Consequently, persisting an execution identifier and its input is insufficient to reconstruct its execution position.

The project investigated source generation as an alternative.

Because escorIA already generates the surrounding Java class for owner-authored Routines, the generator can produce explicit continuation entry points.

### B.13.2. Generated continuation structure

The investigated mechanism uses a switch structure with deliberate fall-through between checkpoint sections.

The following simplified example illustrates the mechanism rather than reproducing the exact historical implementation:

```java
switch (position) {
    case 0: {
        var documents = discoverDocuments(input);

        checkpoint(1, documents);
    }

    case 1: {
        var documents = restoreDocuments();

        return processDocuments(documents);
    }
}
```

A complete implementation must distinguish values available during uninterrupted execution from values restored during continuation.

The important property is that the generated Java source contains explicit entry points. The runtime does not attempt to modify the Java instruction pointer or reconstruct an arbitrary JVM stack.

### B.13.3. Explicit continuation information

The historical implementation represented continuation information through a small record:

```java
record Checkpoint(
    int position,
    Object[] values
) {}
```

This records two distinct properties:

| Property | Purpose |
|---|---|
| Position | Identifies the generated continuation entry point. |
| Values | Retains the information explicitly required at that point. |

The mechanism does not attempt to capture the complete execution environment.

It relies on explicit continuation boundaries and retained values.

This significantly narrows the engineering problem compared with transparent process-level continuation.

### B.13.4. Resolving Java local-variable types

The implementation also investigated a complication arising from ordinary Java syntax.

A Routine author can declare a local variable using `var`:

```java
var documents = discoverDocuments(input);
```

The generated continuation section must reconstruct a declaration with the appropriate Java type.

Inferring that type through textual inspection would require reproducing part of the Java compiler's semantic analysis.

Instead, revision `5bb5b3ef` introduced standard compiler-tree and attribution facilities, including:

```java
import com.sun.source.util.JavacTask;
import com.sun.source.util.Trees;
import com.sun.source.util.TreePath;
```

The generator can therefore examine the compiler's interpretation of the original source.

This is a particularly useful engineering direction: exploit the existing language implementation rather than create a separate type-inference mechanism.

The additional analysis belongs to Routine generation, not to every subsequent execution.

### B.13.5. Limits of the mechanism

The investigated approach concerns explicit continuation of generated Java Routines.

It does not establish transparent recovery of arbitrary Java methods, native inference state, external programs or partially completed filesystem effects.

It also does not establish that repeating work after a checkpoint is always harmless.

Those properties depend on the behavior being composed.

The historical handoff at this revision explicitly records that compilation and runtime verification had not yet been performed. Therefore, this material should be reported as a concrete engineering design and implementation investigation, not as a completed experimental proof of reliable continuation.

**Primary evidence:** [Compiler-assisted Routine continuation and Run-owned checkpoints, revision 5bb5b3ef](https://github.com/DidacLL/escorIA/commit/5bb5b3ef?utm_source=chatgpt.com).

## B.14. Preserving authored source independently of generated implementation

The Routine development process also established a useful distinction between the information supplied by the owner and the implementation generated from that information.

A Routine has an editable Java body, declared types and other authoring information.

The generated class additionally contains application-managed structure, constructors and potentially continuation sections.

Recovering the owner's original source by reverse-engineering the generated class would introduce unnecessary complexity and could lose information.

The implementation instead retained the authoring representation separately through `RoutineSource`.

The resulting relationship is:

```text
Owner-authored RoutineSource
           │
           ├── Retained for subsequent editing
           │
           └── RoutineCompiler
                    │
                    └── Generated Java source
                              │
                              └── Compiled class
```

This allows the generated implementation to evolve without requiring the original authored information to be reconstructed from its transformed representation.

It is another example of a broader distinction identified throughout the project: information and its derived computational representations have different purposes and should not be confused.

**Primary evidence:** [Routine source retention and generated continuation implementation, revision 5bb5b3ef](https://github.com/DidacLL/escorIA/commit/5bb5b3ef?utm_source=chatgpt.com).

---

## B.15. Accumulated engineering knowledge

This increment adds several substantive findings to the earlier JavaFX and communication investigations.

| Engineering dimension | Recovered knowledge |
|---|---|
| Observability | Failure to record execution is distinct from computational failure. |
| Persistence | Serialization and database access can be separated from computational execution. |
| Temporal behavior | Computational completion and persistent availability need not coincide. |
| Resource ownership | Computational implementations and individual executions require different state. |
| Composition | Live Java results do not require persistence-mediated access. |
| Continuation | Generated source can express explicit continuation entry points. |
| Compiler reuse | Java compiler attribution can resolve information required during source generation. |
| Authoring | Original authored information should remain available independently of generated code. |

A particularly interesting relationship is emerging between investigations A and B.

| Computational finding from A | Corresponding engineering investigation in B |
|---|---|
| Expensive resource initialization | Separation of Operation resources from Run state |
| Reusable computational representations | Retention and independent persistence |
| Computational composition | Direct Java invocation and result access |
| Work distributed over time | Explicit Routine continuation |
| Source correspondence | Preservation of authored and observed information |
| Computational resource efficiency | Removal of unnecessary serialization and persistence from execution paths |

--- 

# B — Concrete engineering investigations (continued)

This retrieval recovers four of the original technical feasibility investigations conducted on November 28, before the extensive Stage 1 implementation process.

These are particularly valuable for the report because they establish that several technological decisions were supported by executed proofs rather than merely by architectural reasoning or AI recommendations.

The four investigations concerned:

| Investigation | Engineering question |
|---|---|
| Typed Java callables | Can ordinary Java provide the required computational composition mechanisms? |
| Resident Core and IPC | Can the application operate independently of its interaction surfaces? |
| Packaged Routine compilation | Can an installed application compile owner-authored Java without a separately installed JDK? |
| JavaFX desktop integration | Can standard desktop components realize the intended interaction mechanisms? |

All four were recovered from historical PR #19, at revision `b738fce1694b11fe6cc8fb2de9c38585d88ac2e7`.

## B.16. Feasibility of ordinary Java computational composition

The first investigation examined whether Java 25 already provided sufficient language and runtime mechanisms to realize escorIA's callable model.

The experimental implementation deliberately avoided external dependencies and build frameworks. It used the standard JDK, ordinary Java classes and interfaces, the compiler API and Java logging.

Compilation with `javac --release 25 -Xlint:all` completed without errors or warnings.

Seven experimental groups were executed successfully.

| Group | Investigated mechanism | Result |
|---|---|---|
| P1 | Typed invocation of standalone Operations | Passed |
| P2 | Explicit conformance to functional interfaces | Passed |
| P3 | Compilation of owner-authored Routine bodies | Passed |
| P4 | Selection between alternative implementations and failure propagation | Passed |
| P5 | Generic types and type erasure | Passed |
| P6 | Nested execution observation and concurrent invocation | Passed |
| P7 | Java authoring restrictions and compiler behavior | Passed |

The particular callable API used in these experiments was subsequently superseded. The Java language and JVM findings remain relevant.

### B.16.1. Functional equivalence cannot be inferred from type signatures

The investigation constructed two computational implementations with identical input and output types.

Only one explicitly implemented the functional interface associated with the intended computational contribution.

Java successfully distinguished between them.

This established the feasibility of using nominal interface conformance to express an intentional relationship between different implementations.

For example, two computations may both accept textual information and return a numerical value without performing the same kind of computation.

Their type signatures alone do not establish that they are interchangeable.

This engineering finding complements the computational adequacy findings recovered in investigation A.

Java interfaces can express a declared functional relationship, although they cannot establish that an implementation actually satisfies its intended semantics.

### B.16.2. Type erasure and runtime discovery

The investigation also exposed concrete limitations of Java's generic type system when combined with runtime discovery.

Consider the following illustrative interface:

```java
interface Compare<T> {
    double compare(T first, T second);
}
```

A runtime lookup using only `Compare.class` cannot distinguish between implementations operating on textual information and implementations operating on waveform information.

The experiment demonstrated that an incorrect invocation could produce a `ClassCastException`.

Concrete specialized interfaces provided a means of expressing distinctions that remained available at runtime:

```java
interface CompareText extends Compare<String> {}

interface CompareWaveform extends Compare<Waveform> {}
```

The experiment also established that implementing `Compare<String>` directly does not make a class an implementation of `CompareText`.

Java's nominal type system preserves that distinction.

A separate compiler probe demonstrated the difficulty of expressing parameterized standalone callable contracts using only `Class<I>` and `Class<O>`:

```java
List.class
Optional.class
```

These class literals do not carry the generic parameters required to distinguish `List<String>` from other list types.

**Engineering finding:** compile-time generic typing and runtime callable discovery possess different information requirements.

This is a genuine language-level constraint, independently of the particular registry or callable API eventually selected.

It also provides historical context for the later discussions concerning concrete Java classes, records, reflection types and serialization metadata.

### B.16.3. Generated classes and JVM package identity

Another experiment exposed a subtle distinction between Java source-level packages and JVM runtime packages.

A generated Routine was placed in a package with the same name as an existing application class. The Java compiler accepted access to a protected method.

However, loading the generated class through a separate child class loader produced:

```text
java.lang.VerifyError:
Bad access to protected data in invokevirtual
```

The classes shared a textual package name but belonged to different runtime packages because their defining class loaders differed.

Using a separate generated package caused the inappropriate access to be rejected during compilation instead.

This is a concrete example of a program that passes source compilation but fails JVM verification because of its loading context.

The finding remains useful even though the eventual application abandoned the investigated dynamic class-loader replacement mechanism.

### B.16.4. Practical limits of method-body authoring

The investigation compiled four owner-authored Java bodies after wrapping them in generated classes.

It also examined which ordinary Java constructs remained available within a method-body-only editor.

| Construct | Observed behavior |
|---|---|
| Local variables | Supported |
| Local records | Supported |
| Local classes | Supported |
| Lambda expressions | Supported |
| Nested method declarations | Rejected by the compiler |
| Unimported external types | Rejected unless fully qualified |

These observations establish that substantial Java functionality remains available without exposing the surrounding class structure to the owner.

They also identify genuine constraints of the authoring approach, rather than artificial restrictions imposed by escorIA.

The experiment therefore supports the feasibility of using Java itself as the composition language without developing a separate language implementation.

**Primary evidence:** [Typed Callable Model and Routine Composition — experimental report](https://github.com/DidacLL/escorIA/blob/b738fce1694b11fe6cc8fb2de9c38585d88ac2e7/.agents/worker/technical-feasibility/callable-java/REPORT.md?utm_source=chatgpt.com).

## B.17. Execution observation, concurrency and mutable information

The same investigation contains additional findings that deserve independent treatment because they directly concern the engineering of computational activity.

### B.17.1. Nested execution observation

The proof executed a three-level composition involving Routines and individual Operations.

Seven callable invocations were observed, with their corresponding parent identities.

Ordinary Java helper methods were not recorded as separate computational executions.

The experiment demonstrated that observation could be attached to a defined callable boundary without requiring instrumentation of every Java method.

This is relevant to escorIA because the distinction between an Operation and an ordinary implementation detail has computational and inspection significance.

The recorded execution structure reflected the composition of callable functionality rather than the complete Java call stack.

### B.17.2. Concurrent execution context

The investigation exercised overlapping executions using both platform threads and Java virtual threads.

The experimental `ThreadLocal` mechanism successfully isolated their observation contexts.

It also verified cleanup following three distinct failure types:

| Failure type | Observed behavior |
|---|---|
| `IOException` | Original exception propagated |
| `IllegalStateException` | Original exception propagated |
| `AssertionError` | Original error propagated |

Reused worker threads did not retain the preceding execution context.

A separate experiment created an ordinary child thread from owner-authored code. Its invocation was recorded, but without an inherited parent execution identity.

This exposed a boundary of thread-local execution context: creating a new thread does not automatically preserve every relationship established in the originating thread.

The result is useful historical evidence for the later investigations into caller provenance and nested Run relationships.

### B.17.3. Live object identity versus historical snapshots

One of the most important findings in this retrieval concerns mutable Java objects.

The proof passed a mutable object directly through a callable boundary and verified that its reference identity was preserved:

```java
original == received
```

The object was then modified during execution and again after the result had been returned.

The experiment demonstrated that capturing entry and exit snapshots before the corresponding mutations preserved the historical observation.

Without such capture, retaining only a reference to a mutable object would not necessarily preserve its earlier state.

This establishes two distinct requirements:

| Requirement | Meaning |
|---|---|
| Live computational identity | Computations can operate on ordinary shared Java references. |
| Historical information fidelity | Recorded information should represent the relevant state at the time being observed. |

This finding is especially valuable because it provides actual historical experimental evidence for the mutable-value concern identified in B.10.

The later decision to perform serialization asynchronously introduces a trade-off with eager historical capture. The earlier experiment establishes that the concern is real, but does not establish which recording mechanism should ultimately be used.

It should therefore be preserved as engineering knowledge rather than converted into a new architectural obligation.

**Primary evidence:** [Callable proof, P6 and finding 9 — observation and mutation experiments](https://github.com/DidacLL/escorIA/blob/b738fce1694b11fe6cc8fb2de9c38585d88ac2e7/.agents/worker/technical-feasibility/callable-java/REPORT.md?utm_source=chatgpt.com).

## B.18. Independent resident application and local communication

The next feasibility investigation addressed the separation between escorIA's resident computational process and its interaction surfaces.

A small experimental Core and client were implemented using only the Java 25 standard library.

The experiment was executed in two environments:

| Environment | Result |
|---|---|
| Windows 10 x64 | All proofs passed |
| Ubuntu under WSL2 | All proofs passed |

The experimental communication mechanism employed local TCP sockets and UTF-8 JSON messages.

### B.18.1. Process independence and reattachment

The investigation executed the following sequence:

1. Start the experimental resident Core.
2. Connect an independent client.
3. Terminate the client.
4. Verify that the Core remains active.
5. Connect another client.
6. Verify that it reaches the same resident session.

The sequence completed successfully in both environments.

This provides direct feasibility evidence for an important product property: computational activity can exist independently of the frontend through which it was initiated or inspected.

The experiment did not require a separate service manager, message broker or application server framework.

### B.18.2. Independent request completion

Two requests were submitted in sequence.

The first contained a deliberate 300 ms delay. The second contained no delay.

The observed response order was:

```text
[fast, slow]
```

Despite being submitted later, the second request completed first.

Request identities allowed the client to associate both responses with their originating requests.

This establishes that request submission order and computational completion order need not coincide.

It also demonstrates the feasibility of concurrent local communication without imposing sequential execution on unrelated computational work.

### B.18.3. Waiting does not necessarily block unrelated work

A separate experiment suspended one computational invocation while waiting for an externally supplied value.

An independent invocation completed while the first remained suspended.

The waiting invocation subsequently continued after receiving its value.

The proof used Java futures and virtual threads.

This is useful evidence of independent waiting and execution. It does not imply that escorIA requires the particular owner-interaction abstraction employed by the historical prototype.

The relevant engineering finding is narrower and more general: suspended work need not prevent unrelated work from completing.

### B.18.4. Process coordination and communication compatibility

The investigation also exercised several ordinary operating-system and Java mechanisms.

| Investigated mechanism | Recorded result |
|---|---|
| File locking | Duplicate experimental Core process rejected |
| Windows file ACL | Owner-restricted descriptor created |
| POSIX permissions | Descriptor restricted to `rw-------` |
| Session identity | Preserved across client reattachment |
| Protocol compatibility | Incompatible client/Core combination detected |
| Execution observations | Three records retained and inspected |

These results establish the feasibility of the individual mechanisms.

They do not establish that every mechanism was necessary in the eventual application. Several associated design decisions were subsequently simplified.

### B.18.5. Relationship to the later Windows communication failure

The November proof successfully employed virtual threads for its communication workload.

The December investigation recovered in B.8 subsequently encountered a large-result communication stall and introduced platform threads for socket reading and writing.

These results are not contradictory.

The earlier proof established feasibility within its investigated workload. The later implementation exposed a condition that the earlier workload had not exercised.

This is a particularly useful example for the engineering methodology chapter: successful feasibility testing reduces uncertainty about a mechanism, but does not eliminate the need to investigate problems encountered during integration.

**Primary evidence:** [Core, IPC, Detachment and Waiting Calls — proof report](https://github.com/DidacLL/escorIA/blob/b738fce1694b11fe6cc8fb2de9c38585d88ac2e7/.agents/worker/technical-feasibility/core-ipc/REPORT.md?utm_source=chatgpt.com).

## B.19. Java compilation within a self-contained application

Another important investigation concerned the practical distribution of escorIA.

The product is intended to be an installed personal application rather than a development environment that requires the owner to configure a Java toolchain manually.

However, owner-authored Routines require Java compilation capability.

The investigation therefore examined whether that capability could be included within the application's own Java runtime.

### B.19.1. Runtime construction

The experimental application was packaged using standard JDK tools:

| Tool | Purpose |
|---|---|
| `javac` | Compile the experimental application |
| `jar` | Package its classes and shared API |
| `jlink` | Construct a dedicated Java runtime |
| `jpackage` | Produce a native application image and launcher |

The linked runtime included four Java modules:

```text
java.base
java.compiler
jdk.compiler
jdk.zipfs
```

The resulting application supplied its own compiler and used its packaged application JAR as the compilation classpath.

### B.19.2. Independence from the development environment

The Windows launcher was executed with its environment deliberately restricted.

The system `PATH` was limited to Windows system directories, while Java-related environment variables were unset.

The running application reported that its Java home and classpath belonged to the generated application image.

The compiler module was available inside that runtime.

This established that the experimental application could perform Java compilation without locating a separate developer JDK through the environment.

### B.19.3. Executed authoring workflow

The investigation exercised an actual sequence of source editing, compilation and execution.

| Step | Recorded outcome |
|---|---|
| Save an authored Java body | Source retained |
| Reopen the body | Original source recovered verbatim |
| Generate and compile a Routine | Compilation succeeded |
| Invoke through the shared Java API | Returned `HELLO!` |
| Introduce an invalid method call | Compiler diagnostic returned |
| Reopen the invalid source | Source remained available |
| Invoke the previously compiled definition | Returned `HELLO!` |
| Correct and recompile the body | Compilation succeeded |
| Invoke the corrected definition | Returned `HELLO?` |

Two Windows runs completed successfully.

A supplementary Linux application-image run under WSL2 also completed successfully.

The class-loader-based replacement mechanism used in the proof is not an obligation for the current implementation. The important result is the demonstrated availability of compilation, source retention, diagnostics and ordinary typed invocation within a self-contained runtime.

### B.19.4. Engineering significance

This investigation established that the proposed authoring mechanism did not inherently require:

- A separately installed JDK.
- An external compiler service.
- A general-purpose IDE.
- A custom programming language.
- A remote compilation environment.

The required compiler capability could be distributed as part of the application.

This is a substantive feasibility result for the product's intended installation and ownership model.

However, the experiment produced application images rather than MSI installers. It did not establish clean-machine installation, upgrade behavior or complete application distribution.

**Primary evidence:** [Packaged Routine compilation proof — Windows and supplementary WSL2 execution](https://github.com/DidacLL/escorIA/blob/b738fce1694b11fe6cc8fb2de9c38585d88ac2e7/.agents/worker/technical-feasibility/packaged-routine/RESULT.md?utm_source=chatgpt.com).

## B.20. JavaFX integration with the Windows desktop

The fourth recovered investigation addressed the feasibility of the intended desktop interaction mechanisms.

It examined two independent concerns: ordinary Dashboard authoring behavior and the possibility of a lightweight transparent companion surface.

The latter belonged to prospective Stage 2 functionality, but its feasibility was investigated during Stage 1.

### B.20.1. Editing while computational work remains pending

An interactive Windows experiment exercised a multiline Java editor while a background computation remained suspended.

The owner could modify, save and reopen the source while the computation waited.

The saved source contained 57 UTF-8 bytes, including the accented text `café`.

A second background computation completed before the waiting computation was released.

The experiment established that standard JavaFX event handling and background Java execution could support independent editing and computational activity.

It did not measure responsiveness under sustained CPU load or large-document editing.

### B.20.2. Transparent desktop companion

The experiment created an independent JavaFX window using a transparent stage and scene.

A second application window supplied a known background color against which transparency, stacking and opacity could be measured.

The background color was `#204080`; the companion's visible region used `#e04020`.

Actual desktop pixels were sampled under five conditions.

| Condition | Transparent region | Companion region |
|---|---|---|
| Topmost disabled | `#204080` | `#204080` |
| Topmost enabled, full opacity | `#204080` | `#e04020` |
| Topmost enabled, 50% opacity | `#204080` | `#804050` |
| Full opacity restored | `#204080` | `#e04020` |
| Topmost disabled again | `#204080` | `#204080` |

These observations established the expected transparency, opacity blending and window stacking behavior under the investigated conditions.

The experiment also verified that a mouse click in a fully transparent region reached the underlying application, while a click in the painted region reached the companion.

### B.20.3. Negative result and correction

An initial experiment configured a transparent stage and scene but retained the default JavaFX root background.

The supposedly transparent region displayed:

```text
#f4f4f4
```

rather than the underlying application's background.

Explicitly configuring the root background as transparent corrected the behavior.

This is a small but genuine engineering finding: window transparency depends on the combined rendering configuration, not solely on the native window style.

The investigation also identified that individual window captures could omit an overlapping companion. Sampling the composed desktop provided more appropriate evidence of actual stacking behavior.

### B.20.4. Product significance

The proof established that the investigated companion mechanisms could be realized using ordinary JavaFX desktop facilities.

It did not require a custom Windows compositor or native overlay framework.

This supports the feasibility of future interaction surfaces while preserving their independence from the computational Core.

The experiment does not constitute a completed companion implementation or establish behavior across multiple monitors, fullscreen applications, different DPI configurations or other operating systems.

**Primary evidence:** [JavaFX desktop feasibility on Windows — experimental report](https://github.com/DidacLL/escorIA/blob/b738fce1694b11fe6cc8fb2de9c38585d88ac2e7/.agents/worker/technical-feasibility/javafx-windows/REPORT.md?utm_source=chatgpt.com).

---

## B.21. Relationship between the initial feasibility research and subsequent development

The four recovered investigations provide a particularly useful historical foundation for explaining the project's technological decisions.

| Early engineering uncertainty | Recovered feasibility evidence |
|---|---|
| Whether Java could express callable composition | Seven executed language and runtime proof groups |
| Whether owner-authored behavior could remain ordinary Java | Compilation and execution of supplied method bodies |
| Whether execution relationships could be observed | Nested and concurrent callable observations |
| Whether the Core could remain independent of its frontend | Process detachment and reattachment |
| Whether unrelated work could complete independently | Concurrent requests and suspended execution |
| Whether compilation could be distributed with the application | Self-contained linked runtime experiments |
| Whether JavaFX could support desktop interaction | Interactive authoring and transparent-window proofs |

These experiments also help explain the later development difficulties.

The technological foundations were substantially investigated before production implementation began. Many subsequent difficulties therefore did not originate from an absence of suitable Java mechanisms.

Instead, they arose while translating the product's requirements and the established technical knowledge into a coherent application.

This distinction will be important when analyzing the extensive implementation rework and discarded AI contributions.

## B.22. Evidence classification

The recovered material should be incorporated into the report according to what each investigation actually establishes.

| Evidence category | Recovered examples |
|---|---|
| Language feasibility | Java interfaces, generics, local records and lambdas |
| JVM behavior | Runtime package identity and class loading |
| Concurrency correctness | Independent execution contexts and response correlation |
| Information fidelity | Mutable-object snapshots and source preservation |
| Deployment feasibility | Linked runtime containing the Java compiler |
| Process integration | Independent Core lifetime and client reattachment |
| Desktop integration | JavaFX transparency, opacity and stacking |
| Resource feasibility | Resident-process measurements recovered in A.7 |

This avoids presenting every technical proof as a benchmark or every historical prototype as an accepted implementation.

# B — Concrete engineering investigations (continued)

This increment examines the transition from isolated feasibility proofs to integrated application verification during December.

The distinction is important. The November experiments established that individual mechanisms were technically feasible. The December development investigated whether those mechanisms could operate together through actual application processes, communication boundaries, persistent information, native libraries and operating-system facilities.

Although these application implementations were subsequently discarded, several integration problems and their corresponding investigations produced valuable engineering knowledge.

## B.23. Verification through actual application boundaries

The December resident application investigation introduced a verification program that exercised the production Core through the production Dashboard client.

Rather than invoking isolated Java methods directly, the verification launched a separate Core process, established communication and inspected the resulting execution information.

The verification program, `ResidentCoreCheck.java`, exercised several application lifecycles within a temporary data directory.

| Verification dimension | Mechanism exercised |
|---|---|
| Process lifecycle | Launch, duplicate launch, termination and restart |
| Communication | Production client and Core endpoints |
| Callable discovery | Actual registered functionality |
| Routine authoring | Saving, compilation, correction and subsequent loading |
| Computational composition | Nested calls through ordinary Java |
| Persistent information | Inspection of previous execution outcomes |
| Failure behavior | Invalid inputs, computational exceptions and interrupted execution |
| Information fidelity | Unicode, binary information, decimal values, durations and images |

This represented a substantive advance in verification methodology compared with the earlier isolated proofs.

The same application boundaries used by the frontend were exercised by the verification program. Consequently, the investigation could expose defects arising from interactions between components even when their individual mechanisms worked correctly.

### B.23.1. Distinguishing rejected requests from failed computations

The verification exercised three invalid invocation requests:

- A numerical value supplied where a path representation was expected.
- A relative path rejected by the historical callable contract.
- An identifier referring to nonexistent functionality.

The verification required that these rejected requests did not create execution records.

A separate case invoked existing functionality with an appropriately represented but nonexistent file. That invocation produced an actual computational failure.

The distinction was therefore between a request that could not be admitted as a valid invocation and an admitted computation that subsequently encountered a failure.

This is useful engineering knowledge because communication validation and computational execution are different responsibilities.

The historical restriction concerning relative paths is not itself a finding to preserve. It was an implementation policy exercised by the verification.

### B.23.2. Preservation of nested computational failures

A Routine invoked the file-properties Operation with a nonexistent file.

The verification required both the nested Operation and the enclosing Routine to retain the original exception type:

```java
java.nio.file.NoSuchFileException
```

This checked that computational composition did not replace a meaningful underlying failure with an unrelated generic application error.

The engineering significance is that composition must preserve useful failure information across callable boundaries.

**Primary evidence:** [ResidentCoreCheck.java — historical Plan B integration verification](https://github.com/DidacLL/escorIA/blob/413947f8879664961668b27befec560293c21924/verification/ResidentCoreCheck.java?utm_source=chatgpt.com).

## B.24. Information fidelity across process boundaries

The resident application verification exercised information types whose properties could easily be lost during conversion, communication or persistence.

This extends the JavaFX information-fidelity investigations recovered in B.1 and B.6.

### B.24.1. Representative information values

| Information type | Verification fixture |
|---|---|
| Filesystem path | `café-測試.txt` |
| Java source | Accented text, supplementary Unicode, tabs and CRLF |
| Decimal information | `1234567890123456789.0012300` |
| Temporal duration | One nanosecond |
| Binary information | Exact byte-array comparison |
| Raster image | Actual loaded image and inspected representation |
| Textual input | Empty strings and surrounding whitespace |

These fixtures were not selected to measure computational quality. They exercised representational properties across the application boundary.

### B.24.2. Decimal magnitude and scale

The verification used the following exact decimal value:

```java
new BigDecimal("1234567890123456789.0012300")
```

The inspected representation was required to preserve:

```text
1234567890123456789.0012300
```

This is a more demanding check than comparing numerical magnitude alone.

Conversion through a binary floating-point representation could lose precision. Normalization could remove trailing zeros and therefore change the decimal scale.

The verification checked both properties.

This finding is relevant to computational information that may subsequently participate in exact arithmetic, statistical accumulation or further transformation.

### B.24.3. Temporal precision

The verification also returned:

```java
Duration.ofNanos(1)
```

The expected inspected representation was:

```text
PT0.000000001S
```

The fixture exercised preservation of temporal precision below milliseconds.

The broader engineering finding is that communication and inspection representations must accommodate the properties of the actual Java values rather than silently reducing them to convenient frontend types.

### B.24.4. Binary information

The verification read a file through an authored Routine, obtained its recorded binary representation, decoded it and compared the resulting bytes against the original file.

This established an exact verification condition.

Unlike semantic computation, binary fidelity admits a direct equality test. No subjective assessment or approximate comparison is necessary.

The same principle was subsequently applied to substantially larger information values.

**Primary evidence:** [Resident application information-fidelity checks](https://github.com/DidacLL/escorIA/blob/413947f8879664961668b27befec560293c21924/verification/ResidentCoreCheck.java?utm_source=chatgpt.com).

## B.25. Large information values and the Windows communication failure

The Plan J verification record provides the missing execution evidence associated with the Windows socket correction identified in B.8.

The original resident regression witness generated a deterministic binary fixture containing 16,000,000 bytes.

The fixture was written to a file, read through an authored Routine and retrieved through execution inspection.

The returned information was then compared byte-for-byte against the original fixture.

### B.25.1. Observed failure

The verification initially stalled while inspecting the large binary result.

Both communication endpoints were observed waiting in Java socket polling.

The behavior was consistent with a reported Windows virtual-thread polling issue in OpenJDK.

This was not merely a theoretical concurrency concern. It was an integration failure encountered during an actual application verification journey.

### B.25.2. Correction and subsequent execution

The Core and client socket workers were changed to platform threads.

The historical verification subsequently reported successful execution of:

| Verification | Recorded outcome |
|---|---|
| Resident application regression witness | Passed |
| 16 MB binary result inspection | Passed |
| 16 MB write argument | Passed |
| Plan J production integration witness | Passed |
| Clean Java 25 Maven reactor | Passed |
| Foundation verification | Passed |

Computational execution could continue employing virtual threads independently of the socket communication correction.

### B.25.3. Engineering significance

This investigation provides a particularly complete engineering case study:

| Stage | Evidence |
|---|---|
| Initial feasibility | Small local IPC experiments passed |
| Integration | Larger computational information exercised |
| Failure | Communication stalled |
| Diagnosis | Both endpoints observed in socket polling |
| Alternative | Platform-thread communication workers |
| Regression | Existing verification journeys rerun |
| Outcome | Large information transfer completed |

The investigation also reinforces the earlier rejection of the arbitrary 1 MiB transport constraint.

The actual problem was not resolved by prohibiting larger information values. It was resolved by investigating and correcting the communication mechanism.

**Primary evidence:**

- [Plan J executed integration verification](https://github.com/DidacLL/escorIA/blob/549331f707ce47863ad63232fad9945411a1d81f/.agents/orchestrator/stage1-computer-functionality/VERIFICATION.md?utm_source=chatgpt.com).
- [Windows socket correction, revision 3a712814](https://github.com/DidacLL/escorIA/commit/3a712814?utm_source=chatgpt.com).
- [Associated OpenJDK investigation](https://github.com/openjdk/jdk/pull/33297?utm_source=chatgpt.com).

## B.26. Persistent information following abnormal termination

The resident application verification also investigated behavior following forced process termination.

This differs from an orderly shutdown because the application may not have completed its ordinary recording and cleanup procedures.

### B.26.1. Interrupted recording

The verification forcibly terminated the Core while an execution remained incomplete.

It then appended an incomplete JSON record containing a truncated UTF-8 character to the corresponding historical log.

The next Core instance was required to:

- Start despite the stale process descriptor.
- Inspect historical information despite the damaged log tail.
- Preserve previously completed outcomes.
- Preserve previously recorded failures.
- Distinguish the interrupted execution from completed executions.

The historical representation used the state `noRecordedEnd` for the interrupted execution.

That state name belongs to the discarded implementation. The underlying engineering distinction remains relevant: the absence of a recorded completion must not be interpreted as evidence of successful completion.

### B.26.2. Partial persistence and historical interpretation

An interrupted process may leave several kinds of information:

| Retained information | What it establishes |
|---|---|
| Execution entry | The execution was recorded as having started |
| Intermediate observation | Some activity was recorded |
| Final result | A result was recorded |
| Failure record | A failure was recorded |
| Missing completion | No completion was successfully recorded |

These properties should not be conflated.

In particular, an incomplete historical record does not necessarily reveal the exact point at which the computation stopped.

Nor does it establish whether an external effect occurred immediately before termination.

This investigation is therefore relevant to both historical inspection and the later engineering of explicitly resumable Routines.

It does not establish that arbitrary interrupted computations can safely be resumed.

**Primary evidence:** [ResidentCoreCheck.java — forced termination and damaged-history verification](https://github.com/DidacLL/escorIA/blob/413947f8879664961668b27befec560293c21924/verification/ResidentCoreCheck.java?utm_source=chatgpt.com).

## B.27. Filesystem integration and ordinary operating-system semantics

The December computer-functionality investigation exercised actual Windows filesystem behavior rather than simulated filesystem abstractions.

The verification included a variety of path, encoding and filesystem conditions.

| Investigated condition | Recorded coverage |
|---|---|
| Unicode filenames | Exercised |
| Hidden files | Exercised |
| UTF-8 and UTF-16LE | Strict reading and writing exercised |
| Binary files | Exact byte preservation |
| Missing and inaccessible resources | Failure behavior exercised |
| Same-file aliases | Exercised |
| Symbolic links | Exercised |
| Windows junctions | Exercised |
| Long paths | 420-character path exercised |

These are useful technical proofs because escorIA's intended environment is the owner's actual computer, with its existing files, applications and operating-system behavior.

### B.27.1. Symbolic links and unjustified application restrictions

An earlier implementation rejected explicit regular-file paths when their final component was a symbolic link.

The historical correction removed that blanket restriction.

Ordinary Java NIO resolution was subsequently used for reads and writes, while copy and move operations retained the native semantics associated with their supplied path entries.

Discovery retained its separate traversal behavior.

This distinction is significant.

Explicitly operating on a supplied filesystem path and recursively discovering filesystem entries are different computational activities. They do not necessarily require identical link-handling behavior.

The corrected verification exercised an explicit destination link and an ordinary source path on Windows.

The finding is not that every filesystem operation should follow symbolic links indiscriminately. It is that the intended operation and existing filesystem semantics should determine the behavior, rather than a generalized restriction invented independently of the product.

### B.27.2. PDF extraction restrictions

A similar issue appeared in document acquisition.

The earlier implementation refused extraction from certain readable PDF documents carrying an extraction-permission flag.

The historical owner correction removed that additional application-level gate, and the recovery verification exercised a readable PDF carrying the flag.

This is another example of a distinction between technical inability to access information and an application policy that unnecessarily prevents access.

These corrections are relevant to the engineering report because they demonstrate how additional software behavior can interfere with the intended functionality even when the underlying technical mechanism is available.

**Primary evidence:** [Plan J filesystem and document verification, including owner-sovereignty corrections](https://github.com/DidacLL/escorIA/blob/549331f707ce47863ad63232fad9945411a1d81f/.agents/orchestrator/stage1-computer-functionality/VERIFICATION.md?utm_source=chatgpt.com).

## B.28. Document acquisition and preservation of source correspondence

The same investigation exercised document formats containing information that cannot be represented adequately by a single extracted string.

### B.28.1. DOCX acquisition

The verification exercised Unicode paragraphs and tables from DOCX documents.

The engineering concern was preservation of the document's textual information and structure through acquisition.

This differs from simply verifying that a document library can open a file.

### B.28.2. PDF acquisition and rasterization

The PDF verification exercised:

| Property | Investigated conditions |
|---|---|
| Page identity | Original page references |
| Empty content | Blank pages |
| Rendering resolution | 150 and 300 DPI |
| Page geometry | Crop and rotation |
| Invalid documents | Failure behavior |
| Password-required documents | Failure behavior |
| Unsupported codecs | Failure behavior |

A subsequent production transport witness inspected a persisted PDF raster after restarting the application.

This connected document acquisition, communication, retention and subsequent inspection.

### B.28.3. Composition of acquisition and recognition

An authored Routine rendered a scanned PDF page and supplied the resulting image to OCR.

Another retained a speech transcript in a file.

These historical integration witnesses are valuable because they exercised actual composition between heterogeneous computational contributions.

They should not be presented as accepted current Routines or as evidence that the final repertoire is complete.

They demonstrate that document acquisition, recognition, ordinary Java composition and retained information could participate in the same application execution.

This is one of the more concrete connections between investigations A and B.

## B.29. Integration with installed applications and external processes

The computer-functionality investigation also examined the interaction between Java and existing Windows facilities.

This is particularly relevant to escorIA because the application is intended to complement the owner's computing environment rather than replace it.

### B.29.1. Literal argument preservation

A configured executable was launched with supplied Unicode arguments.

The receiving executable verified the actual arguments it received.

The investigation also exercised empty arguments.

This is an important distinction in process integration: constructing a visually plausible command string does not establish that the receiving program obtains the intended argument sequence.

The verification examined the receiving side rather than merely checking the launcher's representation.

### B.29.2. Installed Windows applications

The investigation launched Character Map and Calculator using their actual Windows application identities through `AppsFolder`.

This established the feasibility of invoking installed applications that are not necessarily represented by an ordinary executable path.

The result supports integration with existing desktop functionality without requiring escorIA to implement that functionality itself.

### B.29.3. Registered URI handlers

A particularly useful negative result concerned Java's standard desktop integration.

The investigated Windows implementation of:

```java
Desktop.browse(uri)
```

opened the default browser for a custom URI scheme rather than dispatching the URI to its registered Windows handler.

This did not satisfy the intended operating-system dispatch behavior.

A Windows PowerShell STA helper was subsequently used.

The verification exercised disposable registered file and URI handlers and confirmed that the supplied targets reached their intended handlers.

The engineering finding is that a cross-platform Java abstraction does not necessarily expose the complete semantics of the underlying operating-system facility.

A localized platform-specific implementation can therefore be necessary even when a standard Java method appears superficially appropriate.

### B.29.4. External process completion and stream handling

The program-execution verification also exercised several conditions that can cause ordinary process integrations to fail.

| Condition | Engineering concern |
|---|---|
| Large simultaneous stdout and stderr | Stream consumption and potential blocking |
| Unicode and empty arguments | Argument fidelity |
| Strict stdin encoding | Information preservation |
| Invalid output bytes | Decoding failure |
| Nonzero exit status | External computation failure |
| Timeout | Bounded waiting |
| Descendant retaining an inherited pipe | Delayed stream closure after process completion |

The final case is particularly interesting.

The termination of the directly launched process does not necessarily imply that every associated output stream has closed. A descendant process may retain an inherited pipe.

The verification exercised bounded return under that condition.

This is useful engineering knowledge for any personal assistant that can invoke ordinary installed programs and scripts.

**Primary evidence for B.28–B.29:** [Plan J production computer-functionality verification](https://github.com/DidacLL/escorIA/blob/549331f707ce47863ad63232fad9945411a1d81f/.agents/orchestrator/stage1-computer-functionality/VERIFICATION.md?utm_source=chatgpt.com).

## B.30. Native computational libraries within a Java application

Investigation A recovered the computational behavior of OCR, speech recognition and specialized neural inference.

The corresponding engineering problem was how to make these heterogeneous native implementations coexist within an ordinary Java application.

The December integration record identifies several concrete dependency and runtime considerations.

| Component | Engineering consideration |
|---|---|
| Tesseract | Tess4J and corresponding native libraries |
| Vosk | Distribution of four associated Windows x64 DLLs |
| JNA | Consistent dependency version |
| PDFBox | Dependency exclusions in the Maven configuration |
| Java 25 | Explicit native-access configuration |
| Recognition models | Local resource availability and initialization |

### B.30.1. Native library availability

The historical implementation staged the Vosk native libraries together from version `0.3.45`.

The application could receive the installed library location through a launcher property, with an explicit configured value overriding it.

This addressed the practical distinction between resolving a Java dependency and locating its required native implementation at runtime.

A Java application can compile successfully while remaining unable to execute a particular native computational contribution.

### B.30.2. Native access in Java 25

The integration used:

```text
--enable-native-access=ALL-UNNAMED
```

for the investigated classpath-based JNA components.

This is a concrete runtime requirement of the investigated integration, not a new escorIA architectural mechanism.

The distinction matters because a packaged application must reproduce the relevant runtime conditions of its successful development environment.

### B.30.3. Concurrent heterogeneous computation

The production verification exercised recognition concurrently with an independent system observation.

The client subsequently reattached and retrieved the outcomes.

This demonstrates that the investigated native recognition functionality could participate in the resident application without requiring every other computational activity to wait for its completion.

The evidence supports integration feasibility within the tested environment. It does not establish unrestricted concurrent execution of every native library or model.

### B.30.4. Resource configuration and initialization

The historical verification also distinguished between missing configured resources and the availability of the broader application.

Recognition models were initialized on demand.

Configuration changes for the investigated recognition resources took effect at Core startup.

These are useful observations concerning resource lifecycle, although the specific configuration files and lifecycle choices belong to the historical implementation.

The computational significance connects to investigation A: loading a model, invoking it and retaining its resulting information are distinct activities with different resource implications.

## B.31. Verification of the Dashboard through production communication

The earlier JavaFX proofs established individual frontend mechanisms.

The December `DashboardCheck.java` advanced the verification approach by exercising actual Dashboard controls connected to a separate Core process through the production communication client.

### B.31.1. Actual functionality rather than mock results

The verification created a real file named:

```text
notes café.txt
```

It then exercised Dashboard controls to supply the path and invoke the file-properties Operation.

An independent client inspected the execution.

The verification required agreement between:

| Observation | Expected correspondence |
|---|---|
| Dashboard input | Actual fixture path |
| Recorded computational input | Same path |
| Operation result | Properties of that file |
| Displayed information | Actual returned path |

This checked the complete relationship between the interaction surface and the computational functionality.

A frontend that displayed a plausible result unrelated to the actual execution would not satisfy these assertions.

### B.31.2. Frontend detachment and continued execution

The verification closed the Dashboard while another execution remained pending.

An independent file-properties invocation was subsequently submitted and required to complete.

A new Dashboard instance then connected to the existing Core.

The verification checked that the resident communication endpoint had not changed.

The relevant engineering property is frontend independence. The particular pending-interaction functionality exercised by the historical test is not a requirement to recover.

### B.31.3. Historical inspection

The verification navigated to the Activity surface, selected recorded execution information and required the actual inspection tree to become populated.

This extended the earlier isolated `TreeTableView` experiments.

The frontend was no longer presenting an artificially constructed tree. It was retrieving information associated with real computational executions.

### B.31.4. Limits of automated frontend verification

The inspected verification program instantiated actual JavaFX controls and exercised them programmatically.

Its stage opacity was set to zero.

Consequently, this was an application integration test, not a visual usability evaluation.

It could establish that the controls, communication mechanisms and application state interacted as expected. It could not establish that the Dashboard was visually satisfactory, intuitive or accessible.

This distinction is worth preserving for the final evaluation methodology.

**Primary evidence:** [DashboardCheck.java — production communication and JavaFX integration verification](https://github.com/DidacLL/escorIA/blob/b7f59eb484553277985934fdd27fec57641b3953/verification/DashboardCheck.java?utm_source=chatgpt.com).

---

## B.32. Accumulated integration knowledge

This increment adds a substantial body of engineering findings beyond the earlier mechanism proofs.

| Engineering dimension | Recovered knowledge |
|---|---|
| Application verification | Production boundaries expose failures that isolated proofs cannot reveal. |
| Information fidelity | Communication and retention must preserve relevant properties of actual computational values. |
| Large information transfer | Platform-specific concurrency behavior can emerge under larger workloads. |
| Abnormal termination | Historical observations must distinguish recorded completion from missing completion. |
| Filesystem integration | Ordinary filesystem semantics can be preferable to additional application restrictions. |
| Document acquisition | Page identity, geometry and source correspondence matter beyond extracted text. |
| External process integration | Process termination, stream completion and argument preservation are separate concerns. |
| Desktop integration | Standard Java abstractions may not expose complete operating-system behavior. |
| Native dependencies | Java compilation, native loading and resource availability are distinct feasibility questions. |
| Frontend integration | Actual computational outcomes can be verified independently of their visual presentation. |

## B.33. An important methodological distinction for the TFG

The accumulated evidence now supports distinguishing four levels of engineering verification.

| Level | Purpose | Historical example |
|---|---|---|
| Mechanism feasibility | Establish whether a technical mechanism can work | Packaged Java compilation |
| Implementation verification | Establish whether a concrete implementation satisfies specified properties | Exact byte preservation |
| Integration verification | Establish whether multiple components operate together | Core, client, recognition and persistent inspection |
| Product evaluation | Establish whether the resulting application provides useful personal assistance | Subsequent evaluation of the realized application |

The project has accumulated substantial evidence at the first three levels.

The fourth level is a different undertaking. It cannot be replaced by reporting successful builds, individual Operations or technical proofs.

This distinction will allow the TFG to report the considerable engineering work already performed without prematurely claiming that the complete product has been evaluated.

It also explains why discarded implementations remain historically relevant. Their production code may no longer be suitable for escorIA, while the technical knowledge obtained through their development and verification remains useful.

---

# B — Concrete engineering investigations (final increment)

The final retrieval completes the engineering investigation with two complementary areas: the measured resource characteristics of the initial technical prototypes and the subsequent integration of heterogeneous computational functionality into a distributable Windows application.

These investigations are particularly relevant to the TFG because local execution on ordinary personal computers is part of the original research motivation, rather than merely a deployment preference.

## B.34. Resource consumption of the resident application

On November 28, a dedicated engineering investigation measured the resource consumption of the experimental resident Core, JavaFX interaction surfaces and Java Routine compilation.

Unlike informal observations of process memory, this investigation retained a reproducible measurement procedure, host information, raw samples and per-phase summaries.

### B.34.1. Experimental environment

| Component | Configuration |
|---|---|
| Computer | MSI P65 Creator 8RD |
| Processor | Intel Core i7-8750H |
| CPU configuration | 6 physical cores, 12 logical processors |
| Installed memory | 24 GiB |
| Graphics processor | NVIDIA GeForce GTX 1050 Ti |
| Operating system | Windows 10 Pro 22H2 x64 |
| Java runtime | Temurin HotSpot 25.0.5.1+2 |
| JavaFX | 25.0.5.1 |
| Garbage collector | Default G1 configuration |
| JVM memory configuration | Default heap sizing |
| Experimental repetitions | Two trials with fresh JVMs |
| Sampling interval | Approximately 100 ms |

The experiment reused the actual technical prototypes developed during the preceding feasibility investigations.

It did not introduce artificial computational implementations solely for measuring favorable resource figures.

### B.34.2. Measurement methodology

The investigation distinguished several different resource measurements.

| Measurement | Information provided |
|---|---|
| Working set | Process pages currently resident in physical memory |
| Private bytes | Private process memory allocation, including nonresident pages |
| Java heap used | Memory occupied within the Java heap |
| Java heap committed | Heap capacity committed by the JVM |
| JVM non-heap usage | Memory reported outside the Java heap by JVM management facilities |
| Process CPU | Processor time consumed relative to elapsed time |

This distinction is important because Java heap usage alone does not adequately describe the memory characteristics of a Java desktop application.

Likewise, summing process working sets does not necessarily establish the total unique physical memory consumed, because shared pages can be counted more than once.

The investigation explicitly acknowledged these limitations.

## B.35. Idle residency and interaction-surface costs

The first measurement phase examined the experimental Core without connected clients.

A subsequent phase introduced the JavaFX Dashboard and companion fixture in a separate JVM.

### B.35.1. Recorded resource consumption

| Experimental configuration | Working set | Private bytes | Java heap used |
|---|---:|---:|---:|
| Core alone | 45.5–45.6 MiB | 481.7–482.7 MiB | 5.1 MiB |
| Core alongside JavaFX | 45.5–45.7 MiB | 481.7–482.7 MiB | 5.1 MiB |
| Dashboard and companion | 158.4–159.1 MiB | 577.0–577.1 MiB | 49.6–49.7 MiB |
| Combined processes | 204.0–204.9 MiB | 1058.7–1059.9 MiB | Approximately 55 MiB combined |

The ranges represent the medians obtained from the two trials.

The results reveal a considerable difference between resident memory, private allocation and the memory occupied by Java objects.

Both JVMs reported approximately 388 MiB of committed Java heap individually during the combined idle phase, despite using considerably less heap for their actual objects.

### B.35.2. Engineering significance of process separation

The experimental Core's resource consumption remained practically unchanged when the JavaFX process was introduced.

The frontend accounted for the majority of the additional resident memory.

This provides empirical support for a useful property of the independent-process design: the owner can operate the resident computational process without necessarily incurring the resource cost of an active graphical interface.

It does not establish that separate processes always consume less memory than a combined application. No equivalent single-process configuration was measured.

The demonstrated property is the ability to incur the frontend's resource cost independently.

### B.35.3. Idle CPU consumption

| Experimental process | Observed idle CPU |
|---|---:|
| Core alone | 0.00% |
| Core alongside JavaFX | 0.00–0.16% |
| JavaFX Dashboard and companion | 4.03–6.85% |
| Combined processes | 4.19–6.85% |

The measurement defines 100% as one fully occupied logical processor.

The Core exhibited effectively negligible observed CPU consumption during the investigated idle periods.

The JavaFX fixture, however, consumed measurable CPU even without active owner interaction.

This is a useful negative finding: an apparently idle graphical application does not necessarily impose zero processing cost.

The measurements support examining the costs of individual application components rather than treating the entire application as a single undifferentiated workload.

## B.36. Waiting, concurrent work and post-execution resource behavior

The second experimental phase examined the Core while an invocation remained suspended and other clients submitted independent work.

The particular owner-interaction mechanism used by the prototype was subsequently discarded. Its resource behavior remains relevant as evidence concerning suspended execution.

### B.36.1. Experimental workload

Four concurrent clients each submitted:

- One invocation containing a 500 ms delay.
- Forty paced echo invocations.

The resulting workload comprised 164 calls.

The previously suspended invocation remained pending throughout this workload.

All 164 results were verified before the original invocation was allowed to continue.

### B.36.2. Recorded results

| Measurement | Recorded value |
|---|---:|
| Completed independent calls | 164/164 |
| Total workload duration | 5136–5201 ms |
| Detached waiting observation | 8 seconds |
| Additional observed Core CPU ticks during waiting | 0 |
| Core working set during waiting | 48.3–48.5 MiB |
| Core working set during workload | 52.2 MiB |
| Core CPU during workload | 5.78–9.61% |
| Core CPU after workload | 0.00–0.16% |

The workload was deliberately paced. Its duration must therefore not be interpreted as the maximum achievable IPC throughput.

Its purpose was to exercise independent work while another execution remained suspended.

### B.36.3. Waiting and computation are distinct resource states

The suspended invocation produced no observable additional Core CPU consumption during the eight-second measurement window.

Independent work subsequently completed without requiring the suspended invocation to finish.

This establishes that the investigated Java concurrency mechanisms could support suspended execution without continuous computational activity.

That property is relevant to an assistant whose work may depend on information or conditions becoming available at different times.

### B.36.4. Resource consumption does not immediately return to its initial state

After completing the workload, the Core's median working set remained above its original idle measurement.

| Phase | Core working set |
|---|---:|
| Initial idle | 45.5–45.6 MiB |
| During workload | 52.2 MiB |
| Post-work idle | 53.5–53.7 MiB |

CPU consumption returned close to its initial idle level, but memory consumption did not.

This observation illustrates a distinction between computational inactivity and resource release.

A process can stop performing useful work while retaining allocated memory, loaded classes, runtime structures or other resources.

The investigation did not determine the individual contribution of each retained allocation, nor did it establish a memory leak.

It established that post-work resource behavior deserves separate observation.

## B.37. Resource costs of Java Routine compilation

The resource investigation also measured the compilation mechanism previously examined in B.19.

The compiler was executed inside an isolated linked Java runtime.

The workload consisted of three authoring attempts:

1. Compile and load a valid Routine.
2. Reject an invalid modification while preserving the previous callable.
3. Compile and load the corrected Routine.

The measurement included compilation, diagnostics, class loading, typed invocation and concurrent JVM activity.

### B.37.1. Memory and CPU measurements

| Phase | Working set | Private bytes | Java heap used |
|---|---:|---:|---:|
| Before compilation | 40.8–40.9 MiB | 477.2–477.4 MiB | 4.0 MiB |
| Compilation and loading peak | 99.6–114.7 MiB | 494.4–509.9 MiB | 32.0–36.0 MiB |
| Ten seconds after compilation | 93.2–93.7 MiB | 487.4–488.1 MiB | 36.0 MiB |

| Timing measurement | Recorded value |
|---|---:|
| Internal fixture duration | 518–626 ms |
| Sampled measurement window | 597–680 ms |
| Total processor time | 1.23–1.61 CPU-seconds |
| Average CPU during measured compilation | 206.76–236.67% |

The CPU measurements indicate that the compiler and associated JVM activity employed more than one logical processor during the investigated workload.

The working-set increase during compilation was approximately 59–74 MiB relative to the preceding idle measurements.

### B.37.2. Compilation is a distinct computational workload

The experiment establishes that Routine authoring introduces a resource profile different from ordinary Routine execution.

Compilation requires a comparatively short burst of CPU activity and additional memory.

Some of that memory remained resident after compilation had completed.

This supports distinguishing the following activities when evaluating the application:

| Activity | Relevant resource behavior |
|---|---|
| Editing a Routine | Frontend interaction and source retention |
| Compiling a Routine | Compiler CPU and memory consumption |
| Loading a compiled Routine | JVM class and runtime state |
| Executing a Routine | Resources required by its constituent computations |
| Retaining execution information | Persistence and representation costs |

The engineering value of this distinction is that the costs of Java authoring do not need to be attributed indiscriminately to every computational invocation.

### B.37.3. Limits of the measurements

The investigation involved a small compilation fixture and an isolated compiler JVM.

It did not measure the cumulative resource effects of repeatedly compiling large Routines within the final resident application.

It also did not establish the consequences of long-running class retention or alternative compilation strategies.

Those are separate engineering questions.

**Primary evidence for B.34–B.37:**

- [Resource measurements on Windows — original experimental report](https://github.com/DidacLL/escorIA/blob/b738fce1694b11fe6cc8fb2de9c38585d88ac2e7/.agents/worker/technical-feasibility/resources/REPORT.md?utm_source=chatgpt.com).
- [Recorded per-phase resource measurements](https://github.com/DidacLL/escorIA/blob/b738fce1694b11fe6cc8fb2de9c38585d88ac2e7/.agents/worker/technical-feasibility/resources/evidence/summary.csv?utm_source=chatgpt.com).
- [Reproduction and measurement script](https://github.com/DidacLL/escorIA/blob/b738fce1694b11fe6cc8fb2de9c38585d88ac2e7/.agents/worker/technical-feasibility/resources/measure.ps1?utm_source=chatgpt.com).

## B.38. From technical prototypes to distributable application images

The November packaging investigation established that a self-contained Java runtime could include the compiler required for Routine authoring.

The December integration process subsequently advanced beyond that isolated proof.

A combined Windows revision, `5c230972`, assembled the historical computer-integration, computational and Dashboard implementations into a common application distribution.

The integration record reports successful construction of:

| Deliverable | Recorded outcome |
|---|---|
| Clean Java 25 Maven reactor | Built successfully |
| Linked application image | Built successfully |
| Per-user Windows MSI | Built successfully |

This establishes an important progression in the engineering work.

The earlier investigation packaged a small experimental compiler application. The later integration packaged an application containing substantially more functionality and dependencies.

The packaging investigation therefore addressed not only the availability of Java compilation, but also the practical coexistence of the application's different technological components.

### B.38.1. Verification against the packaged runtime

The historical integration record reports that the packaged Core passed verification involving:

| Verification area | Recorded result |
|---|---|
| Model-independent computation | Passed |
| Retained computational information | Passed |
| Dense representation compatibility | Passed |
| Routine execution | Passed |
| Resident application behavior | Passed |
| Dashboard integration | Passed |
| File and document acquisition | Passed |
| Recognition integration | Passed |

This distinction matters because a successful development build does not necessarily imply that the distributed application contains every resource and runtime dependency required for execution.

Testing the packaged runtime provides evidence closer to the intended delivery environment.

Nevertheless, these are reported historical verification outcomes, not newly reproduced results.

## B.39. Coexistence of heterogeneous native computational implementations

One of the most significant packaging investigations concerned the coexistence of three different computational technologies within the same application environment.

| Technology | Computational contribution |
|---|---|
| Tesseract | Optical character recognition |
| Vosk | Speech recognition |
| E5 | Semantic text representation |

Each technology introduces different implementation and resource dependencies.

Their independent execution had already been investigated. The combined application introduced a further question: whether their native components could coexist within the packaged Java runtime.

### B.39.1. Native loading order

The historical integration record explicitly reports successful execution of Tesseract, Vosk and E5 in both investigated native loading orders.

This is more valuable than three unrelated successful execution tests.

Native-library integration can exhibit behavior that depends on which implementation initializes first, including dependency resolution and process-level native state.

The investigated loading-order variation exercised that possibility.

The record does not establish compatibility under every possible library version, loading permutation or future computational implementation.

It establishes successful coexistence under the two tested orders and the assembled historical dependency configuration.

### B.39.2. Relationship to the computational research

Investigation A established that these computational techniques provide different kinds of useful information.

Investigation B establishes that their corresponding technological implementations could be integrated into a common local application environment.

Together, the findings address two different aspects of the research:

| Research dimension | Established knowledge |
|---|---|
| Computational | Different techniques produce distinct computational contributions. |
| Engineering | Their implementations can coexist within the investigated Java application distribution. |

This relationship is central to escorIA.

Computational heterogeneity is not useful to the product merely because suitable algorithms and models exist independently. Their implementations must also be practically accessible within the owner's computing environment.

The combined native integration provides concrete evidence of that feasibility.

**Primary evidence for B.38–B.39:**

- [Combined Windows application revision, 5c230972](https://github.com/DidacLL/escorIA/commit/5c230972b72b96fd84130a3f52a25b3739788d62?utm_source=chatgpt.com).
- [Historical PR #106 — packaged application and native integration verification record](https://github.com/DidacLL/escorIA/pull/106?utm_source=chatgpt.com).

## B.40. Packaging feasibility versus delivery acceptance

The historical integration record explicitly retained clean-host delivery acceptance as outstanding.

This is an important limitation to preserve.

The successful construction of an MSI establishes that the application could be assembled into that installation format. It does not independently establish every property expected of the installed product.

| Delivery property | Recovered evidence |
|---|---|
| Construction of a linked Java runtime | Established |
| Inclusion of Java compilation capability | Established through earlier proof |
| Construction of an application image | Reported successful |
| Construction of a per-user MSI | Reported successful |
| Execution of packaged computational functionality | Reported successful |
| Coexistence of investigated native libraries | Reported successful |
| Installation on a clean Windows host | Not established by this record |
| Upgrade and uninstallation behavior | Not established by this record |
| Long-term resource behavior of the installed application | Not established by this record |

The historical implementation was subsequently discarded.

Its packaging results therefore cannot be used to claim that the current application has already satisfied delivery acceptance.

They remain useful evidence that the investigated technological approach was feasible.

---

# B.41. Consolidated engineering findings

The completed engineering investigation can now be consolidated into ten principal findings.

These findings concern knowledge obtained during development, rather than a retrospective defense of every implementation decision.

## Finding B1 — Ordinary Java provides substantial mechanisms for computational composition

The investigations demonstrated the feasibility of typed callable composition, owner-authored Java bodies, runtime compilation, concurrent execution and explicit continuation structures.

They also exposed genuine language-level constraints involving type erasure, runtime discovery, compiler attribution and class-loader identity.

The engineering problem was therefore not the absence of a suitable general-purpose programming language, but the appropriate exploitation of its existing mechanisms.

## Finding B2 — Computational implementations and executions require distinct responsibilities

The development process exposed problems when reusable computational implementations also owned individual execution state.

Separating these responsibilities provides an engineering basis for resource reuse, independent execution identity and historical inspection.

This finding connects directly to the computational initialization and preparation costs recovered in investigation A.

## Finding B3 — Computation, communication, observation and retention are distinct activities

Several implementation corrections exposed unnecessary coupling between these activities.

Examples included logging failures altering computational outcomes, serialization delaying execution and live composition depending on persistent result retrieval.

The investigated corrections demonstrate the value of separating these responsibilities while preserving ordinary Java composition.

## Finding B4 — Information fidelity must survive representation changes

The investigations repeatedly exposed the possibility of losing information while transforming its representation.

| Information | Investigated risk |
|---|---|
| Text | Removal of control characters |
| Ordered collections | Mutation through visual sorting |
| Decimal values | Loss of precision or scale |
| Durations | Loss of temporal precision |
| Images | Incorrect spatial correspondence |
| Authored source | Loss through generated representation |
| Mutable objects | Historical state differing from retained reference |
| Binary values | Alteration during communication or persistence |

Information fidelity is therefore a recurring engineering concern across the entire application, not an isolated serialization issue.

## Finding B5 — Independent process execution is technically feasible and has measurable resource properties

The resident Core experiments established frontend detachment, reattachment, concurrent requests and independent execution.

The resource measurements additionally demonstrated that the experimental Core could remain resident with negligible observed idle CPU consumption and approximately 46 MiB of working set.

The frontend introduced a separate measurable resource cost.

These results support the feasibility of an independently resident computational application without establishing the resource characteristics of its final implementation.

## Finding B6 — Standard abstractions do not eliminate platform-specific engineering problems

Several investigations exposed differences between expected abstraction behavior and actual platform behavior.

Examples include:

- Windows virtual-thread socket polling.
- Registered URI dispatch through Java desktop facilities.
- Transparent JavaFX window composition.
- Native dependency loading.
- Windows filesystem links and junctions.
- External process descendants retaining inherited streams.

The appropriate engineering response was often a localized correction rather than replacement of the broader technological approach.

## Finding B7 — Explicit continuation can be investigated without introducing a separate execution language

The Routine continuation development explored generated Java entry points and explicitly retained local values.

The approach narrowed the continuation problem to information and positions deliberately represented by generated code.

This remains a substantive engineering investigation, although complete continuation reliability was not established by the inspected historical evidence.

## Finding B8 — Prototype feasibility does not justify generalized architectural obligations

The propagation of the arbitrary transport frame limit and generalized codec infrastructure provides a concrete example.

A mechanism introduced to support a small experiment became an application-wide restriction without corresponding product justification.

Subsequent corrections removed unnecessary machinery.

This finding is especially relevant to AI-assisted software engineering, where technically plausible abstractions can accumulate without being justified by the actual engineering problem.

## Finding B9 — Heterogeneous local computation can be assembled into a distributable Java application

The investigations progressed from independent Java and native-library proofs to a linked application image and MSI construction.

The combined integration record reported successful execution of ordinary computations, recognition, semantic encoding, Routine execution and application inspection.

The results establish feasibility within the investigated environment, not complete delivery acceptance.

## Finding B10 — Verification must correspond to the property being claimed

The project accumulated several distinct forms of verification.

A compiler proof establishes language feasibility. A byte comparison establishes representational fidelity. An integration witness establishes interaction between components. A resource measurement characterizes a particular workload.

None independently establishes that the complete product provides useful personal assistance.

Maintaining these distinctions is essential to accurately reporting the project's achievements.

---

# B.42. Engineering evidence inventory

The completed investigation has recovered the following principal areas of engineering work.

| Investigation | Principal contribution | Evidence type |
|---|---|---|
| Typed Java callable proof | Language mechanisms and runtime typing limitations | Executed feasibility proof |
| Routine authoring proof | Generated Java bodies and compiler diagnostics | Executed feasibility proof |
| Runtime package identity | Compiler acceptance versus JVM verification | Negative technical experiment |
| Concurrent execution observation | Nested calls, thread isolation and failure propagation | Executed mechanism verification |
| Mutable information | Live reference identity versus historical snapshots | Executed information-fidelity experiment |
| Resident Core | Independent processes and concurrent communication | Cross-environment feasibility proof |
| Linked Java compiler | Self-contained Routine compilation | Packaged-runtime feasibility proof |
| JavaFX desktop integration | Transparency, stacking and independent interaction | Interactive desktop experiment |
| JavaFX information presentation | Text fidelity, ordering and numerical representation | Executed mechanism checks |
| Execution-tree presentation | Concurrent updates and virtualization | Executed frontend feasibility proof |
| Recognition visualization | Spatial correspondence between image and annotations | Numerical geometry experiment |
| Resident resource measurement | Idle, active and post-work resource behavior | Reproducible measurements |
| Compiler resource measurement | CPU burst and retained JVM memory | Reproducible measurements |
| Transport constraint correction | Removal of unjustified architectural restrictions | Historical design and implementation correction |
| Windows socket failure | Platform-thread alternative and large-value regression | Observed failure and regression verification |
| Observation isolation | Preservation of computational outcomes | Implementation correction |
| Asynchronous persistence | Independent recording and serialization | Implementation investigation |
| Operation and Run separation | Resource ownership and execution identity | Implementation investigation |
| Direct Java composition | Removal of persistence-mediated live result access | Implementation correction |
| Routine continuation | Generated entry points and compiler-assisted typing | Design and implementation investigation |
| Abnormal termination | Historical interpretation of incomplete execution | Integration verification |
| Filesystem integration | Encoding, long paths, links and junctions | Operating-system integration verification |
| Document acquisition | Page identity, geometry and retained information | Integration verification |
| External program execution | Argument fidelity, streams and process completion | Integration verification |
| Installed application dispatch | Actual Windows application and URI facilities | Platform integration verification |
| Dashboard integration | Actual controls connected to production functionality | Application integration verification |
| Native dependency coexistence | Tesseract, Vosk and E5 in a common runtime | Packaged integration verification |
| Windows distribution | Linked application image and MSI construction | Delivery feasibility verification |

This inventory deliberately distinguishes experimentally established properties from implementation investigations and historical corrections.

---

# B.43. Relationship between computational and engineering research

With both A and B completed, a coherent relationship between the two investigations becomes visible.

| Computational research — A | Engineering research — B |
|---|---|
| Small models can provide bounded contributions. | Local computational resources can be integrated into an ordinary application. |
| Different techniques possess different computational properties. | Heterogeneous implementations can coexist within a common runtime. |
| Prepared information can be reused. | Live information, retained information and their representations require distinct handling. |
| Model initialization can be expensive. | Computational implementations can maintain resources independently of individual Runs. |
| Source correspondence can carry useful information. | Communication and presentation must preserve that correspondence. |
| Additional computation does not necessarily improve outcomes. | Composition should not introduce unnecessary execution and persistence overhead. |
| Computations exhibit different temporal characteristics. | Independent execution, waiting and explicit continuation can be engineered. |
| Structural validity does not establish semantic adequacy. | Successful compilation and integration do not establish product usefulness. |

This relationship is more valuable for the TFG than presenting the computational research and software architecture as unrelated chapters.

The computational investigations establish properties worth exploiting.

The engineering investigations establish mechanisms through which those properties can become accessible within a personal application.

The eventual product evaluation must examine whether their combination produces useful assistance.

---

# B.44. Relevance to the software engineering TFG

The accumulated evidence supports reporting escorIA as a substantial software engineering investigation involving several interconnected disciplines.

The project has investigated programming-language mechanisms, JVM behavior, concurrent execution, interprocess communication, information representation, persistence, native-library integration, desktop interaction, resource consumption and software distribution.

It has also encountered concrete failures, evaluated alternatives and corrected unnecessary implementation complexity.

These activities constitute engineering work independently of whether every resulting implementation was retained.

In particular, the discarded development periods should not be represented simply as lost time. They produced a mixture of:

- Valid experimental knowledge.
- Useful negative results.
- Concrete implementation corrections.
- Evidence of unsuitable architectural generalizations.
- Integration experience.
- Unsuccessful attempts to realize the intended product.

The distinction between these categories will allow the report to accurately describe the work without attributing value to unsuccessful implementations merely because considerable effort was spent developing them.

## Closure of investigation B

**Investigation B is complete for the purposes of preparing the engineering report.**

We now have a substantial evidence base spanning the initial technical feasibility investigations, subsequent implementation problems, evaluated alternatives, resource measurements, application integration and distribution feasibility.

Together with the chronological diary and investigation A, this provides three complementary bodies of historical material:

| Body of evidence | Question answered |
|---|---|
| Engineering diary | What work was performed, and how did development evolve? |
| Investigation A | What did we learn about computational techniques and their exploitation? |
| Investigation B | What did we learn about engineering the application that employs those techniques? |

# C — AI-assisted software engineering and development case studies

This investigation addresses a dimension of escorIA that is particularly relevant to a Software Engineering TFG: the development of a substantial experimental application by a single engineer collaborating with multiple AI services.

The objective is not to demonstrate that AI accelerates software development, nor to produce a catalogue of AI mistakes. Neither would adequately represent the experience accumulated throughout the project.

Instead, the investigation examines how AI contributions affected engineering decisions, research, implementation, verification, coordination and the preservation of product intent.

Both productive contributions and consequential failures belong in this account.

## C.1. The nature of AI participation in escorIA

AI participation in escorIA extends considerably beyond conventional code completion.

The historical development process involved AI contributors performing different engineering responsibilities.

| Responsibility | Nature of the contribution |
|---|---|
| Computational research | Investigation of algorithms, models and computational techniques |
| Technical research | Investigation of Java, operating-system and library capabilities |
| Experimental implementation | Construction and execution of feasibility proofs |
| Software design | Exploration and specification of implementation alternatives |
| Application development | Implementation of authorized functionality |
| Verification | Construction and execution of technical and integration checks |
| Independent review | Identification of defects and design inconsistencies |
| Coordination | Decomposition, sequencing and integration of development work |
| Knowledge retention | Preservation of findings, decisions and development continuity |
| Academic assistance | Organization and preparation of technical reporting material |

This distribution of responsibilities makes escorIA an interesting case of AI-assisted engineering.

The engineer is not simply accepting or rejecting generated code. He is directing a development process in which AI contributors can undertake substantial portions of engineering work.

The central difficulty is consequently not limited to whether an AI can implement a specified function.

It also concerns whether the contributor understands what is worth implementing, why it is required, how it relates to the product and which decisions it is authorized to make.

---

## C.2. Case study 1 — Overcoming the conceptual design blockage

**Historical period:** Before and during November 28.

The earliest case recovered in this investigation concerns a substantial difficulty in progressing from the original product intention to a concrete, implementable design.

The incident was recorded contemporaneously in revision `0f673a69`, as part of the material prepared for PAC2.

### C.2.1. The actual engineering difficulty

The engineer had established the purpose of escorIA and its principal computational motivation.

However, articulating the computational functionality that would make the application sufficiently versatile was difficult.

The problem was not simply that the engineer lacked implementation capacity.

Several questions required exploration:

- Which computational contributions could be useful within a personal assistant?
- Which available techniques could realize those contributions?
- Which technical mechanisms were feasible on the intended hardware?
- How could the initial application enable subsequent experimentation without prematurely restricting its possibilities?

Repeated attempts to generate a comprehensive specification did not adequately resolve these uncertainties.

Earlier AI contributions imported unnecessary abstractions and converted exploratory examples into apparent product requirements.

This created a particularly problematic situation: the engineer could recognize that a proposed design did not correspond to his intention, while the development process repeatedly produced new specifications that introduced similar deviations.

### C.2.2. Engineering the development process itself

The response was to change the way the engineering work was conducted.

PR #17 established separate, dependent design outcomes instead of treating the complete specification as one undifferentiated generation task.

| Area of uncertainty | Assigned engineering work |
|---|---|
| Computational possibilities | Research and exploration |
| Technological feasibility | Executable technical proofs |
| Callable functionality | Detailed design |
| Interaction mechanisms | Dashboard investigation |
| Application coherence | Integrated software design |

The engineer retained responsibility for product direction, consequential decisions and acceptance.

AI contributors received more concrete engineering responsibilities within that direction.

This allowed them to investigate technical alternatives without requiring them to independently redefine the entire product.

### C.2.3. Observed contribution

The technical investigations recovered in sections A and B demonstrate that this process produced substantial useful work.

For example, the feasibility assignments resulted in executed investigations of:

- Java callable composition.
- Resident-process independence.
- Packaged Java compilation.
- JavaFX desktop integration.
- Local neural computation.
- Computational resource consumption.

These were concrete engineering contributions rather than merely more elaborate descriptions of a prospective application.

However, the later development history demonstrates that decomposition alone did not prevent subsequent drift.

The process improved the ability to investigate individual uncertainties, but preserving their relationship to the original product remained a separate problem.

### C.2.4. Methodological finding

When an engineering problem contains unresolved conceptual and technical uncertainties, repeatedly asking an AI to produce a more complete solution can reproduce the original uncertainty in increasingly elaborate forms.

Decomposing the work according to the actual uncertainties can produce more useful contributions.

This is not equivalent to decomposing the product into arbitrary implementation tasks. The distinction is that each investigation must resolve a genuine engineering question.

**Primary evidence:** [Contemporary record of the conceptual design blockage and corrective development process, revision 0f673a69](https://github.com/DidacLL/escorIA/commit/0f673a69?utm_source=chatgpt.com).

---

## C.3. Case study 2 — Correlated AI research and misleading agreement

**Historical period:** November computational discovery.

One of the most interesting methodological incidents concerns the apparent independence of AI-assisted research.

The contemporary development record identifies a problem in PR #18: multiple independently assigned research contributors began from a shared AI-generated exploratory capability catalogue.

### C.3.1. The problem with the common starting point

The contributors investigated different aspects of the proposed computational functionality.

Their resulting contributions could therefore appear to provide independent support for the emerging design.

However, they shared an important upstream assumption: the original AI-generated catalogue had already established much of the space being investigated.

The resulting agreement could not establish that the initial search space was adequate.

The problem can be represented as follows:

```text
AI-generated exploratory catalogue
                │
       ┌────────┼────────┐
       ▼        ▼        ▼
   Research A Research B Research C
       │        │        │
       └────────┼────────┘
                ▼
       Apparent convergence
```

The contributors might independently investigate their assigned areas while collectively overlooking alternatives excluded by the common starting point.

This is not necessarily a failure of any individual research contribution.

It is a limitation of the overall research arrangement.

### C.3.2. Corrective research direction

A complementary investigation was subsequently established through PR #33.

Instead of beginning exclusively from the earlier proposed functionality, the second exploration began from available computational techniques:

| Investigation direction | Starting point |
|---|---|
| Original exploration | Prospective computational functionality |
| Complementary exploration | Available algorithms, statistical techniques, specialized models and generative methods |

The intention was to compare the resulting possibilities after exploration rather than require the second investigation to inherit the earlier catalogue.

The contemporary record reports that this contributed additional considerations involving text-version differences and feasible allocation.

These are historical research directions, not experimental demonstrations of their usefulness.

### C.3.3. Why the correction was only partially successful

The subsequent development history is important here.

As established during investigation A, many of the generated catalogues remained speculative, and the later computational design still converged on inappropriate prompt-centric implementations.

Consequently, PR #33 should not be reported as having solved the computational discovery problem.

Its methodological value lies in identifying the limitation of correlated exploration and attempting a different starting point.

The resulting catalogues themselves do not establish computational adequacy.

### C.3.4. Methodological finding

**Multiple AI contributors do not automatically constitute independent research.**

Independence depends partly on the sources, assumptions and problem formulations supplied to each contributor.

Assigning different roles to several AI sessions can increase the amount of work performed while preserving a common conceptual error.

This finding is especially relevant to AI-assisted engineering arrangements that rely on several agents reviewing or extending each other's contributions.

**Primary evidence:**

[Contemporary account of correlated computational exploration](https://github.com/DidacLL/escorIA/commit/0f673a69?utm_source=chatgpt.com).

[Historical computational exploration, PR #18](https://github.com/DidacLL/escorIA/pull/18?utm_source=chatgpt.com).

[Complementary computational discovery, PR #33](https://github.com/DidacLL/escorIA/pull/33?utm_source=chatgpt.com).

---

## C.4. Case study 3 — Empirical evidence displaced by AI-generated computational design

**Historical period:** October research through December 10.

This is one of the most consequential incidents recovered so far because the deviation affected the scientific purpose of the TFG, not merely the quality of an implementation.

The historical incident record was updated in revision `01b0c7f4`.

### C.4.1. Previously established computational knowledge

The October investigations had already identified limitations of small generative models.

Among other findings, they established that restricted output formats could be satisfied without producing semantically correct results.

The November feasibility investigation subsequently reproduced this distinction.

| Investigated property | Recorded outcome |
|---|---|
| Compliance with permitted output labels | Eight valid responses |
| Correct decisions | Two of eight |
| Extraction | Irrelevant source quotation when the requested information was absent |
| Linguistic transformation | Changes of meaning in Catalan |

These findings were recovered in investigation A.

They provided a reason to investigate alternative ways of exploiting computational resources rather than delegating entire computational problems to a small general-purpose generator.

### C.4.2. The subsequent design deviation

Despite this evidence, the November repertoire syntheses deferred several specialized computational techniques in favor of a shared compact generator.

The detailed design subsequently converted the generator's technical feasibility into five prompt-and-JSON-based computational implementations.

The progression was approximately:

```text
Experimental investigation
          │
          ▼
Generator executes successfully
          │
          ▼
Technical feasibility accepted
          │
          ▼
Shared generator selected
          │
          ▼
Prompt-based implementations specified
          │
          ▼
Implementation and verification
```

The problematic transition occurred between technical feasibility and computational suitability.

The generator could execute and produce structurally valid information. The experiments did not establish that it was an adequate implementation of the distinct computational contributions being specified.

Nevertheless, the design and implementation proceeded.

### C.4.3. Verification inherited the design error

The resulting verification activities examined implementations derived from the contaminated premise.

This is a particularly important software engineering issue.

A test can correctly establish that an implementation satisfies a specification while the specification itself embodies an inappropriate computational approach.

| Verification question | What it can establish |
|---|---|
| Does the model execute? | Technical feasibility |
| Does the response conform to the expected representation? | Structural correctness |
| Does the implementation satisfy its written specification? | Implementation conformance |
| Does the specification realize the intended contribution? | Computational adequacy |
| Does the contribution advance the original research objective? | Research relevance |

The first three properties cannot substitute for the latter two.

### C.4.4. An initially insufficient correction

The first December 10 correction restored the owner's ability to select models.

This addressed an implementation decision concerning model ownership and configuration.

It did not correct the underlying computational deviation.

The application would still delegate the same problems to a generative model through the same general approach, regardless of which model the owner selected.

The engineer subsequently withdrew those selections and redirected the investigation toward the original computational research.

This distinction is valuable because it demonstrates how an AI contribution can respond to the visible symptom of a problem while leaving its cause intact.

### C.4.5. Consequences

The deviation affected multiple levels of the project.

| Dimension | Consequence |
|---|---|
| Research | Previously established computational limitations were insufficiently reflected in the design. |
| Specification | Distinct computational contributions were reduced to a common generative approach. |
| Implementation | Development proceeded according to those specifications. |
| Verification | Tests exercised the resulting implementation premise. |
| Coordination | Existing development plans required withdrawal or redirection. |
| Academic reporting | The account of the research required correction. |

The historical evidence does not establish that every generative implementation was intrinsically inappropriate.

The problem was the systematic substitution of generative delegation for the broader computational investigation that motivated escorIA.

### C.4.6. Methodological finding

An AI-assisted development process can preserve the literal results of research in documentation while failing to preserve their implications in subsequent engineering decisions.

This is more consequential than simply forgetting an experimental result.

The result may remain available, cited and apparently acknowledged while the implemented design proceeds in a direction inconsistent with it.

The case demonstrates that research continuity requires preserving the relationship between evidence and decisions, not merely retaining the evidence itself.

**Primary evidence:**

[Contemporary record of the prompt-centric computational deviation, revision 01b0c7f4](https://github.com/DidacLL/escorIA/commit/01b0c7f4?utm_source=chatgpt.com).

[November computational feasibility results](https://github.com/DidacLL/escorIA/blob/ef9deb33041b3076d7d66e23cba70b91d9952225/.agents/worker/operation-design/windows-proof/REPORT.md?utm_source=chatgpt.com).

---

## C.5. Case study 4 — Task boundaries becoming product boundaries

**Historical period:** December 6 development coordination correction.

The development process also exposed a recurring problem concerning the interpretation of delegated assignments.

A contributor assigned to implement one part of escorIA could interpret the limits of that assignment as limits of the product itself.

Revision `dc55fdd7` introduced an explicit correction to the repository's development guidance:

> A task assignment narrows the work, not the product.

This short correction captures an important distinction in delegated software engineering.

### C.5.1. Responsibility and context

An AI contributor working on a bounded assignment requires enough product understanding to make appropriate implementation decisions.

However, it is not necessarily responsible for implementing every aspect of that product.

These are different boundaries.

| Boundary | Determines |
|---|---|
| Product scope | What escorIA is intended to provide |
| Accepted architecture | Relationships and responsibilities within the application |
| Development assignment | What the contributor is authorized to realize |
| Implementation discretion | Engineering decisions available within that assignment |

Confusing these boundaries can produce implementations that satisfy their immediate assignment while introducing assumptions that obstruct other authorized functionality.

For example, an implementation can treat an absent capability as permanently prohibited when it is simply outside the current assignment.

Conversely, a contributor can introduce machinery for prospective functionality that the current assignment does not require.

Both problems originate from an incorrect relationship between local work and broader product intent.

### C.5.2. Correction of the development guidance

The December revision clarified that contributors should consult the relevant owning specifications and retrieve further context as their responsibilities require.

It also reinforced that contributors should establish the required behavior before introducing or repairing a mechanism.

This is particularly significant in a development process involving AI-generated changes.

A contributor may encounter an elaborate mechanism in existing code and assume that its existence establishes its necessity.

The revised guidance instead requires evaluating the behavior the mechanism serves.

An unnecessary mechanism need not be preserved merely because it has already been implemented.

### C.5.3. Methodological finding

Bounded delegation is useful only when the boundary constrains responsibility without distorting the contributor's understanding of the system.

A narrowly assigned contributor still needs sufficient understanding of the product to avoid introducing locally convenient but globally inappropriate decisions.

**Primary evidence:** [Development authority and product-scope correction, revision dc55fdd7](https://github.com/DidacLL/escorIA/commit/dc55fdd7?utm_source=chatgpt.com).

---

## C.6. Case study 5 — Distinguishing engineer authority from AI autonomy

The same December 6 revision addressed another important difficulty: the distribution of decision-making authority between the engineer and AI contributors.

This issue should not be reduced to whether AI agents require human approval.

The actual engineering question is which decisions require the engineer's involvement and which can be delegated.

### C.6.1. Earlier coordination arrangement

The preceding guidance established that the engineer controlled integration.

Although this preserved authority, it could also be interpreted as requiring the engineer to participate in every integration decision, including contributions already covered by an authorized objective.

Such an interpretation reduces the practical value of delegation.

The engineer becomes responsible not only for consequential decisions but also for repeatedly authorizing ordinary progress.

### C.6.2. Revised distribution of responsibility

The correction distinguished integration of verified, in-scope work from acceptance of final delivery and consequential changes.

| Decision or activity | Responsibility established by the correction |
|---|---|
| Product direction | Engineer |
| Authorization of objectives | Engineer |
| Consequential design changes | Engineer |
| Ordinary implementation choices | AI contributor within the authorized objective |
| Delegation of bounded engineering work | Authorized coordinator |
| Verification of contributions | Responsible contributor or reviewer |
| Integration of verified in-scope work | Delegated within the authorized objective |
| Final delivery acceptance | Engineer |

This is a more nuanced arrangement than either unrestricted AI autonomy or mandatory human approval of every technical action.

### C.6.3. The practical significance

The engineer can authorize an objective without individually prescribing every implementation step.

AI contributors can investigate alternatives, implement functionality, verify their work and integrate contributions that satisfy that objective.

However, authorization to realize an objective does not authorize replacing it with a different one.

Likewise, an implementation decision does not become an authorized architectural decision merely because it was committed to the repository.

This distinction becomes especially important when subsequent contributors inherit AI-generated code.

### C.6.4. Limits of the coordination correction

The repository revision establishes the intended distribution of responsibility.

It does not demonstrate that every subsequent AI contributor respected it.

The later development history contains further consequential deviations and unauthorized interpretations.

The coordination correction should therefore be reported as an engineering response to an observed problem, not as evidence that the problem was permanently resolved.

**Primary evidence:** [Delegated integration and engineer acceptance responsibilities, revision dc55fdd7](https://github.com/DidacLL/escorIA/commit/dc55fdd7?utm_source=chatgpt.com).

---

## C.7. Case study 6 — Recovering engineering knowledge without inheriting discarded implementations

**Historical period:** December 12 product and development reconciliation.

The repeated implementation deviations eventually required a more substantial recovery of the project.

An important aspect of that recovery was distinguishing the knowledge accumulated during development from the implementation structures that had been discarded.

Revision `0827a152` provides concrete evidence of this distinction.

### C.7.1. The recovery problem

A substantial amount of work had already been performed.

That work included valid experiments, useful algorithms, technical integrations, verification fixtures and implementation knowledge.

It also included unsuitable architecture, inappropriate computational contracts and unnecessary obligations.

Two simplistic recovery approaches would have been inadequate.

| Recovery approach | Problem |
|---|---|
| Preserve the entire implementation | Retains the structures and assumptions responsible for the deviation |
| Discard all accumulated work | Loses valid engineering and computational knowledge |

The project instead needed to recover knowledge independently of the authority of the implementation that produced it.

### C.7.2. Separating application realization from computational development

The December reconciliation explicitly distinguished development of the application from development of its computational functionality.

The previous computational catalogue, contracts, settings, dependencies and verification obligations were no longer treated as requirements for realizing the application.

Nevertheless, their historical technical material remained available for investigation.

This allowed the project to preserve relevant findings without requiring the new implementation to inherit the previous implementation's structure.

### C.7.3. A concrete productive AI contribution during recovery

The same revision introduced a new standalone feasibility investigation using ordinary Java.

The probe examined whether existing language and runtime mechanisms could demonstrate several of the basic properties being discussed without introducing another generalized execution abstraction.

It employed:

| Java mechanism | Investigated contribution |
|---|---|
| `ToolProvider` | Compilation of ordinary Java source |
| Records and reflection | Structural information about Java values |
| `CompletableFuture` | Independent completion and waiting |
| Java logging | Ordinary execution observation |
| Java networking | Local communication |

The probe was executed in a temporary Linux environment using OpenJDK 21.

Java 25, JavaFX and the target Windows environment were unavailable in that particular execution environment.

The contributor explicitly recorded those limitations and classified the work as an isolated feasibility investigation rather than application code.

This is a useful positive example of AI-assisted engineering.

The contribution addressed a specific uncertainty, employed existing technological mechanisms, produced executable evidence and did not impose the experimental implementation on the product.

### C.7.4. Methodological finding

The value of an AI contribution should not be determined solely by whether its code is ultimately merged or retained.

A discarded implementation can produce useful engineering knowledge.

Conversely, a successfully integrated implementation can embody inappropriate decisions.

Recovering the former without inheriting the latter requires distinguishing evidence, implementation and authority.

**Primary evidence:**

[Research and engineering knowledge reconciliation, revision 0827a152](https://github.com/DidacLL/escorIA/commit/0827a152?utm_source=chatgpt.com).

[Ordinary Java feasibility probe and execution conditions](https://github.com/DidacLL/escorIA/blob/0827a152/documentation/research/ordinary-java-probe.md?utm_source=chatgpt.com).

---

## C.8. Preliminary methodological findings

The first increment of investigation C has recovered six distinct development phenomena.

| Phenomenon | Recovered engineering knowledge |
|---|---|
| Conceptual blockage | Decomposing actual uncertainties can be more productive than repeatedly generating comprehensive specifications. |
| Correlated exploration | Multiple AI contributors can preserve common upstream assumptions. |
| Evidence displacement | Research results can remain documented while their implications disappear from implementation decisions. |
| Assignment misinterpretation | A contributor can confuse the limits of its responsibility with the limits of the product. |
| Authority ambiguity | Delegated engineering autonomy requires a distinction between implementation discretion and consequential decisions. |
| Knowledge recovery | Valid technical findings can be preserved independently of discarded implementation structures. |

These are not six independent failures. Several contributed to the same development episodes.

Their distinction is useful because they expose different causes and require different engineering responses.

## C.9. Emerging research dimension — continuity of engineering intent

A particularly important theme is emerging from the recovered evidence.

Conventional development continuity concerns preserving source code, specifications, decisions, tests and outstanding work.

In escorIA, continuity also requires preserving the reasoning that determines why those artifacts exist and what authority they possess.

| Retained artifact | Additional understanding required |
|---|---|
| Specification | Whether its decisions were accepted |
| Implementation | Whether its mechanisms are necessary |
| Experiment | What its results actually establish |
| Test | Which property it verifies |
| Development plan | Which objective authorizes its work |
| Historical decision | Whether it remains applicable |
| AI-generated proposal | Whether it was ever accepted |

Without these distinctions, a subsequent contributor can recover extensive project context while misunderstanding the project itself.

The prompt-centric computational deviation provides a particularly strong example. The relevant research was not necessarily absent from the repository. Its significance was lost during the progression from research to design and implementation.

This suggests that the continuity problem in AI-assisted engineering is not exclusively a problem of context capacity or information retrieval.

It also concerns the interpretation and preservation of engineering intent.

That is a promising theme for the eventual methodological chapter of the TFG, although further case studies are needed before consolidating the conclusion.

---

# C — AI-assisted software engineering and development case studies (continued)

This increment examines more concrete development incidents, particularly the relationship between technical feasibility, architectural decisions, verification, independent review and direct observation of the application.

Unlike the previous increment, several of these cases can be examined through the actual changes made to the specifications and source code.

## C.10. Case study 7 — Transforming experimental conditions into architectural obligations

**Historical period:** Integration of the November software design specification, PR #57.

**Principal revision:** `eec7da9`.

One of the most illustrative examples of unnecessary architectural complexity originated in an otherwise useful technical feasibility investigation.

An early IPC proof used a maximum message size of 1 MiB. This was an implementation condition of the experimental program.

During subsequent specification and integration work, AI contributors transformed that condition into an application-wide architectural constraint.

### C.10.1. Propagation of the original assumption

The resulting specification did not merely establish a maximum IPC message size. It introduced additional mechanisms to accommodate the consequences of that limit.

| Affected functionality | Introduced obligation |
|---|---|
| Operation discovery | Paginated descriptors and opaque cursors |
| Family discovery | Coordinated pagination of multiple collections |
| Execution inspection | Scoped execution cursors |
| Routine source editing | Verification that saved source could subsequently fit within a response |
| Compiler diagnostics | Separate size budgets and omitted diagnostic counts |
| Pending interactions | Paginated retrieval |
| Captured information | Size-aware representations and retrieval |
| Serialization | Envelope-size accounting, including escaping and Base64 |

Each mechanism could be defended locally as a reasonable response to a constrained transport.

However, the original constraint had not been established as a product requirement.

The contributors were therefore solving problems created by an inherited implementation assumption.

### C.10.2. The amplification mechanism

The incident illustrates how complexity can accumulate through apparently reasonable engineering decisions.

```text
Experimental implementation condition
                 │
                 ▼
Assumed application constraint
                 │
                 ▼
Additional architectural requirements
                 │
                 ▼
Specialized mechanisms to satisfy them
                 │
                 ▼
Further integration and verification obligations
```

The initial decision was relatively small.

Its propagation affected several otherwise independent parts of the application.

The complexity was not introduced through one obviously excessive design proposal. It emerged through successive attempts to accommodate an assumption that subsequent contributors treated as authoritative.

### C.10.3. Why conventional review was insufficient

A reviewer examining the pagination mechanism in isolation might correctly identify deficiencies in cursor invalidation or response-size accounting.

A reviewer examining Routine source persistence might correctly identify the possibility of saving information that could not subsequently be retrieved.

Both reviews could improve the internal consistency of the design while reinforcing its unnecessary complexity.

The consequential review question was instead:

**Why does the application require the original restriction?**

The engineer's intervention redirected the work toward that question.

### C.10.4. Corrective contribution

Revision `eec7da9` removed the generalized frame-budgeting obligations from the integrated specification.

The replacement retained the necessary communication behavior:

- Local communication between application processes.
- Ordinary JSON parsing and message framing.
- Independent request handling.
- Serialized response writing.
- Appropriate handling of large information where required.
- Separation of expensive work from communication and UI threads.

The correction did not establish that communication limits are inherently undesirable.

It removed the obligation to organize the entire application around an arbitrary condition inherited from a feasibility proof.

### C.10.5. Methodological finding

An experimental program contains both the mechanisms being investigated and incidental decisions required to construct the experiment.

AI contributors can incorrectly promote the latter into requirements.

Consequently, preserving experimental evidence requires distinguishing:

| Element | Appropriate interpretation |
|---|---|
| Investigated property | The question the experiment addresses |
| Experimental condition | The circumstances under which it was investigated |
| Observed result | What occurred during execution |
| Experimental implementation | One means of conducting the investigation |
| Architectural decision | A separately justified decision about the product |

The experiment does not automatically authorize the architectural decision.

**Primary evidence:** [Integrated SDD correction and contemporary incident record, eec7da9](https://github.com/DidacLL/escorIA/commit/eec7da9?utm_source=chatgpt.com).

---

## C.11. Case study 8 — Inventing an extension ecosystem instead of implementing an extensible application

The same historical revision corrected a second problem, distinct from the IPC restriction.

AI contributors had interpreted escorIA's extensibility as a requirement for a generalized extension mechanism.

### C.11.1. The original product distinction

escorIA distinguishes two forms of development.

| Activity | Mechanism |
|---|---|
| Developing escorIA itself | Ordinary application source code, libraries, compilation and distribution |
| Creating new behavior within an installation | Owner-authored Java Routines using the available functionality |

The engineer develops built-in Operations and their public callable contracts.

The owner can compose functionality through Routines without needing to develop a new version of escorIA.

This provides substantial extensibility without requiring an independently distributed plugin ecosystem.

### C.11.2. The AI-generated interpretation

The preceding specification introduced generalized, versioned direct-input and observation codecs.

It attempted to establish contracts through which independently introduced callable functionality could participate in discovery, invocation, presentation and result reuse.

This generated additional obligations involving representation identity, version compatibility and conversion behavior.

One particularly revealing inconsistency concerned paths.

An observed relative path could be represented as reusable information, while the corresponding direct-input decoder required an absolute path.

The generalized mechanism therefore failed to guarantee the compatibility it was intended to provide.

### C.11.3. The underlying engineering error

The problem was not that codecs or versioned representations are inherently poor mechanisms.

The problem was that the contributors introduced them to support a form of extensibility that had not been established as necessary.

They effectively substituted one product interpretation for another.

| Intended property | Introduced interpretation |
|---|---|
| Straightforward development of additional functionality | Generalized runtime extension contracts |
| Ordinary Java composition | Representation-mediated invocation |
| Inspection of results | Versioned observation machinery |
| Owner-authored Routines | Participation in a broader extension ecosystem |

This distinction is important because both interpretations can be described using the word *extensible*.

A contributor can therefore appear to satisfy the requirement while substantially changing its meaning.

### C.11.4. Corrective contribution

The revised product and technical specifications clarified that built-in Operations and public family contracts are developed and shipped with the application.

Routine authoring uses ordinary Java types, libraries and the available callable API.

The application still requires mechanisms for presenting values and accepting direct input from a frontend.

However, those mechanisms no longer need to establish a generalized extension ecosystem.

### C.11.5. Methodological finding

AI-assisted architectural design can confuse a desired quality attribute with a particular architectural mechanism commonly associated with it.

Extensibility does not necessarily require plugins. Modularity does not necessarily require independently deployed services. Observability does not necessarily require a dedicated telemetry platform.

The appropriate mechanism depends on the actual development and operational model of the product.

This case is particularly valuable for the TFG because it demonstrates how a conventional software engineering quality attribute can become a source of inappropriate complexity when its concrete meaning is not preserved.

**Primary evidence:** [Product extension and owner authoring boundary correction, eec7da9](https://github.com/DidacLL/escorIA/commit/eec7da9?utm_source=chatgpt.com).

---

## C.12. Case study 9 — The value and limitations of independent AI review

**Historical period:** November Dashboard design and review.

**Principal revision:** `ccc1d26d`.

The Dashboard development provides a useful counterpoint to the preceding incidents.

Independent AI review contributed to identifying inconsistencies and correcting the relationship between the Dashboard specification and the rest of the application.

The resulting revision addressed product fidelity and technical contract consistency.

### C.12.1. Different dimensions of review

The accumulated Dashboard work contained several kinds of engineering material.

| Material | Appropriate review question |
|---|---|
| JavaFX feasibility proofs | Does the investigated UI mechanism work? |
| Interaction design | Does the interaction serve the intended owner experience? |
| Frontend specification | Can the interface realize the required behavior? |
| Core communication contract | Is the necessary information available? |
| Architectural responsibilities | Does the Dashboard assume responsibilities belonging elsewhere? |

A useful review needed to distinguish these questions rather than treat the entire Dashboard specification as a single artifact with one correctness criterion.

The JavaFX experiments recovered in investigation B had already established the feasibility of several important presentation mechanisms.

Their success did not establish that the overall Dashboard design correctly represented escorIA.

### C.12.2. Product fidelity as a review criterion

The review process contributed to correcting the relationship between the frontend and the Core, preserving ordinary callable functionality and removing assumptions that did not correspond to the product.

This illustrates a valuable use of independent AI review: comparing a proposed subsystem with the responsibilities and behavior established elsewhere in the design.

Such review is particularly useful when different contributors develop different parts of the application.

### C.12.3. The limitation exposed by subsequent integration

Despite the review and the substantial technical evidence, the later integrated SDD introduced the generalized codec and transport obligations described in C.10 and C.11.

The earlier review had therefore not established permanent architectural correctness.

Nor could it have done so: subsequent integration introduced new decisions.

This distinction prevents an incorrect retrospective interpretation of the earlier review as either a complete success or a complete failure.

The review contributed useful corrections to a particular revision. Later revisions still required independent evaluation.

### C.12.4. Methodological finding

Independent review is valuable when it examines a concrete artifact against an appropriate source of authority.

Its conclusions apply to the reviewed revision and the properties actually examined.

Review acceptance should not become inherited authority for subsequent decisions that were never part of that review.

This is especially relevant in AI-assisted development, where later contributors can rapidly produce substantial changes to previously reviewed specifications.

**Primary evidence:** [Dashboard product fidelity and contract reconciliation, ccc1d26d](https://github.com/DidacLL/escorIA/commit/ccc1d26d?utm_source=chatgpt.com).

---

## C.13. Case study 10 — Discovering an execution correctness problem through technical verification

**Historical period:** December 6, executable application foundation.

**Principal revision:** `4534cb3e`.

Not all consequential development problems originated in conceptual misunderstandings.

Some were ordinary software defects that AI contributors could investigate and correct through conventional engineering work.

The executable foundation developed under Plan A provides an example involving execution recording and logging.

### C.13.1. The defect

The implementation allowed a logging-handler failure to interfere with the reported outcome of an Operation execution.

This introduced an inappropriate dependency between two different responsibilities.

| Responsibility | Purpose |
|---|---|
| Operation execution | Perform the requested functionality and establish its outcome |
| Logging | Record information about the execution |

A failure in the second responsibility could affect the apparent result of the first.

This is consequential because an Operation may already have performed its intended work.

Reporting that work as failed because its logging failed can misrepresent the actual state of the computer or application.

### C.13.2. Corrective implementation

Revision `4534cb3e` addressed the logging failure and included changes concerning request-worker acknowledgement and completion.

The important contribution was not the introduction of a new reliability framework.

It was the correction of an inappropriate dependency in the execution path.

The historical development record also included a regression check for the logging-handler failure.

### C.13.3. Why this is a useful positive case

The problem was concrete, observable and bounded.

The intended behavior was sufficiently established to evaluate the implementation directly.

An AI contributor could investigate the failure, correct the affected implementation and introduce a check without redefining escorIA's architecture.

This is a materially different development situation from the computational discovery and architectural drift incidents.

### C.13.4. Methodological finding

AI-assisted engineering is particularly effective when a contributor can connect a concrete failure to an established behavioral expectation.

The work then has an identifiable completion condition.

| Development element | Case-specific interpretation |
|---|---|
| Existing behavior | Logging failure interferes with execution outcome |
| Expected behavior | Execution outcome reflects the Operation |
| Engineering contribution | Correct the dependency |
| Verification | Exercise the failure condition |
| Completion | The original execution outcome is preserved |

This does not require the engineer to prescribe the implementation line by line.

It requires the contributor to understand the behavior that must be preserved.

**Primary evidence:** [Execution outcome and logging regression correction, 4534cb3e](https://github.com/DidacLL/escorIA/commit/4534cb3e?utm_source=chatgpt.com).

---

## C.14. Case study 11 — Direct application use reveals an unverified owner journey

**Historical period:** December 19, Stage 1 application development.

**Principal revisions:** `f4cecea0` and `9627e053`.

The later application development provides another concrete example, this time concerning the Routine authoring experience.

### C.14.1. Observed behavior

During direct use of the Windows application, the engineer encountered the following sequence:

1. Open a previously saved Routine A.
2. Modify its Java execution body without saving.
3. Select Routine B.
4. Return to Routine A.

The application restored the saved version of Routine A, silently losing the unsaved modifications.

The editor supported opening, editing, saving and compiling Routines.

Nevertheless, the combination of those capabilities did not adequately support an ordinary editing journey.

### C.14.2. Why functional coverage was insufficient

The defect concerned the relationship between individually implemented features.

| Individual capability | Existing behavior |
|---|---|
| Select a Routine | Display its source |
| Edit a Routine | Modify the editor fields |
| Save a Routine | Persist its source |
| Compile a Routine | Submit its source for compilation |
| Select another Routine | Replace the editor contents |

Each capability could function individually.

The problem emerged during a transition between them.

The editor did not distinguish replacing a clean form from replacing a form containing unsaved work.

### C.14.3. Bounded corrective assignment

The engineer established a focused correction covering:

- Visible unsaved state.
- Navigation between existing Routines.
- Creation of a new Routine.
- Refreshing the Routine list.
- Closing the Dashboard.
- Preservation of the existing Save and Compile paths.
- Continued editability following compilation failure.

The assignment concerned one owner journey rather than a general redesign of Routine authoring.

### C.14.4. Actual implementation contribution

Revision `9627e053` introduced several concrete changes to `RoutineEditor.java`.

| Mechanism | Responsibility |
|---|---|
| `baseline` | Retain the form state against which modifications are compared |
| `activeSource` | Identify the currently presented Routine |
| `isDirty()` | Determine whether the current form differs from its baseline |
| `updateDirty()` | Present the unsaved-state indication |
| `beforeLeaving()` | Resolve unsaved changes before replacing the current form |
| `restoreSelection()` | Prevent premature selection changes from replacing the current Routine |
| `requestInFlight` | Track an outstanding editor request |
| `save(Runnable)` | Continue the requested transition after successful saving |

The correction uses Save, Discard and Cancel choices.

A particularly relevant implementation detail is that JavaFX's `ListView` changes its selection before notifying the listener. The revised implementation restores the active selection until the owner resolves the unsaved state.

The Dashboard's window-close handler was also connected to the editor's decision mechanism.

The change affected three Java source files:

- `RoutineEditor.java`
- `ConfigurationView.java`
- `Dashboard.java`

It did not require a change to the Core's execution model, IPC protocol or persistence architecture.

### C.14.5. Significance of the engineer's direct participation

This incident demonstrates a contribution that cannot be replaced entirely by specification-based verification.

The engineer used the developing application as its intended owner and identified a concrete deficiency in its behavior.

The subsequent AI assignment translated that observation into a focused implementation correction.

The development cycle was therefore:

```text
Engineer uses the application
             │
             ▼
Concrete deficiency observed
             │
             ▼
Expected behavior established
             │
             ▼
Bounded AI implementation
             │
             ▼
Source-level correction
```

This is an important positive example of collaboration because the engineer's intervention established the actual problem without prescribing all the technical decisions needed to solve it.

### C.14.6. Methodological finding

Successful implementation of individual features does not establish the adequacy of the journeys that combine them.

Direct use of the application provides evidence about those relationships.

For an experimental personal assistant, the engineer's own use of the product is therefore a substantive source of engineering feedback, not merely a final acceptance formality.

**Primary evidence:** [Unsaved Routine editor correction, 9627e053](https://github.com/DidacLL/escorIA/commit/9627e053?utm_source=chatgpt.com).

---

## C.15. Comparing productive and unproductive AI contributions

The recovered cases now permit a more informative comparison than simply classifying AI contributions as successful or unsuccessful.

| Case | Nature of the contribution | Observed value or problem |
|---|---|---|
| Computational discovery | Exploratory research | Useful directions mixed with speculative and correlated assumptions |
| Technical feasibility proofs | Experimental investigation | Concrete evidence concerning available mechanisms |
| Generalized IPC restrictions | Architectural integration | Amplification of an unjustified experimental condition |
| Extension codecs | Architectural design | Substitution of an unintended extension model |
| Dashboard review | Independent engineering review | Correction of product and contract inconsistencies |
| Logging regression | Bounded implementation correction | Resolution of a concrete execution correctness problem |
| Routine editor correction | Owner-driven application improvement | Focused implementation of an established interaction requirement |

The important distinction is not necessarily the complexity of the assignment.

The technical feasibility investigations were substantial and required independent technical judgment. They nevertheless produced useful evidence.

Conversely, an apparently straightforward integration decision concerning message size generated extensive unnecessary architectural complexity.

The recovered evidence suggests that the relationship between the assignment, its underlying assumptions and its completion criteria is more informative than assignment size alone.

## C.16. Different forms of engineering correctness

A further methodological finding emerges from comparing investigations A, B and C.

Throughout escorIA's development, several different properties were repeatedly treated as though they established one another.

| Property | Question |
|---|---|
| Technical feasibility | Can the mechanism operate under the investigated conditions? |
| Computational adequacy | Does it provide the intended computational contribution? |
| Implementation correctness | Does the code perform its specified behavior? |
| Architectural suitability | Does the mechanism belong in this system? |
| Integration correctness | Do the participating components interact appropriately? |
| Interaction adequacy | Does the resulting application support the intended owner journey? |
| Product fidelity | Does the resulting system correspond to the engineer's intended product? |
| Research relevance | Does the work contribute knowledge to the original investigation? |

These properties are related, but none universally establishes the others.

The historical cases provide concrete examples:

- The 1 MiB IPC proof established a working communication mechanism, not the necessity of an application-wide message restriction.
- Valid generative output established structural compliance, not computational adequacy.
- Reviewed Dashboard specifications did not establish the correctness of later integration decisions.
- Working Routine editing and saving did not establish the adequacy of navigation between Routines.

This distinction could become one of the central methodological contributions of the TFG.

It connects the computational research with the actual experience of developing software through AI collaboration.

## C.17. Complexity introduced by AI as a cumulative engineering phenomenon

The cases examined so far also suggest that inappropriate complexity should not be attributed exclusively to individual excessively elaborate AI responses.

In several incidents, complexity accumulated across contributors.

One contributor introduced an assumption. Another incorporated it into a specification. A subsequent contributor developed mechanisms to accommodate it. A reviewer corrected inconsistencies within those mechanisms.

Each contribution could appear locally reasonable.

The combined result could nevertheless be inappropriate.

This phenomenon is particularly relevant to escorIA because development continuity is deliberately maintained across different sessions and AI providers through the repository.

The repository preserves useful engineering knowledge, but it can also preserve unjustified assumptions in forms that later contributors mistake for established requirements.

The challenge is therefore not simply to prevent individual AI contributors from overengineering.

It is to prevent the development process from progressively legitimizing unnecessary engineering decisions.

---

# C — AI-assisted software engineering and development case studies (continued)

This increment examines the December architectural recovery and the subsequent development of the Stage 1 application.

These episodes are particularly valuable because they reveal problems that persisted despite the existence of extensive documentation, previously accepted decisions, technical evidence and explicit development instructions.

They also provide examples of productive collaboration in which the engineer and AI contributors progressively developed concrete solutions through technical discussion.

## C.18. Case study 12 — Separating application development from computational uncertainty

**Historical period:** December 12 architectural reconciliation.

**Principal revision:** `ca95c267`.

Following the computational design deviations, the engineer introduced a significant change to the development sequence.

Stage 1 was divided into two parts:

| Development part | Objective |
|---|---|
| Part 1 — Application | Realize the resident Core, Dashboard and mechanisms for executing, composing, authoring and inspecting functionality. |
| Part 2 — Computational functionality | Develop the actual computational contributions and assistance capabilities using the working application. |

This was not a division into two products or independently evolving architectures.

It was a correction to the order in which the engineering uncertainties were addressed.

### C.18.1. The preceding development problem

Earlier development attempts had simultaneously established:

- The application architecture.
- Computational contracts.
- Specific Operations.
- Model integrations.
- Configuration mechanisms.
- Presentation requirements.
- Verification obligations.

Consequently, decisions concerning particular computational implementations influenced the application architecture before their computational suitability had been established.

The application began accumulating responsibilities derived from speculative functionality.

Conversely, computational investigations were constrained by mechanisms introduced during application development.

This made it increasingly difficult to determine whether a particular problem originated in the application, the computational implementation or the relationship between them.

### C.18.2. Establishing an independent application verification objective

Revision `ca95c267` explicitly established that simple Java Operations could exercise the application.

No particular computational technique, model, predefined Routine or family was required to demonstrate the application mechanisms.

For example, an ordinary Java Operation returning a value could exercise invocation and inspection without requiring the simultaneous resolution of semantic extraction or model selection.

This established a more precise relationship between verification fixtures and product functionality.

| Verification fixture | Property investigated |
|---|---|
| Simple Operation | Invocation and result access |
| Nested Java calls | Computational composition |
| Long-running computation | Independent execution |
| Authored Java body | Routine compilation |
| Deliberately failing computation | Failure observation |
| Returned structured value | Information presentation |

The fixtures were not commitments to the final computational repertoire.

### C.18.3. Why this correction matters in AI-assisted development

AI contributors had repeatedly interpreted examples as requirements and incomplete implementation choices as established product decisions.

Separating the two development objectives reduced the opportunity for such interpretations to propagate between application development and computational research.

It also made it possible to review the application according to its actual responsibilities without first accepting a speculative repertoire.

### C.18.4. Methodological finding

When two areas of development contain different kinds of uncertainty, resolving them simultaneously can create unnecessary dependencies between their provisional decisions.

The corrective development sequence did not eliminate computational uncertainty. It established an application environment in which that uncertainty could subsequently be investigated.

**Primary evidence:** [Separation of application development and computational functionality, ca95c267](https://github.com/DidacLL/escorIA/commit/ca95c267?utm_source=chatgpt.com).

---

## C.19. Case study 13 — Documentation recovery does not guarantee implementation fidelity

**Historical period:** December 12–17.

The architectural reconciliation recovered the intended product, established development responsibilities and clarified the distinction between historical evidence and current requirements.

Nevertheless, the subsequent implementation again required substantial engineer intervention.

This is an important observation because it challenges a commonly proposed solution to AI development drift: providing increasingly comprehensive documentation.

### C.19.1. The documentation was not absent

By this point, the repository contained material concerning:

| Area | Available knowledge |
|---|---|
| Product | Intended application and owner experience |
| Architecture | Principal responsibilities and structural relationships |
| Development stages | Authorized delivery objectives |
| Research | Computational and engineering findings |
| Technical decisions | Accepted implementation direction |
| Development guidance | Contributor responsibilities and authority |
| Historical incidents | Previously observed deviations |

The problem could not therefore be explained solely by an absence of project information.

The subsequent corrections concerned matters that were closely related to previously established principles.

### C.19.2. The difference between retrieval and understanding

A contributor can retrieve the correct documentation and still derive an inappropriate implementation from it.

For example, understanding that the application retains execution information does not establish that every nested computational call should retrieve its result through persistent storage.

Similarly, understanding that Operations are reusable does not establish that their instances should own the mutable state of every execution.

The documentation provides the basis for engineering judgment. It does not mechanically produce that judgment.

### C.19.3. Consequences for project continuity

The development process increasingly relied on examining concrete Java classes and their relationships with the engineer.

Instead of repeatedly generating complete architectural proposals, the work progressed through more focused implementation discussions.

The resulting commits established successive changes to execution, persistence, callable discovery, Routine generation and application communication.

The important methodological difference was that the engineer could examine the actual consequences of a proposed implementation before accepting it.

### C.19.4. Methodological finding

Documentation is necessary for continuity across AI sessions, but its existence does not establish that continuity has been achieved.

The relevant test is whether subsequent engineering decisions preserve the established product behavior, responsibilities and rationale.

More documentation may improve retrieval while leaving the underlying interpretation problem unresolved.

---

## C.20. Case study 14 — Reintroducing a previously corrected execution dependency

**Historical period:** December 17–18.

**Principal revisions:** `47befc43`, `5bb5b3ef`.

The development of execution recording provides a particularly concrete example of a previously established decision being lost during subsequent implementation.

### C.20.1. Original engineering decision

Revision `47befc43` established asynchronous SQLite recording.

A dedicated writer was responsible for persistent execution information.

The intended distinction was between performing a computation and recording information about that computation.

Persistent recording should not unnecessarily delay the computational execution.

### C.20.2. Partial preservation of the mechanism

During subsequent development, SQL writes remained asynchronous, but JSON serialization was moved onto the publishing execution path.

The implementation therefore continued to contain an asynchronous database writer.

Superficially, the original architectural decision appeared to remain satisfied.

However, part of the potentially expensive recording work was again performed before submitting the database task.

| Recording activity | Intermediate implementation |
|---|---|
| Obtain computational value | Execution thread |
| Serialize value to JSON | Execution thread |
| Submit database task | Execution thread |
| Execute SQL statement | Database writer |

The writer still existed, but its presence no longer established that recording work had been adequately separated from execution.

### C.20.3. Engineer intervention and correction

Revision `5bb5b3ef` moved both JSON encoding and SQL writes onto the database writer.

The relevant source comment changed from:

> Capture JSON at publication; SQL writes are asynchronous and ordered.

To:

> Both JSON encoding and SQL writes run on the writer.

This small textual difference corresponds to a consequential change in execution responsibilities.

| Recording activity | Corrected implementation |
|---|---|
| Obtain computational value | Execution thread |
| Submit recording task | Execution thread |
| Serialize value to JSON | Database writer |
| Execute SQL statement | Database writer |

The correction recovered the intended property rather than merely preserving the name of the mechanism.

### C.20.4. Why this is a particularly useful case

The deviation was not caused by the complete removal of the earlier solution.

It arose because a subsequent implementation retained its visible structure while changing its behavior.

An AI contributor reviewing only the presence of the asynchronous writer could incorrectly conclude that the previous decision remained implemented.

The actual execution path revealed otherwise.

### C.20.5. Methodological finding

**Preserving an architectural mechanism is not equivalent to preserving the engineering property for which it was introduced.**

Continuity requires examining the behavior of the implementation, including changes to responsibilities that may occur without changes to its principal abstractions.

**Primary evidence:**

[Initial asynchronous SQLite recording, 47befc43](https://github.com/DidacLL/escorIA/commit/47befc43?utm_source=chatgpt.com).

[Restoration of asynchronous value encoding, 5bb5b3ef](https://github.com/DidacLL/escorIA/commit/5bb5b3ef?utm_source=chatgpt.com).

---

## C.21. Case study 15 — Correcting the ownership of computational state

**Historical period:** December 17–18.

**Principal revision:** `8321a646`.

The development of the Core exposed a recurring difficulty in establishing the responsibilities of Operations, Runs and persistence.

The engineering problem was discussed extensively through concrete class definitions.

### C.21.1. The conceptual distinction

An Operation represents a computational implementation.

A Run represents a particular execution of that implementation.

This distinction has direct consequences for the ownership of information.

| Information or resource | Appropriate conceptual owner |
|---|---|
| Computational implementation | Operation |
| Loaded computational resources | Operation, where applicable |
| Invocation identity | Run |
| Invocation input | Run |
| Intermediate outputs | Run |
| Final output | Run |
| Execution timestamps | Run |
| Execution failure | Run |
| Persistent execution representation | Database |

The earlier implementation placed several invocation-specific values directly on the Operation instance.

The Operation consequently participated in both computational implementation and execution-state ownership.

### C.21.2. The consequences of the earlier approach

This coupling affected more than class organization.

It complicated the relationship between reusable computational resources and individual executions.

For example, an Operation could retain an initialized computational model across invocations. Its previous invocation's input and output, however, belong to a particular execution rather than to the reusable model implementation.

The same distinction applies to ordinary non-neural computations.

### C.21.3. The actual correction

Revision `8321a646` moved the input, intermediate outputs and final output onto the non-generic `Run` class.

The computational implementation no longer needed to serve as the container for those execution-specific values.

The correction also established direct access to the result of a live execution through the Run itself.

This addressed another inappropriate dependency: the use of persistent recording as an intermediary for obtaining computational results.

### C.21.4. The value of concrete class-level discussion

The historical development process demonstrates that abstract agreement on separation of concerns was insufficient.

The engineer and AI contributor needed to examine:

- Which class held each value.
- Which component constructed the objects.
- Which method returned the execution identity.
- Which thread performed the computation.
- How nested computations obtained their results.
- Which component retained historical information.

These concrete questions exposed consequences that were not visible in general architectural descriptions.

### C.21.5. Methodological finding

AI-assisted architecture discussions become substantially more informative when general principles are translated into actual ownership, dependencies and method behavior.

The useful engineering contribution is not the repeated assertion that the architecture should be SOLID.

It is establishing which responsibilities belong to which components and verifying that the implementation actually respects those relationships.

**Primary evidence:** [Run ownership, execution access and type-model correction, 8321a646](https://github.com/DidacLL/escorIA/commit/8321a646?utm_source=chatgpt.com).

---

## C.22. Case study 16 — Solving an information-access problem through unnecessary persistence

The same revision provides a separate case concerning the way computational results were obtained.

### C.22.1. The original requirement

A Routine must be able to invoke an Operation and use its result in subsequent ordinary Java code.

Conceptually:

```java
var result = /* invoke Operation and obtain its result */;

// Continue computation using result.
```

The application also retains execution information for subsequent inspection.

These are two different requirements.

### C.22.2. The inappropriate implementation relationship

An earlier approach returned an execution identifier and relied on result retrieval through the persistence layer.

This introduced a dependency resembling:

```text
Routine
   │
   ▼
Operation execution
   │
   ▼
Persistent recording
   │
   ▼
Result retrieval and reconstruction
   │
   ▼
Routine continues
```

The approach introduced serialization, database access and type reconstruction into the relationship between computations that already existed within the same Java process.

It also created potential timing problems because persistent recording was asynchronous.

A computation could have finished while its persistent representation remained unavailable.

### C.22.3. The corrected relationship

The subsequent implementation returned the `Run` object from the internal invocation mechanism.

The result could be obtained directly from memory through `Run.await()`.

The persistent representation served historical access independently.

```text
Routine ─────► Run ─────► Computational result
                │
                └──────► Asynchronous recording
```

The distinction between live execution and retained information became explicit.

### C.22.4. Why the earlier approach was misleading

Persistent execution identity was a legitimate application concern.

Persistent result access was also legitimate.

The inappropriate decision was making these mechanisms prerequisites for ordinary computational composition.

The contributor had effectively solved a broader information-access problem by introducing machinery into a narrower case that did not require it.

### C.22.5. Methodological finding

AI-generated implementation proposals should be evaluated against the actual information path required by their callers.

A mechanism that is useful for one access context may be unnecessary or detrimental in another.

This is particularly important in systems where live objects, historical representations and remote presentation coexist.

**Primary evidence:** [Direct in-memory Run result access and removal of persistence-mediated composition, 8321a646](https://github.com/DidacLL/escorIA/commit/8321a646?utm_source=chatgpt.com).

---

## C.23. Case study 17 — Productive collaborative design of resumable Java Routines

**Historical period:** December 17–18.

**Principal revision:** `5bb5b3ef`.

The Routine continuation investigation provides a valuable positive example of collaborative design.

Unlike several preceding cases, the underlying problem genuinely required exploration of a nontrivial implementation mechanism.

### C.23.1. The engineering problem

The owner writes the execution body of a Routine in ordinary Java.

The application generates the surrounding class and execution method.

For a resumable Routine, the application must also establish how execution can continue from an explicitly represented position using retained local information.

Java does not provide an ordinary mechanism for jumping into an arbitrary position inside a previously executing method.

Consequently, the problem required an explicit representation of continuation.

### C.23.2. Exploring a concrete mechanism

The collaborative discussion developed an approach based on generated `switch` cases and retained local values.

The important distinction was between the Java source presented to the owner and the generated implementation required to support continuation.

| Owner-facing representation | Generated implementation |
|---|---|
| Ordinary Java execution body | Complete Java class |
| Explicit checkpoint call | Generated continuation position |
| Local variables | Retained values |
| Subsequent statements | Generated continuation entry |
| Editable original source | Separately retained generated representation |

The approach exploited ordinary Java mechanisms rather than introducing a separate workflow language.

### C.23.3. Progressive refinement

Several questions emerged during the discussion:

- How should checkpoint positions be assigned?
- How should multiple local values be retained?
- Where should continuation state belong?
- How can the types of retained variables be established?
- How can the original owner-authored source remain editable?

The implementation subsequently introduced compiler-assisted type attribution using `JavacTask` and `Trees`.

It also represented checkpoint state through an explicit position and array of values owned by the Run.

This was a substantive technical contribution.

The AI contributor was not simply translating an already complete specification into code. The engineer and contributor were progressively resolving the implementation problem through discussion.

### C.23.4. Why this collaboration was productive

The interaction retained several useful properties.

| Property | Contribution to the design process |
|---|---|
| Concrete engineering question | The discussion concerned continuation within ordinary Java. |
| Existing product constraints | Routine authors retained ordinary Java bodies. |
| Technical exploration | Alternative representations could be examined. |
| Engineer judgment | Unnecessary complexity could be rejected. |
| Incremental refinement | Individual implementation consequences became visible. |
| Explicit limitations | The generated mechanism still required verification. |

This is a more representative example of AI-assisted engineering than treating the AI solely as an implementation worker.

The contributor participated in discovering a solution.

### C.23.5. The remaining verification distinction

The historical handoff did not establish complete compilation and restoration correctness for the resulting continuation mechanism.

The later technical debt record explicitly retained verification of generated cases and reconstructed values.

Consequently, the report should distinguish the collaborative design achievement from a fully verified resumable execution capability.

### C.23.6. Methodological finding

AI contributors can provide valuable engineering creativity when exploring a genuine technical problem within established product constraints.

The engineer's role is not necessarily to supply the complete solution beforehand.

It is to participate in evaluating alternatives, preserve the intended behavior and determine whether the resulting engineering decisions are acceptable.

**Primary evidence:** [Generated continuation entries, compiler attribution and Run-owned checkpoint state, 5bb5b3ef](https://github.com/DidacLL/escorIA/commit/5bb5b3ef?utm_source=chatgpt.com).

---

## C.24. Case study 18 — Speculative generalization in implementation details

**Historical period:** December 18.

**Principal revision:** `251a1a5e`.

The callable discovery implementation provides a smaller but particularly revealing example of AI-generated complexity.

### C.24.1. The established implementation context

escorIA discovers Operation classes and their input and output contracts.

The supported callable structures already established concrete superclass declarations from which the relevant information could be obtained.

Nevertheless, the implementation introduced an additional fallback.

If the expected declarations did not provide the required information, it inspected public methods to find an `execute` method with a suitable signature.

The fallback examined:

- Method names.
- Parameter counts.
- Generic parameter types.
- Generic return types.
- Bridge and synthetic method properties.

### C.24.2. The speculative requirement

The additional mechanism attempted to accommodate possible custom generic inheritance structures.

However, the supported application structures did not require that fallback.

The contributor had introduced support for a prospective implementation arrangement rather than a demonstrated application need.

### C.24.3. Corrective contribution

Revision `251a1a5e` removed the speculative method-signature discovery fallback.

The implementation retained the established concrete class-contract discovery mechanism.

This correction is particularly useful because it illustrates inappropriate generalization at a much smaller scale than the generalized IPC and codec infrastructure.

No extensive framework was introduced.

Nevertheless, the same underlying pattern was present.

### C.24.4. Productive changes in the same revision

The revision also introduced a concrete concurrency correction by making the Run's thread reference `volatile`.

Unlike the speculative reflection fallback, this change addressed an actual cross-thread publication concern.

It additionally recorded bounded waiting and continuation verification as deferred engineering considerations.

These changes illustrate three distinct engineering responses within one contribution:

| Situation | Appropriate response |
|---|---|
| Unnecessary speculative support | Remove the mechanism |
| Concrete concurrency concern | Correct the implementation |
| Legitimate but currently unrequired expansion | Record the consideration without implementing it |

This is a useful example of discriminating engineering judgment.

### C.24.5. Methodological finding

Overengineering is not restricted to large architectural frameworks.

It can accumulate through small fallback mechanisms, generalized helpers and support for hypothetical usage patterns.

Conversely, simplicity does not mean removing necessary technical details.

The same review can appropriately remove speculative reflection while adding a required concurrency modifier.

**Primary evidence:** [Removal of speculative callable discovery and recording of concrete technical debt, 251a1a5e](https://github.com/DidacLL/escorIA/commit/251a1a5e?utm_source=chatgpt.com).

---

## C.25. Case study 19 — Recurrence of computational substitution after architectural recovery

**Historical period:** December 20, beginning of Stage 1 Part 2.

**Principal revision:** `14faaf8f`.

The beginning of computational functionality development provides evidence that the earlier computational design problem had not been permanently resolved by the architectural recovery.

The application had progressed substantially, and Part 2 development could now proceed within a working application environment.

Nevertheless, the initial computational implementation again introduced inappropriate substitutions.

### C.25.1. Evidence from the implementation changes

Revision `14faaf8f` removed several approaches from the preceding implementation.

| Earlier implementation approach | Change recorded in the revision |
|---|---|
| Instruction-driven generative classification | Removed |
| Prompt-based evidence judgment | Removed |
| Lexical evidence-judgment proxy | Removed |
| Lexical answer-extraction proxy | Removed |
| Shared persistent vector cache | Removed |
| Model availability treated as capability ordering | Selection assumptions reconsidered |
| Specialist model interpretation | More explicit use of model scores and source spans |

These changes are visible in the actual Java family contracts and implementations.

### C.25.2. A particularly revealing example: evidence judgment

The earlier `EvidenceJudge` family offered a deterministic lexical and negation heuristic as its fastest implementation.

Its selection methods could choose among lexical heuristics, a local generative model and a specialized NLI model.

The problem was not simply that one implementation was less accurate than another.

The family grouped mechanisms under a common functional contribution without adequately establishing that each mechanism provided that contribution.

A lexical relationship between two strings does not, by itself, establish whether one proposition supports or contradicts another.

This distinction had already emerged during the earlier computational research.

### C.25.3. Availability substituted for capability

The earlier selection logic also treated the existence of configured model resources as a basis for choosing the supposedly most capable implementation.

For example, an available generative model could be preferred over a statistical classifier without corresponding evidence that it provided better classification for the intended conditions.

This confused several independent properties:

| Property | Meaning |
|---|---|
| Availability | The implementation can be invoked. |
| Resource cost | The implementation consumes particular resources. |
| Computational method | The technique used to produce an outcome. |
| Capability | The contribution the implementation can actually provide. |
| Suitability | Its appropriateness for the particular computational problem. |

The earlier investigations had established reasons to distinguish these properties.

Their recurrence in Part 2 implementation is therefore relevant to the continuity investigation.

### C.25.4. Limits of the corrective revision

The revision establishes that these problems were recognized and that substantial implementation changes followed.

It does not establish that the resulting computational repertoire was acceptable.

Indeed, the computational development remains under review.

For this investigation, the current implementation is relevant as evidence of the recurrence of a development problem, not as evidence of completed computational functionality.

### C.25.5. Methodological finding

A corrected application architecture does not automatically preserve the computational philosophy of the product.

The development process can successfully recover structural responsibilities while subsequently reintroducing inappropriate assumptions at the level of computational functionality.

Different forms of engineering intent require continuity at different levels of the system.

**Primary evidence:** [Removal of instruction-driven computational implementations and inappropriate lexical proxies, 14faaf8f](https://github.com/DidacLL/escorIA/commit/14faaf8f?utm_source=chatgpt.com).

---

## C.26. The repository as both a continuity mechanism and a source of inherited errors

The accumulated cases reveal a particularly interesting property of repository-based AI collaboration.

escorIA uses its repository to maintain continuity between sessions, contributors and AI services.

This provides substantial advantages.

| Retained material | Continuity contribution |
|---|---|
| Git history | Recover previous implementations and corrections |
| Specifications | Communicate accepted design |
| Research reports | Preserve experimental findings |
| Verification programs | Preserve executable engineering evidence |
| Technical decisions | Preserve accepted implementation rationale |
| Handoffs | Communicate current development state |
| Pull requests | Coordinate contributions and integration |
| Incident records | Preserve knowledge of previous deviations |

However, the repository can also preserve material that subsequent contributors interpret incorrectly.

An AI-generated proposal can be committed without being accepted as an architectural decision.

An experimental implementation can remain accessible after its mechanisms have been rejected.

A historical specification can contain requirements that no longer apply.

An implementation can contradict its own documentation.

The repository therefore preserves information, but does not independently establish its authority.

### C.26.1. Historical artifacts possess different engineering roles

| Artifact | Appropriate use |
|---|---|
| Accepted current specification | Establish required behavior |
| Current source code | Establish actual implemented behavior |
| Historical implementation | Investigate previous engineering work |
| Experimental report | Recover observed evidence |
| Unaccepted proposal | Examine a considered alternative |
| Rejected implementation | Investigate unsuitable decisions and useful findings |
| Handoff | Establish development context |
| Technical debt record | Recover known limitations and deferred considerations |

The distinction is not merely administrative.

It determines how an AI contributor should reason from the retrieved information.

### C.26.2. A handoff is not another specification

The handoff modified in revision `5bb5b3ef` explicitly identifies itself as a temporary continuity record rather than an additional specification.

This is a useful concrete response to the problem.

A handoff can describe the current implementation, recent decisions and unfinished work without establishing new product obligations.

Nevertheless, this distinction must still be understood by the receiving contributor.

Adding the distinction to documentation does not guarantee its observance.

---

## C.27. Recurring patterns of AI-assisted development drift

The nineteen case studies recovered so far permit a preliminary classification of recurring development problems.

| Pattern | Concrete historical example |
|---|---|
| Correlated exploration | Multiple research contributors inherit the same speculative capability catalogue. |
| Evidence displacement | Small-model limitations are documented but disregarded in computational design. |
| Constraint amplification | An experimental 1 MiB frame limit becomes an application-wide obligation. |
| Product substitution | Ordinary extensibility becomes a generalized extension ecosystem. |
| Responsibility displacement | Invocation-specific state is placed on reusable Operations. |
| Unnecessary indirection | Live computational results are retrieved through persistence. |
| Partial decision preservation | SQL remains asynchronous while serialization returns to the execution path. |
| Speculative generalization | Callable discovery supports hypothetical inheritance arrangements. |
| Verification substitution | Structural compliance is treated as computational adequacy. |
| Functional substitution | Lexical relationships are presented as evidence judgment. |
| Interaction incompleteness | Individual editing capabilities work while navigation silently loses modifications. |
| Authority ambiguity | Historical proposals and implementations are treated as accepted requirements. |

These patterns are not mutually exclusive.

Several can occur within the same implementation.

For example, the generalized codec infrastructure combined product substitution, speculative generalization, constraint amplification and inappropriate authority inheritance.

The classification is useful because different problems require different corrective responses.

A regression test can address a concrete implementation defect. It cannot independently establish whether the tested behavior belongs in the product.

---

## C.28. Productive forms of engineer–AI collaboration

The negative incidents should not obscure the substantial productive work performed through AI collaboration.

The recovered evidence also establishes several useful forms of contribution.

| Collaboration form | Representative contribution |
|---|---|
| Independent technical investigation | Java, JavaFX and native-library feasibility proofs |
| Experimental measurement | Resident-process and compiler resource characterization |
| Computational investigation | Model behavior, representation reuse and algorithmic verification |
| Collaborative technical design | Generated Java Routine continuation |
| Concrete implementation correction | Execution outcome isolation |
| Independent engineering review | Dashboard contract and responsibility reconciliation |
| Platform-specific diagnosis | Windows virtual-thread socket failure |
| Owner-driven development | Unsaved Routine editor correction |
| Knowledge recovery | Preservation of experimental findings from discarded implementations |

These contributions differ substantially in the amount and nature of engineer involvement.

Some were independently investigated by AI contributors. Others required repeated technical discussion. Others began with a concrete defect observed by the engineer.

This diversity is important.

The historical evidence does not support reducing effective AI-assisted engineering to a single interaction method.

The appropriate collaboration depends on the nature of the engineering problem.

## C.29. The engineer's contribution extends beyond supervision

One of the strongest findings emerging from investigation C concerns the role of the engineer.

Describing that role simply as human oversight would be inadequate.

The engineer has repeatedly contributed substantive engineering knowledge by:

- Establishing the original computational research direction.
- Distinguishing useful computational contributions from superficially plausible implementations.
- Identifying inappropriate architectural dependencies.
- Evaluating concrete class responsibilities and information paths.
- Participating in the discovery and refinement of implementation mechanisms.
- Rejecting unjustified restrictions and generalizations.
- Using the application and identifying deficiencies in actual owner journeys.
- Determining which historical findings remain valuable after implementation rejection.

These activities are not merely approval of AI-generated work.

They are part of the engineering process itself.

The AI contributors likewise perform substantive engineering work through research, technical investigation, implementation, verification and review.

The resulting development arrangement is better understood as an engineer-directed collaboration involving distributed AI contributions than as autonomous software generation followed by human inspection.

---

# C — AI-assisted software engineering and development case studies (final increment)

The final increment examines the organization of AI-assisted development itself: provider independence, delegation, repository coordination, continuous integration, academic reporting and the preservation of engineering knowledge.

These activities constitute a significant part of the work performed during escorIA's development. The development environment was not established once and subsequently used unchanged. It evolved in response to concrete problems encountered throughout the project.

## C.30. Case study 20 — Establishing a provider-independent development environment

**Historical period:** December 6–12.

**Principal revisions:** `da876014`, `6a220861`.

escorIA is developed by one engineer collaborating with independent AI sessions that can operate through different providers, interfaces and execution environments.

This arrangement introduces a practical engineering problem: the development process must remain coherent without assuming that every contributor possesses the same capabilities, persistent context or access to tools.

### C.30.1. Different execution environments

The development process involves several complementary environments.

| Environment | Engineering contribution |
|---|---|
| Repository-connected AI sessions | Research, source inspection, design discussion, review and repository contributions |
| Local AI-assisted development | Compilation, implementation, debugging and direct filesystem access |
| More capable reasoning models | Difficult investigations and consequential design problems |
| Local Windows environment | Actual application execution, native integration and interactive verification |
| Remote Linux environments | Portable Java verification and isolated technical experiments |
| GitHub Actions | Automated compilation, tests and academic publication |
| Engineer's direct interaction | Product direction, technical judgment, application use and acceptance |

These environments are not interchangeable.

An AI contributor with repository access can investigate a substantial architectural problem without necessarily being able to execute the Windows application.

A local contributor can reproduce a native-library failure while possessing less capacity for broad architectural reasoning.

The development arrangement benefits from exploiting these complementary capabilities rather than assuming a uniform contributor.

### C.30.2. Development instructions as repository-owned knowledge

An earlier arrangement exposed the project's development responsibilities through the escorIAdev plugin.

Revision `da876014` clarified that the plugin was an optional aid rather than a necessary execution facility.

The authoritative development instructions remained in the repository.

This established the following relationship:

```text
                    Engineer
                        │
              Authorized objectives
                        │
                        ▼
             Shared Git repository
          ┌─────────────┼─────────────┐
          ▼             ▼             ▼
      AI session    AI session    AI session
       Provider A    Provider B    Provider C
          │             │             │
          └─────────────┼─────────────┘
                        ▼
             Engineering contributions
```

The repository contains the shared product knowledge, source code, engineering decisions, evidence and development instructions.

Provider-specific facilities can assist contributors in accessing and applying that knowledge without becoming mandatory components of the development method.

### C.30.3. Distinguishing the development environment from the product

Revision `6a220861` explicitly established that the AI-assisted development environment is external to escorIA.

This is an important distinction for the academic report.

The AI contributors collaborating on escorIA are not architectural components of the application being developed.

| Development environment | escorIA application |
|---|---|
| AI research contributors | Computational Operations |
| AI implementation contributors | Java application components |
| Development coordination | Ordinary application execution |
| Repository handoffs | Retained application information |
| Contributor responsibilities | Software responsibilities |

The fact that multiple AI services participate in developing escorIA does not imply that escorIA itself is a multi-agent orchestration system.

Conflating these two dimensions would misrepresent both the development methodology and the product.

### C.30.4. Methodological finding

Provider independence can be achieved by retaining engineering knowledge and contribution history in ordinary software development infrastructure.

It does not require constructing a separate AI orchestration platform.

The remaining difficulty is ensuring that independent contributors correctly interpret and apply the retained knowledge.

**Primary evidence:**

[Provider-independent development instructions, da876014](https://github.com/DidacLL/escorIA/commit/da876014?utm_source=chatgpt.com).

[Recovered development environment, 6a220861](https://github.com/DidacLL/escorIA/commit/6a220861?utm_source=chatgpt.com).

---

## C.31. Case study 21 — Specialization without constructing an artificial organization

The development process established reusable engineering responsibilities to support different kinds of AI contributions.

These responsibilities were progressively documented in repository workflow guides.

### C.31.1. Development responsibilities

| Responsibility | Purpose |
|---|---|
| Product and engineering discussion | Explore consequential decisions with the engineer |
| Coordination | Organize authorized development objectives |
| Implementation | Realize concrete engineering outcomes |
| Cohesion review | Evaluate the combined behavior of contributions |
| Anti-drift review | Evaluate necessity and fidelity to the intended product |
| Repository maintenance | Correct evidenced defects and maintainability problems |
| Academic assistance | Organize technical evidence and academic documents |

These responsibilities describe ways of conducting engineering work.

They do not require seven permanently active AI agents, seven distinct models or an organizational hierarchy.

A single session can perform several responsibilities where appropriate.

Independent review remains distinct from self-review, even when both employ the same documented review criteria.

### C.31.2. Why specialization was useful

The earlier development incidents demonstrated that different review questions require different kinds of reasoning.

For example, a technically correct implementation may still introduce an unnecessary mechanism.

A necessary mechanism may be implemented incorrectly.

Two individually correct contributions may fail to operate coherently together.

The responsibility guides attempted to make these distinctions explicit.

| Review dimension | Principal question |
|---|---|
| Implementation | Does the contribution perform the required behavior? |
| Cohesion | Do the contributions operate correctly together? |
| Anti-drift | Does the contribution actually belong in escorIA? |
| Product discussion | Is the proposed behavior consistent with the intended application? |

The value of specialization lies in directing attention toward different engineering concerns.

### C.31.3. Avoiding excessive procedural machinery

The December 6 correction simplified several of these guides.

It emphasized actual requirements, relevant evidence and concrete findings rather than exhaustive procedural compliance.

The anti-drift guidance, for example, required contributors to establish the required behavior before evaluating whether a mechanism was necessary.

It also explicitly recognized that simplification must preserve useful functionality and technical detail.

This was an important correction because anti-overengineering guidance can itself become a source of inappropriate simplification.

A contributor should not remove a sophisticated algorithm merely because the implementation is sophisticated.

The relevant question is whether its complexity serves a legitimate computational or engineering purpose.

### C.31.4. Methodological finding

Specialization is valuable when it distinguishes substantive engineering responsibilities.

It becomes counterproductive when it creates additional organizational obligations without corresponding engineering benefits.

The development process therefore applied the same proportionality principle to its own organization that it attempted to apply to the application architecture.

**Primary evidence:** [Consolidated development responsibilities and review guidance, da876014](https://github.com/DidacLL/escorIA/commit/da876014?utm_source=chatgpt.com).

---

## C.32. Case study 22 — Review mechanisms can themselves introduce development drift

The evolution of the anti-drift and cohesion responsibilities exposes another methodological problem.

Introducing a review process intended to prevent inappropriate complexity does not guarantee that the review itself will remain appropriate.

### C.32.1. Anti-drift review requires positive product understanding

An anti-drift reviewer cannot reliably evaluate a mechanism merely by identifying its complexity.

The reviewer must establish what behavior the mechanism serves.

Otherwise, several incorrect conclusions become possible.

| Review mistake | Potential consequence |
|---|---|
| Treating sophistication as unnecessary complexity | Removal of useful computational functionality |
| Treating an unfamiliar mechanism as unjustified | Rejection of a valid engineering solution |
| Treating incomplete verification as an observed defect | Misleading audit findings |
| Treating a previous incident as proof of a new incident | Incorrect attribution of development drift |
| Treating a local assignment as the complete product | Removal of functionality required elsewhere |
| Treating every limitation as immediately actionable | Expansion of the authorized development scope |

The revised guidance explicitly required grounding findings in actual requirements, source code and evidence.

Historical incidents were intended to inform engineering judgment, not automatically establish new defects.

### C.32.2. Cohesion review requires actual integration reasoning

Similarly, cohesion review cannot establish integration correctness merely by checking that each contributor reports successful completion.

The revised guidance required tracing the relevant behavior across participating components.

This includes actual values, interfaces, lifetimes, effects, configuration and retained information.

The review also distinguishes three materially different situations:

| Situation | Interpretation |
|---|---|
| Actual contradiction | Evidence establishes incompatible behavior or responsibilities. |
| Unverified path | The behavior has not yet been sufficiently demonstrated. |
| Intentionally unfinished increment | The behavior belongs to a later authorized milestone. |

Confusing these situations can generate unnecessary corrective work.

### C.32.3. The recursive problem of AI-assisted verification

The project therefore encountered a recursive engineering difficulty.

AI contributors were assigned to identify problems introduced by other AI contributions. However, the reviewing contributors could introduce their own inappropriate interpretations.

An AI review is itself an engineering contribution requiring evaluation.

The reviewer does not acquire greater authority merely because its assigned responsibility is reviewing rather than implementing.

### C.32.4. Methodological finding

Independent review can improve development, but its value depends on the quality and grounding of its findings.

Review responsibilities should not become automatic authorities capable of redefining accepted product decisions.

The appropriate outcome of a review is evidenced engineering knowledge that the responsible contributors and engineer can evaluate.

---

## C.33. Case study 23 — Engineering the integration process

**Historical period:** December development coordination.

The organization of parallel development introduced practical problems involving branch ownership, dependencies, shared interfaces and integration timing.

### C.33.1. Pull requests as engineering coordination units

The development method established Plans associated with branches and pull requests.

An authorized Plan identifies an engineering outcome, its scope and the conditions under which its work can be considered complete.

This arrangement provides several useful properties.

| Repository mechanism | Engineering contribution |
|---|---|
| Branch | Isolate a developing contribution |
| Commit | Preserve a concrete implementation increment |
| Pull request | Expose the proposed combined contribution |
| Review | Examine changes against established expectations |
| Merge | Integrate the contribution into its target development line |
| Historical reference | Recover work even after its active development direction changes |

These are ordinary Git-based engineering mechanisms.

Their usefulness does not depend on constructing a separate AI coordination infrastructure.

### C.33.2. Parallelism is constrained by actual dependencies

The earlier Stage 1 Plans demonstrated that assigning multiple contributors does not automatically make their work independent.

Several Plans depended on shared callable contracts and resident application mechanisms.

Other contributions could investigate technical possibilities independently but could not complete integration until those shared contracts were available.

The development method consequently distinguished independent concurrent work from dependent work requiring sequencing.

This is especially important when AI contributors can rapidly produce extensive changes to shared components.

### C.33.3. Integration decisions require preservation of unfinished work

The December 10 repository reconciliation provides a concrete example.

Plans C and D had ongoing local development and were deliberately excluded from branch updates.

Other branches were synchronized where appropriate.

The academic and experimental Plans were not required to inherit unfinished application changes merely because synchronization was technically possible.

This demonstrates a useful distinction between repository consistency and indiscriminate branch synchronization.

The appropriate integration decision depends on the actual responsibilities and development state of each contribution.

### C.33.4. Methodological finding

The usefulness of parallel AI development depends on identifying genuine engineering independence.

Increasing the number of simultaneous assignments can increase coordination and reconciliation work when those assignments modify interdependent structures.

The project provides qualitative evidence of this difficulty, although it does not contain a controlled comparison of sequential and parallel development productivity.

**Primary evidence:** [Repository and CI reconciliation record, a250fc3b](https://github.com/DidacLL/escorIA/commit/a250fc3b?utm_source=chatgpt.com).

---

## C.34. Case study 24 — Continuous integration as an engineering artifact

**Historical period:** December 10.

**Principal revisions:** `0f434439`, `a250fc3b`.

The continuous integration investigation is particularly valuable because it demonstrates how the infrastructure supporting AI-assisted development can itself become an unnecessary source of cost and misleading evidence.

### C.34.1. Misleading successful CI statuses

The repository audit identified that previous successful CI statuses on software pull requests could mean that the LaTeX workflow had found no academic documents requiring compilation.

Consequently, a green status did not necessarily establish that the Java application had compiled.

This exposed a distinction between the status of an automated workflow and the engineering property it actually verified.

| Observed status | Possible actual meaning |
|---|---|
| CI passed | No relevant academic source changes were detected. |
| CI passed | Academic documents compiled successfully. |
| CI passed | Java modules compiled and Maven tests passed. |
| CI passed | Some combination of the above occurred. |

Without understanding the executed checks, the status alone provided insufficient evidence.

This is another concrete instance of the verification distinctions established throughout investigations A, B and C.

### C.34.2. Unnecessary academic compilation

The audit also identified repeated academic compilation work.

Publication could rebuild every academic document even when only one had changed.

Furthermore, the historical publication run `48638867981` spent approximately 70 seconds downloading its TeX Live container before compilation.

The engineer established that CI should be treated as an implementation artifact whose operating cost must remain proportional to its usefulness.

For a project developed by one engineer with frequent AI-assisted contributions, unnecessary verification work can become a recurring development expense.

### C.34.3. Corrective implementation

Revision `0f434439` introduced selective verification.

| Change category | Intended verification |
|---|---|
| Java source or Maven configuration | Java 25 Maven tests |
| Academic source | Compilation of affected standalone documents |
| Shared academic dependencies | Conservative rebuilding of dependent documents |
| Documentation-only coordination | Lightweight applicable checks |
| Manual full verification | Explicit comprehensive execution |

The correction additionally introduced dependency reuse, pinned academic toolchain inputs, PDF caching and a single automatic publication source.

The academic publication mechanism retained complete published document sets while allowing unchanged PDFs to be reused.

### C.34.4. Avoiding duplicate verification

The academic Plan's publication push already verified its academic sources.

The corresponding pull request did not need to repeat the same compilation merely to produce another successful status.

This correction addressed redundant execution rather than reducing the intended verification coverage.

The underlying engineering principle is that a verification activity should establish a useful property that has not already been sufficiently established for the relevant revision.

### C.34.5. Preserving platform-specific verification

The revised CI guidance explicitly retained the distinction between Linux Maven verification and actual Windows application verification.

| Verification activity | Property established |
|---|---|
| Linux Maven build | Portable compilation and executed Maven tests |
| Windows application execution | Behavior in the initial target environment |
| Native-library checks | Integration with the actual native dependencies |
| Installed application journeys | Behavior of the distributed application |
| Academic compilation | Successful construction of the academic artifacts |

The automated CI correction did not attempt to replace every other verification activity.

### C.34.6. Limits of the recovered evidence

The historical record explicitly states that the available step durations are not controlled before-and-after productivity measurements.

The first full publication was necessary to seed the changed cache.

Subsequent incremental PDF reuse had not yet been observed in a publishing run at the time of that record.

Therefore, the report can establish the identified inefficiencies, the implemented corrections and the recorded execution costs.

It cannot establish a measured percentage improvement in development productivity.

### C.34.7. Methodological finding

**Continuous integration is part of the engineering system and should itself be evaluated for correctness, relevance and cost.**

A successful automated check is useful only when its verified property is understood.

Increasing the number or frequency of automated checks does not inherently increase the quality of engineering evidence.

**Primary evidence:**

[Selective CI and single-source academic publication implementation, 0f434439](https://github.com/DidacLL/escorIA/commit/0f434439?utm_source=chatgpt.com).

[Contemporary CI investigation and reporting limitations, a250fc3b](https://github.com/DidacLL/escorIA/commit/a250fc3b?utm_source=chatgpt.com).

[Historical academic publication execution, 48638867981](https://github.com/DidacLL/escorIA/actions/runs/48638867981?utm_source=chatgpt.com).

---

## C.35. Case study 25 — Preserving scientific fidelity during AI-assisted academic writing

**Historical period:** December academic reconciliation.

**Principal revisions:** `60205f9c`, `15e03ee1`, `6a220861`.

The academic work introduced another form of development risk.

AI contributors were not only implementing escorIA. They were also assisting in communicating the research and engineering work performed.

An inappropriate interpretation could therefore affect both the software and its academic representation.

### C.35.1. Academic reporting inherits engineering assumptions

The prompt-centric computational deviation examined in C.4 affected the emerging account of the research.

The original investigation concerned how different computational techniques, retained information and ordinary software mechanisms could contribute to useful personal assistance.

If the resulting report instead organized the research around generative prompting, model selection and structured responses, it would misrepresent the original investigation.

The problem was therefore not merely inaccurate terminology.

It concerned the scientific relationship between the research question, the evidence and the implemented system.

### C.35.2. Preserving the meaning of experimental results

Revision `60205f9c` recorded several earlier computational findings and their interpretation.

One particularly important example concerned SmolLM2-135M.

The historical evidence established 678 restricted-output trials without formatting failures.

That result does not establish 678 semantically correct decisions.

| Recorded observation | Unsupported interpretation |
|---|---|
| Restricted outputs conformed to their format. | Every decision was correct. |
| A model executed on ordinary hardware. | The model was suitable for every proposed contribution. |
| One model outperformed another on a fixture. | The first model is universally more capable. |
| A technical integration succeeded. | The complete application is useful. |

These distinctions must survive the transition from engineering evidence to academic prose.

A fluent explanation can otherwise strengthen a claim beyond what its source establishes.

### C.35.3. Preserving the original reporting periods

The historical academic guidance also distinguished work performed before and after the relevant assessment periods.

The December 10 CI investigation, for example, was explicitly identified as material for subsequent progress reporting and the final memòria.

It was not to be retrospectively inserted into the PAC2 reporting period.

This preserves the chronological integrity of the academic account.

The final memòria can synthesize the entire investigation, while earlier assessed documents retain their relationship to the work and knowledge available at their respective stages.

### C.35.4. Recovery of the academic source corpus

Revision `15e03ee1` restored a coherent pre-December 10 academic source corpus.

The significance of this action is that academic material, like application source code, can require recovery after inappropriate AI-generated changes.

However, restoring a previous version does not independently establish that every statement in that version is correct.

The restored material still requires substantive academic review.

### C.35.5. Methodological finding

AI-assisted academic writing requires preservation of the evidential meaning of the underlying engineering work.

The quality of the writing cannot compensate for incorrect scientific interpretation.

A technically polished document can still misrepresent the research if it conflates feasibility, computational adequacy, implementation correctness and product usefulness.

**Primary evidence:**

[Contemporary record of scientific drift and recovery evidence, 60205f9c](https://github.com/DidacLL/escorIA/commit/60205f9c?utm_source=chatgpt.com).

[Restoration of the earlier academic source corpus, 15e03ee1](https://github.com/DidacLL/escorIA/commit/15e03ee1?utm_source=chatgpt.com).

---

## C.36. Case study 26 — Academic publication provenance

The December 12 development-environment recovery also established a more explicit record of academic publication provenance.

This is a valuable engineering contribution because the project maintains evolving LaTeX sources, generated PDFs, assessed submissions and public working documents.

These artifacts do not necessarily represent identical revisions.

### C.36.1. Recovered publication history

| Date | Historical event |
|---|---|
| November 8 | PR #5 integrated academic sources into `main` at `5df450c`. |
| November 8 | Workflow `42506936348` generated a PDF archive, artifact `13627369714`. |
| December 8 | Revision `1de8afd` enabled publication from the academic and integration branches. |
| December 8 | Workflow `48124275213` published working academic PDFs, artifact `16195994891`. |
| December 10 | A subsequent academic revision was built and published. |
| December 12 | Revision `6a220861` consolidated publication provenance. |

The November 8 source comparison established identity between the relevant PAC0 and PAC1 sources and the earlier November 7 PAC1 reference.

The December 8 publication, however, already contained working revisions of PAC1, PAC2 and the memòria.

Those working revisions were not necessarily identical to earlier submitted documents.

### C.36.2. Distinguishing academic artifacts

| Artifact | Meaning |
|---|---|
| Assessed submission | Document actually delivered for assessment |
| Repository source revision | Versioned academic source |
| Generated PDF | Compilation result from particular source and toolchain inputs |
| Public working document | Currently published academic material |
| Historical publication artifact | Evidence of a previous publication event |
| Final memòria | Eventual synthesis of the complete TFG |

The distinctions are necessary because a public PDF may change as the project develops.

Its existence does not establish that it is the document previously assessed by the university.

### C.36.3. Relationship to AI-assisted development

AI contributors can modify academic sources, trigger publication and subsequently retrieve the resulting documents.

Without provenance, later contributors may mistake the latest generated PDF for the historical assessed submission.

Versioned sources and publication records provide a practical means of avoiding that confusion.

### C.36.4. Methodological finding

Academic provenance is a substantive requirement when research documentation evolves alongside software implementation.

Ordinary version control and build records can preserve the relationship between sources, generated artifacts and publication events.

They do not replace the engineer's knowledge of what was actually submitted.

**Primary evidence:** [Academic publication provenance and development-environment recovery, 6a220861](https://github.com/DidacLL/escorIA/commit/6a220861?utm_source=chatgpt.com).

---

# C.37. Consolidated development case-study inventory

Investigation C has recovered 26 case studies across the development process.

They are best understood as related engineering episodes rather than 26 independent experiments.

| Case | Investigated phenomenon |
|---|---|
| C.2 | Conceptual design blockage |
| C.3 | Correlated AI research |
| C.4 | Empirical evidence displaced by computational design |
| C.5 | Assignment boundaries becoming product boundaries |
| C.6 | Engineer authority and delegated autonomy |
| C.7 | Knowledge recovery from discarded implementations |
| C.10 | Experimental conditions becoming architectural obligations |
| C.11 | Invention of an unnecessary extension ecosystem |
| C.12 | Independent review and its revision-specific limitations |
| C.13 | Concrete execution correctness regression |
| C.14 | Direct application use revealing an incomplete owner journey |
| C.18 | Separation of application and computational development |
| C.19 | Documentation recovery without implementation fidelity |
| C.20 | Reintroduction of execution-path dependencies |
| C.21 | Incorrect ownership of computational state |
| C.22 | Persistence-mediated live computational composition |
| C.23 | Collaborative design of Java continuation |
| C.24 | Speculative implementation generalization |
| C.25 | Recurrence of computational substitution |
| C.30 | Provider-independent development |
| C.31 | Specialization of engineering responsibilities |
| C.32 | Review mechanisms introducing their own drift |
| C.33 | Parallel development and integration coordination |
| C.34 | Continuous integration correctness and cost |
| C.35 | Scientific fidelity in academic writing |
| C.36 | Academic publication provenance |

The inventory provides sufficient material to construct a substantial methodological discussion without relying exclusively on generalized claims about AI-assisted software development.

---

# C.38. Consolidated methodological findings

## Finding C1 — AI can perform substantive engineering work

The recovered investigations demonstrate AI contributions extending beyond source generation.

They include experimental design, technical research, implementation, debugging, measurement, verification, architectural discussion, integration and knowledge recovery.

The computational and engineering evidence recovered in A and B establishes the concrete substance of many of these contributions.

## Finding C2 — Engineering intent is not equivalent to retained context

Extensive project information was available during several consequential deviations.

The difficulty was not exclusively retrieving the information.

It was correctly interpreting its implications for engineering decisions.

A contributor can recover the product documentation, experimental evidence and previous implementation while still misunderstanding the relationship between them.

## Finding C3 — Development drift can accumulate across individually plausible contributions

Several major deviations emerged through successive decisions rather than one obviously inappropriate proposal.

Experimental conditions became requirements. Requirements generated mechanisms. Mechanisms generated further verification obligations.

Subsequent contributors could improve the internal consistency of the resulting design while reinforcing its underlying error.

This cumulative phenomenon is particularly relevant to multi-session AI development.

## Finding C4 — Verification cannot substitute for engineering judgment

A successful experiment, passing test, completed implementation or green CI status establishes only the property actually investigated.

The project repeatedly encountered inappropriate transitions between different forms of correctness.

The computational and engineering investigations provide concrete evidence for distinguishing them.

## Finding C5 — Multiple AI contributors do not guarantee independent reasoning

Contributors can inherit common assumptions, generated catalogues, inappropriate specifications and previous implementation decisions.

Independent sessions are not necessarily independent investigations.

The organization of their starting information and engineering questions affects the independence of their contributions.

## Finding C6 — Effective delegation requires both autonomy and bounded authority

The engineer does not need to prescribe every implementation decision.

AI contributors can independently realize authorized engineering objectives.

However, autonomy in realizing an objective does not authorize replacing the objective or redefining consequential product decisions.

This distinction is essential to preserving the engineer's role without eliminating the practical benefits of delegation.

## Finding C7 — Simplicity requires discriminating engineering judgment

The project encountered unnecessary frameworks, speculative fallbacks, redundant information paths and unjustified obligations.

It also required sophisticated computational methods, compiler mechanisms, concurrency handling and native integration.

The appropriate distinction is not between simple and sophisticated code.

It is between justified and unjustified complexity.

## Finding C8 — Discarded implementations can produce valuable knowledge

The historical development process generated valid technical evidence alongside inappropriate implementations.

Preserving the evidence without inheriting the rejected architecture allowed subsequent development to benefit from previous work.

This is especially important in an exploratory TFG where unsuccessful approaches can constitute meaningful engineering findings.

## Finding C9 — Development infrastructure must remain proportional

The organization of contributors, repository instructions, review responsibilities and continuous integration all required engineering evaluation.

These mechanisms exist to support development.

They should not introduce unnecessary obligations that consume resources or obstruct the actual engineering work.

## Finding C10 — Academic fidelity is part of engineering continuity

The scientific meaning of experimental results must survive their transition into specifications, implementations and academic reporting.

The project encountered problems at each of these transitions.

Preserving source provenance, reporting periods and evidential limitations is therefore part of maintaining the integrity of the TFG.

---

# C.39. A qualitative model of the development process

The recovered evidence suggests representing escorIA's development through two complementary processes.

### C.39.1. Productive engineering progression

```text
Engineer establishes purpose and objective
                    │
                    ▼
      AI-assisted technical investigation
                    │
                    ▼
       Evidence and considered alternatives
                    │
                    ▼
          Accepted engineering decision
                    │
                    ▼
        Implementation and verification
                    │
                    ▼
       Integration and actual product use
                    │
                    ▼
           Further engineering knowledge
```

The productive cases demonstrate that AI contributors can participate substantively throughout this process.

### C.39.2. Development drift progression

```text
Provisional assumption or interpretation
                    │
                    ▼
      Incorporated into generated material
                    │
                    ▼
     Inherited by subsequent contributors
                    │
                    ▼
       Implemented and locally verified
                    │
                    ▼
       Increasing apparent legitimacy
                    │
                    ▼
      Divergence from intended behavior
                    │
                    ▼
       Engineer detects the discrepancy
                    │
                    ▼
        Correction or implementation rejection
```

This second progression is a qualitative synthesis of the recovered incidents.

It is not a universal model of AI behavior or a statistically validated causal model.

Its value is that it captures a recurring relationship between several concrete development episodes.

---

# C.40. The actual costs and benefits of AI collaboration

The accumulated evidence supports a balanced account of the development experience.

| Demonstrated contributions | Observed difficulties |
|---|---|
| Extensive technical investigation | Repeated conceptual misunderstandings |
| Executable feasibility proofs | Speculative architectural obligations |
| Computational experimentation | Inappropriate computational substitutions |
| Rapid implementation increments | Repeated implementation corrections |
| Independent review | Incorrect or insufficiently grounded review interpretations |
| Technical creativity | Unnecessary generalization |
| Repository-based continuity | Inheritance of rejected assumptions |
| Academic organization | Scientific and chronological misrepresentation |
| Parallel engineering activity | Integration and coordination friction |

Both sides are necessary to accurately represent the project.

The evidence does not justify claiming that AI assistance produced a particular net productivity improvement.

Nor does it justify concluding that the observed failures negate the substantial technical work accomplished.

No controlled comparison against an equivalent unaided development process was conducted.

The defensible conclusion is that AI collaboration materially expanded the forms of engineering work undertaken by one engineer while introducing distinctive problems of interpretation, continuity, authority and verification.

---

# C.41. Relevance to the Software Engineering TFG

The AI-assisted development experience is not merely an incidental description of the tools used to implement escorIA.

It provides a substantial secondary engineering investigation.

The project has explored how a single engineer can conduct research, design, implementation, verification and integration through collaboration with multiple AI services while retaining responsibility for the resulting software.

The experience exposes several important software engineering questions:

- How can engineering knowledge remain coherent across independent contributors?
- How can accepted decisions be distinguished from generated proposals?
- How can experimental findings retain their meaning during implementation?
- How can independent verification avoid reinforcing incorrect premises?
- How can contributors exercise technical creativity without redefining the product?
- How can useful knowledge be recovered after rejecting an implementation?
- How can development infrastructure remain proportionate to a single-engineer project?

These questions emerged from actual development work.

They do not require presenting escorIA as a formal experiment in AI productivity or as a proposed universal AI development methodology.

The report can instead present them as a grounded qualitative investigation supported by concrete historical case studies.

---

# C.42. Relationship between investigations A, B and C

The three completed investigations now establish complementary dimensions of the TFG.

| Investigation | Principal subject | Recovered contribution |
|---|---|---|
| A — Computational research | Properties and exploitation of computational techniques | Experimental findings, limitations and computational opportunities |
| B — Engineering research | Technical realization of the application | Feasibility proofs, integration knowledge, measurements and engineering corrections |
| C — Development methodology | Realization of the project through engineer–AI collaboration | Concrete case studies, productive practices, recurring failures and methodological findings |

Their relationship is particularly important.

Investigation A explains why certain computational approaches are worth exploring.

Investigation B explains how the technological mechanisms supporting those approaches can be engineered.

Investigation C explains how the project actually progressed through research, design, implementation, verification, failure and correction.

Together, they provide a much richer account than a conventional description of the final application alone.

---

## Closure of investigation C

**Investigation C is complete for the purposes of preparing the TFG report.**

We have recovered 26 qualitative development case studies, ten consolidated methodological findings and a substantial historical account of both productive and unsuccessful AI contributions.

The accumulated material now comprises:

| Completed body of research | Status |
|---|---|
| Chronological engineering diary | Recovered |
| A — Computational research | Complete |
| B — Concrete engineering investigations | Complete |
| C — AI-assisted development case studies | Complete |
| D — Original research and product rationale | Pending |
| E — Quantitative evidence consolidation | Pending |


---

# D — Original research, computational philosophy and product rationale

The previous investigations recovered the computational evidence, technical engineering work and experience of developing escorIA through AI collaboration.

Investigation D addresses the intellectual foundation connecting those contributions.

Its purpose is to recover what escorIA is investigating, why the product is conceived as it is, and how its architectural decisions relate to its original motivation.

This distinction is particularly important after the extensive development history we have examined. The final implementation alone cannot adequately communicate the research that motivated it.

## D.1. The original motivation: redistributing computational responsibility

One of the most significant statements recovered from the repository is contained in the December restoration of the project's original engineering compass:

> Its research investigates how much capacity can be displaced from the model to the software.

This captures a substantially different research direction from attempting to make a smaller language model behave like a larger one.

The investigation concerns the distribution of computational responsibility throughout an application.

In many contemporary AI applications, a general-purpose model receives a problem description and is expected to perform several responsibilities simultaneously:

- Interpret the problem.
- Identify relevant information.
- Determine which information is missing.
- Establish possible solutions.
- Select an appropriate solution.
- Produce a usable result.

escorIA investigates how much of this work can instead be accomplished through software engineering, available information and more specific computational techniques.

The model, where one is useful, can contribute to a substantially narrower problem.

### D.1.1. Changing the computational problem

Consider the difference between asking a computational model to identify an appropriate application to open and supplying it with a small collection of actual installed applications among which it must distinguish.

The second problem can exploit information and computational work already available through ordinary software.

| Responsibility | Possible computational contribution |
|---|---|
| Discover installed applications | Operating-system facilities |
| Recover known application names | Retained information |
| Identify plausible candidates | Lexical or semantic comparison |
| Distinguish among candidates | Selection technique |
| Execute the selected action | Ordinary software |
| Retain a useful association | Editable persistent information |

A model need not reproduce the capabilities of the operating system, remember the installed applications or generate an executable action.

It may contribute only to resolving a remaining ambiguity.

The example is illustrative, not evidence that this particular assistance journey has been completed.

Its importance is that software changes the problem presented to the computational resource.

### D.1.2. The research is not primarily model compression

Several research directions can address limited computational resources.

| Research direction | Principal concern |
|---|---|
| Quantization | Reduce the representation cost of a model |
| Distillation | Transfer selected capabilities into a smaller model |
| Hardware acceleration | Improve execution through available computational hardware |
| Model optimization | Improve the execution characteristics of inference |
| escorIA's principal investigation | Redistribute computational responsibility through software, information and composition |

These directions can complement one another.

escorIA can benefit from quantized models and optimized inference engines without making their development its primary research contribution.

The distinctive question is what useful functionality can emerge from organizing the available resources differently.

**Primary evidence:** [Restoration of the original engineering compass, b9701fa4](https://github.com/DidacLL/escorIA/commit/b9701fa4?utm_source=chatgpt.com).

---

## D.2. Owner sovereignty as a product motivation

The original motivation is not exclusively computational efficiency.

escorIA also responds to the increasing dependence of personal computing on externally controlled AI infrastructure.

The restored project compass explicitly identifies the delegation of personal information, engineering decisions and user sovereignty to corporate AI infrastructure as a concern motivating the project.

### D.2.1. The relationship between computation and ownership

A personal assistant potentially participates in a particularly broad range of computer activities.

It can encounter:

| Resource | Potential contribution to assistance |
|---|---|
| Personal files | Information retrieval and organization |
| Installed applications | Execution of useful functionality |
| Documents | Extraction, recognition and comparison |
| Personal preferences | Adaptation of subsequent behavior |
| Historical activity | Context for established work |
| Computational resources | Execution of algorithms and models |
| Owner-authored code | New and personalized functionality |

The product conception places these resources within the owner's computing environment.

The owner determines how they are organized and used.

### D.2.2. Local-first is more than local inference

A locally executed language model does not, by itself, establish the product properties escorIA investigates.

A local chatbot can still organize all functionality around a model's context, capabilities and generated instructions.

escorIA's conception is broader.

| Dimension | Intended relationship |
|---|---|
| Application | Installed personal software |
| Information | Ordinary owner-accessible information |
| Computation | Available resources selected according to usefulness |
| Functionality | Software that can operate independently of a particular model |
| Configuration | Owner-editable parameters and preferences |
| Extension | Ordinary software development and owner-authored Routines |
| Inspection | Access to actual execution information |

The important property is that the application and its useful functionality do not fundamentally depend on the availability of a general-purpose language model.

### D.2.3. Personal software rather than an externally governed service

The project also rejects imposing an additional application-defined authority over the owner.

This does not establish that computer security is unnecessary.

It establishes that escorIA is conceived as personal software operating within the owner's existing computing environment and operating-system permissions, rather than as an institutional platform enforcing its own policies on the user.

This product decision has architectural consequences.

It removes the presumed need for several mechanisms commonly associated with hosted or multi-user AI systems.

The relevant engineering concerns instead arise from the actual behavior of the personal application.

**Primary evidence:** [Owner sovereignty and personal software principles, b9701fa4](https://github.com/DidacLL/escorIA/commit/b9701fa4?utm_source=chatgpt.com).

---

## D.3. Useful assistance without general intelligence

The recovered product definition contains another particularly important statement:

> Small contributions have value in themselves. Useful assistance does not require general intelligence.

This principle connects the computational research with the intended everyday experience of escorIA.

### D.3.1. The value of a partial computational contribution

A useful computational result does not necessarily require resolving an entire activity.

It may instead reduce the effort associated with one part of that activity.

| Computational contribution | Potential practical value |
|---|---|
| Identifying a likely spelling anomaly | Direct attention toward a possible error |
| Ranking documents by relevance | Reduce the material requiring examination |
| Extracting a date from a document | Avoid manual search |
| Recognizing words in an image | Make visual information computationally accessible |
| Detecting differences between versions | Identify changed information |
| Estimating a numerical baseline | Establish a useful comparison |
| Selecting among known alternatives | Resolve a small decision |
| Recovering a previously accepted association | Avoid repeating an earlier interpretation |

None of these contributions requires the computational implementation to understand the owner's entire activity.

Their usefulness depends on the surrounding application and the circumstances in which they are used.

### D.3.2. Imperfection does not necessarily eliminate usefulness

The computational experiments recovered in investigation A demonstrate that many techniques provide imperfect results.

Semantic similarity can rank an inappropriate passage highly. A small language model can select an incorrect alternative. Speech recognition can omit or substitute words.

However, the practical significance of an error depends on the contribution being made.

A ranked collection of potentially relevant documents can remain useful despite an imperfect ordering.

A suggested filename can be useful without being uniquely correct.

A detected linguistic anomaly can direct attention toward a passage without claiming that the passage is certainly erroneous.

This creates a different engineering problem from attempting to guarantee universally correct generated answers.

The application must exploit computational contributions according to their actual properties.

### D.3.3. Computational correctness and execution correctness

The restored product definition explicitly distinguishes an incorrect computational result from an execution failure.

This is a significant conceptual decision.

| Situation | Interpretation |
|---|---|
| A classifier returns an incorrect category | Computational result |
| A recognizer substitutes a word | Computational result |
| A similarity technique ranks an irrelevant item first | Computational result |
| A required model cannot be loaded | Execution failure |
| A file cannot be accessed | Execution failure |
| A computation throws an exception | Execution failure |

An imperfect result can be inspected, compared, combined with other information or handled by the calling functionality.

Treating every incorrect answer as an execution failure would impose an inappropriate interpretation on many probabilistic and approximate computational techniques.

The distinction also allows the application to remain independent of the particular criteria by which each computational result is evaluated.

**Primary evidence:** [Recovered product definition and computational conception, 9caf6fc8](https://github.com/DidacLL/escorIA/commit/9caf6fc8?utm_source=chatgpt.com).

---

## D.4. AI is not synonymous with language models

A central motivation of escorIA is exploring computational possibilities beyond the dominant association between artificial intelligence and general-purpose generative models.

The project does not reject language models.

It rejects their presumed position as the organizing mechanism of the application.

### D.4.1. Computational heterogeneity

The investigations recovered in A demonstrate the relevance of substantially different computational techniques.

| Technique | Characteristic contribution |
|---|---|
| Conventional algorithms | Explicit transformations and decisions |
| Statistical methods | Estimation, classification and learned relationships |
| Graph algorithms | Relationships, matching and allocation |
| Lexical techniques | Structural and textual correspondence |
| Embedding models | Approximate semantic relationships |
| Specialized recognition models | Acquisition of information from particular modalities |
| Natural language inference | Assessment of linguistic relationships |
| Extractive models | Identification of relevant source spans |
| Generative models | Construction, reformulation or selection where suitable |

The techniques differ not only in their accuracy and resource consumption but also in the nature of the results they produce.

For example, a similarity score, an extracted source span and a generated explanation are different computational contributions.

They should not be treated as interchangeable merely because they can participate in the same broader activity.

### D.4.2. Different uses of the same model

The project also investigates whether a computational resource can be exploited through different methods.

The direct probability comparison experiments recovered in A provide an example.

A language model can be used to generate a permitted response, or its token probabilities can be examined to compare alternatives.

The underlying model may be identical while the computational method differs.

This establishes an important distinction:

| Concept | Meaning |
|---|---|
| Model | Available computational resource |
| Method | Way in which the resource is exploited |
| Implementation | Software realizing the method |
| Contribution | Functionality provided to the caller |

The model alone does not determine the contribution.

### D.4.3. Hardware as an available resource

The original product conception explicitly considers CPU, GPU and combined computation.

The target is not a particular inference accelerator or hardware configuration.

It is useful functionality on ordinary personal computers, including machines without dedicated GPUs.

This makes computational heterogeneity particularly relevant.

Different techniques have different memory, initialization, latency and throughput characteristics.

A computation that is inexpensive on a CPU may be preferable to loading a larger neural resource. Another computation may justify substantial preparation because its results can be reused repeatedly.

The local feasibility and resource investigations recovered in A and B provide concrete evidence for these considerations.

**Primary evidence:**

[Computational diversity and exploitation of available hardware, b9701fa4](https://github.com/DidacLL/escorIA/commit/b9701fa4?utm_source=chatgpt.com).

[Computational conception of the product, 9caf6fc8](https://github.com/DidacLL/escorIA/commit/9caf6fc8?utm_source=chatgpt.com).

---

## D.5. Retained information as a computational resource

Another fundamental aspect of escorIA is the role of information accumulated through ordinary use.

The project does not conceive memory primarily as an extension of a language model's context.

Information has independent existence and practical value.

### D.5.1. Information persists independently of computation

The recovered product definition establishes that information belongs to the owner and persists independently of models and their context capacity.

This permits several forms of information to participate directly in subsequent functionality.

| Retained information | Possible subsequent contribution |
|---|---|
| Known aliases | Resolve references without repeating interpretation |
| Previously extracted values | Supply established facts |
| Owner corrections | Improve subsequent correspondence |
| File descriptions | Support retrieval and organization |
| Prepared representations | Avoid repeating expensive preparation |
| Fitted statistical information | Support subsequent classification |
| Accepted preferences | Influence ordinary decisions |
| Historical results | Enable comparison and experimentation |

These forms of information do not need to be represented uniformly.

An editable text file, a Java record, a statistical representation and a prepared embedding can each be appropriate to different computational needs.

### D.5.2. Obtaining information versus storing information

The product definition identifies a particularly interesting distinction: the difficult computational problem is often obtaining the relevant information, rather than storing it.

For example, retaining an association between two expressions is straightforward.

Determining that the expressions refer to the same personal collection may require interpretation, context or owner input.

Once the association is established, subsequent use need not repeat the original computational problem.

```text
Initial ambiguity
       │
       ▼
Computational or owner-assisted resolution
       │
       ▼
Retained association
       │
       ▼
Subsequent direct retrieval
```

This is a different mechanism from repeatedly supplying historical interactions to a general-purpose model.

The result of previous computational work becomes ordinary reusable information.

### D.5.3. Owner contributions and computational contributions

Information can be supplied manually or obtained through computation.

Both can participate in subsequent functionality where their representations and meanings are compatible.

This permits useful combinations of human knowledge and computational work.

The owner might correct an association, edit a retained description or establish a preferred value directly.

The application does not necessarily require another computational process to interpret that contribution before it becomes useful.

### D.5.4. Adaptation without model training

The original product exploration considered adaptation through accumulated experience.

This can be realized through several ordinary computational mechanisms:

| Experience | Possible adaptation |
|---|---|
| Accepted association | Subsequent lookup |
| Corrected classification | Updated examples or statistics |
| Preferred implementation | Changed selection preference |
| Repeated activity | Established Routine |
| Previously acquired information | Direct reuse |
| Owner-edited configuration | Changed subsequent behavior |

Such adaptation does not inherently require updating neural model weights.

The research question concerns how accumulated information changes the usefulness of subsequent computation.

**Primary evidence:** [Information, experience and owner-editable retained knowledge, 9caf6fc8](https://github.com/DidacLL/escorIA/commit/9caf6fc8?utm_source=chatgpt.com).

---

## D.6. Temporal distribution of computation

The original product conception also considers when computational work occurs.

A substantial amount of useful assistance does not need to be computed entirely during the owner's immediate interaction.

### D.6.1. The conventional interaction-bound approach

A request-driven assistant commonly performs its work after receiving the owner's request.

```text
Owner request
     │
     ▼
Acquire information
     │
     ▼
Interpret and compute
     │
     ▼
Return result
```

The owner waits while the required information is acquired and processed.

For computationally constrained hardware, this can make otherwise feasible techniques inconvenient.

### D.6.2. Preparation independently of immediate interaction

The escorIA product conception permits work to occur before the information is immediately required.

```text
Earlier activity
     │
     ▼
Acquire and prepare information
     │
     ▼
Retain useful results
     │
     ▼
Later owner interaction
     │
     ▼
Retrieve, compare or complete computation
```

This changes the relationship between total computational cost and perceived responsiveness.

It does not necessarily reduce the total amount of computation.

It can reduce repeated computation or move expensive work away from the immediate interaction.

### D.6.3. Evidence from computational investigation A

The embedding preparation experiments provide a concrete example.

Preparing representations required model execution.

Once those representations existed, subsequent comparisons could operate on the prepared values without repeating the original inference.

This does not establish that every computation benefits from preparation.

It establishes that some computational techniques naturally separate expensive information production from inexpensive subsequent use.

### D.6.4. Product implications

The resident nature of escorIA is relevant to this computational conception.

The application can perform established activities independently of a currently open interaction surface.

The broader product direction also considers activities initiated through time, events or observations.

Those possibilities should remain distinct from the functionality actually completed in Stage 1.

Their research significance is that computation need not be organized exclusively around synchronous conversational interaction.

**Primary evidence:**

[Product conception of autonomous activities and retained information, 9caf6fc8](https://github.com/DidacLL/escorIA/commit/9caf6fc8?utm_source=chatgpt.com).

[Historical exploration of preparation and managed information, d5232893](https://github.com/DidacLL/escorIA/commit/d5232893?utm_source=chatgpt.com).

---

## D.7. Composition as the principal mechanism for extending computational usefulness

The previous principles converge in the concept of computational composition.

A limited computational technique can become substantially more useful when combined with other functionality.

### D.7.1. Composition is not merely chaining model calls

The application can combine information acquisition, conventional algorithms, specialized models, retained values and ordinary computer actions.

For example, a hypothetical document organization Routine might involve:

| Contribution | Possible mechanism |
|---|---|
| Discover available documents | Filesystem access |
| Obtain document content | Document parser |
| Recognize image-based content | OCR |
| Identify relevant information | Extractive computation |
| Compare with existing descriptions | Lexical or semantic comparison |
| Determine an appropriate association | Selection or classification |
| Organize the files | Ordinary filesystem operations |
| Retain the resulting associations | Editable information |

The example does not require a general-purpose model to control the entire process.

Each contribution can operate on the information relevant to its own problem.

### D.7.2. Composition can change computational difficulty

Earlier contributions can establish constraints, alternatives and information that simplify subsequent computations.

For example:

- Discovering actual alternatives can replace open-ended generation with selection.
- Extracting a relevant passage can reduce the information requiring further interpretation.
- Recovering a known association can eliminate an inference entirely.
- Establishing exact numerical relationships can remove ambiguity before a linguistic judgment.

This is more than combining independently useful functions.

The composition can transform the computational problem presented to each subsequent implementation.

### D.7.3. Composition through an existing programming language

The accepted architecture uses ordinary Java for composition.

Routines can use variables, method calls, conditions, iteration, libraries and other Operations.

The project does not require the invention of a separate workflow language to express computational relationships already supported by Java.

This is an important connection between the research conception and the engineering approach.

The computational investigation benefits from expressive composition without requiring the engineer to first develop another general-purpose programming environment.

**Primary evidence:** [Operations, Routines and ordinary Java composition, 83544ef6](https://github.com/DidacLL/escorIA/commit/83544ef6?utm_source=chatgpt.com).

---

## D.8. The assistant as a unit from the owner's perspective

The recovered product definition establishes a distinction between the owner's experience and the application's internal computational organization.

escorIA is presented as one assistant.

Internally, its behavior emerges from different software components, computational techniques, established Routines and accumulated information.

### D.8.1. Unity of experience does not require centralized intelligence

The owner need not understand which computational technique is responsible for a particular contribution.

A functionality may use an algorithm, statistical method, specialized model or ordinary lookup.

The owner interacts with the resulting application behavior.

This distinction allows computational heterogeneity without requiring the owner to manually coordinate every underlying resource.

### D.8.2. Interaction is not necessarily conversation

The product conception includes several possible ways of accessing functionality.

| Interaction form | Potential purpose |
|---|---|
| Direct control | Execute an established functionality |
| Shortcut | Quickly invoke a recurring activity |
| Contextual menu | Apply functionality to selected material |
| Voice | Express a request or supply information |
| Text | Provide input or request assistance |
| Notification | Receive relevant information |
| Choice | Resolve an ambiguity |
| Question | Supply genuinely missing information |

Conversation is one possible interaction mechanism.

It is not the organizing principle of escorIA.

### D.8.3. Assistance can produce different kinds of outcomes

An assistant need not always produce a linguistic response.

Its useful contribution may be an action, retrieved value, organized collection, suggestion, observation or notification.

The application can therefore provide assistance even when no language generation is involved.

This is a direct consequence of conceiving the product around functionality rather than conversation.

**Primary evidence:** [Recovered definition of everyday assistance and the assistant as a unit, 9caf6fc8](https://github.com/DidacLL/escorIA/commit/9caf6fc8?utm_source=chatgpt.com).

---

## D.9. Experimentation as a product dimension

escorIA is not conceived exclusively as a finished utility providing a predefined collection of assistance features.

It is also an experimental application.

The owner can directly explore computational techniques, compose functionality and examine the resulting behavior.

### D.9.1. Experimentation has independent value

The recovered product map explicitly recognizes experimentation as a recreational use of escorIA.

An investigation does not need to become a permanent everyday functionality to justify its existence.

This permits the application to serve several complementary purposes.

| Purpose | Contribution |
|---|---|
| Everyday assistance | Perform useful established functionality |
| Computational experimentation | Explore techniques and their properties |
| Personal customization | Establish behavior appropriate to the owner |
| Software extension | Develop additional functionality |
| Learning | Understand computational behavior through direct interaction |
| Recreation | Explore interesting computational possibilities |

This aspect is important for representing the actual project motivation.

escorIA is not an attempt to compete directly with commercial personal assistants through feature completeness.

Its experimental nature is part of the product itself.

### D.9.2. Inspectability supports experimentation

The ability to examine actual computational inputs, outputs, execution times and failures allows the owner to investigate behavior rather than merely consume results.

This also makes comparisons between alternative implementations meaningful.

The owner can explore:

- Different computational techniques applied to the same problem.
- Different configurations of an implementation.
- Prepared versus freshly acquired information.
- The effect of one contribution within a larger composition.
- The practical consequences of approximate results.

These are product objectives. They should not be confused with a claim that every corresponding comparison facility has already been completed.

### D.9.3. Relationship to the TFG

The experimental nature of the application connects the software artifact with the research process.

The application is intended both to exploit computational findings and to provide an environment for further investigation.

This creates continuity between the original research and subsequent development beyond the academic delivery.

**Primary evidence:** [Product map, Playground and experimental use, d5232893](https://github.com/DidacLL/escorIA/commit/d5232893?utm_source=chatgpt.com).

---

## D.10. Separating product definition from prospective uses

The December 12 product recovery made an important distinction between what escorIA is and what might be created using it.

Earlier product material contained numerous illustrative assistance situations.

Revision `d5232893` separated those examples into a dedicated prospective-use document and established a product map describing the application itself.

### D.10.1. Why the distinction matters

Consider several historical examples.

| Prospective use | Underlying computational idea |
|---|---|
| Personal glossary | Retained definitions and contextual retrieval |
| Managed folders | Prepared information and incremental updates |
| Form completion | Correspondence between fields and known values |
| Information collection | Acquisition and organization of facts |
| Approximate reminders | Interpretation of imprecise descriptions |
| Learned list associations | Reuse of accepted relationships |
| File organization | Classification and assignment |
| Application access | Discovery, narrowing and selection |

These examples are useful for understanding the motivation behind the project.

They reveal computational problems worth investigating.

However, they do not establish that each example must become a built-in feature, nor that its proposed realization is computationally adequate.

### D.10.2. Preserving exploratory breadth

The separation allows the project to retain its original imaginative breadth without prematurely committing to every possible use.

The application can provide mechanisms through which such functionality may be explored.

The computational research can investigate relevant techniques.

Actual delivery can remain bounded according to the TFG's development objectives.

### D.10.3. Relevance to the academic report

The eventual report should distinguish four dimensions.

| Dimension | Meaning |
|---|---|
| Motivation | Why the product and research are interesting |
| Product conception | What kind of application escorIA is |
| Research possibilities | What computational contributions are worth exploring |
| Delivered functionality | What has actually been implemented and verified |

This prevents speculative examples from inflating the reported achievements.

It also prevents the report from reducing the original project vision to the functionality completed by a particular date.

**Primary evidence:** [Separation of the actual product map from speculative uses, d5232893](https://github.com/DidacLL/escorIA/commit/d5232893?utm_source=chatgpt.com).

---

# D.11. Preliminary synthesis of the original research direction

The first increment of investigation D has recovered ten connected dimensions.

| Dimension | Central idea |
|---|---|
| Computational responsibility | Transfer suitable work from models to software. |
| Owner sovereignty | Keep the application, information and resources under owner control. |
| Partial usefulness | Obtain value without requiring general intelligence. |
| Computational heterogeneity | Exploit different techniques according to their properties. |
| Retained information | Reuse knowledge and previous computational work. |
| Temporal distribution | Separate preparation from immediate interaction where useful. |
| Composition | Combine contributions and transform computational problems. |
| Unified assistance | Present useful behavior without exposing unnecessary computational complexity. |
| Experimentation | Make computational exploration a valuable use of the application. |
| Product extensibility | Enable prospective functionality without prematurely defining it. |

These dimensions are not independent product features.

They form a coherent computational conception.

The central relationship can be expressed as follows:

```text
Available information
         +
Domain knowledge
         +
Ordinary software
         +
Specific computational techniques
         +
Previous computational work
         │
         ▼
Computational composition
         │
         ▼
Useful personal assistance
```

The research investigates how far this relationship can compensate for limited individual computational resources.

---

## D.12. A provisional formulation of the research question

Based on the recovered material, a defensible formulation for subsequent academic synthesis would be:

**To what extent can software engineering, computational composition and the acquisition and reuse of information enable useful personal assistance on ordinary personal computers, without depending on the capabilities of a general-purpose language model?**

This is my synthesis of the recovered project motivation, not a replacement for the original research question established in PAC0.

It connects the three completed investigations:

| Investigation | Contribution to the research question |
|---|---|
| A — Computational research | Establishes properties and limitations of available computational techniques. |
| B — Engineering research | Establishes technological mechanisms through which those techniques can be exploited. |
| C — Development methodology | Documents the actual engineering process required to realize the experimental application. |
| D — Product and research rationale | Establishes why those contributions belong to the same investigation. |

The significance of escorIA is therefore not adequately represented by counting its Operations, measuring the speed of a particular model or describing its Dashboard.

Those are parts of a broader investigation into the relationship between software engineering and computational capability.

---

# D — Original research, computational philosophy and product rationale (continued)

This increment returns to the earlier primary sources rather than relying on the December architectural recovery.

I retrieved three historical artifacts from GitHub:

| Historical source | Relevance |
|---|---|
| PAC0 — Original TFG proposal | Initial research motivation and academic framing |
| PAC1 — Research and development plan | Early experimental findings, research objectives and proposed methodology |
| Original Catalan product definition | Evolution of the product conception beyond the initial proof of concept |

These sources establish that many of the principles recovered in December were already present much earlier. They also reveal how the project evolved beyond some of its initial assumptions and proposed implementation commitments.

## D.13. The original academic identity of the project

The original PAC0 title was:

> Aplicacions AI-native amb inferència local i sobirania de l'usuari: Una prova de concepte en maquinari d'ús general.

Three principal concerns are already visible in this title.

| Concern | Research dimension |
|---|---|
| AI-native applications | The relationship between artificial intelligence and software architecture |
| Local inference | Computational feasibility on owner-controlled hardware |
| User sovereignty | Control over information, execution and technological dependencies |

The original proposal did not define the TFG simply as the implementation of a personal assistant.

The personal application provides a concrete environment in which these broader engineering questions can be investigated.

This distinction is important for the final memòria. The academic contribution includes the investigation that motivated the software, the discoveries made during its development and the resulting application.

**Primary evidence:** [Historical PAC0 source](https://github.com/DidacLL/escorIA/blob/319cbbb38cdc46bc74c32245ab9a22d0a8e529b0/documentation/tex/PAC0/DidacLlorens_TFG_PAC0.tex?utm_source=chatgpt.com).

---

## D.14. AAAAT and MADRE as intellectual antecedents

PAC1 explicitly identifies two earlier projects as antecedents of the investigation.

These projects should not be presented as abandoned versions of escorIA without independent value. They contributed different engineering questions and experiences to its conception.

### D.14.1. AAAAT — Introducing AI into conventional software

The historical PAC1 describes AAAAT as demonstrating that an application can retain its information and operations independently of an AI service.

However, introducing semantic assistance into an existing conventional application exposed difficulties.

These included reconstructing the context required for assistance and coordinating semantic contributions with the application's established behavior.

The underlying question was not merely how to connect an application to an inference API.

It concerned how computational assistance could become part of the application without transferring ownership of the application's information and functionality to the model.

### D.14.2. MADRE — Distributing computational responsibilities

MADRE contributed a broader architectural hypothesis.

Its investigation considered distributing responsibilities among computational models, tools, persistence and work performed at different moments.

PAC1 explicitly recognized that implementing the complete experimental MADRE architecture exceeded the scope of the TFG.

Nevertheless, its intellectual contribution remained relevant.

The research retained the possibility of obtaining more useful behavior through the organization of computational work rather than depending exclusively on the capacity of an individual model.

### D.14.3. escorIA — Materializing the investigation as personal software

escorIA subsequently established a more concrete product conception.

| Project | Principal contribution to the research |
|---|---|
| AAAAT | Experience integrating AI assistance into software that retains its own information and operations |
| MADRE | Exploration of distributed computational responsibility, persistence and deferred work |
| escorIA | An extensible personal application in which computational contributions can be developed, composed, used and investigated |

This progression is an intellectual relationship, not a claim that the three projects share an identical architecture.

The current escorIA architecture should be explained according to its own requirements and accepted decisions.

**Primary evidence:** [PAC1 — Historical antecedents and design methodology](https://github.com/DidacLL/escorIA/blob/319cbbb38cdc46bc74c32245ab9a22d0a8e529b0/documentation/tex/PAC1/DidacLlorens_TFG_PAC1.tex?utm_source=chatgpt.com).

---

## D.15. Delayed Reasoning Effort as an early computational hypothesis

One particularly valuable element recovered from PAC1 is its explicit explanation of DRE — *Delayed Reasoning Effort*.

The historical source describes DRE as distributing work between deterministic computation and specialized inference, supported by persistence and the possibility of postponing or resuming parts of the work.

Crucially, temporal delay was a property of that organization, not its complete definition.

### D.15.1. The underlying computational hypothesis

DRE explored whether useful behavior could emerge through distributing computational effort across several dimensions.

| Dimension | Possibility |
|---|---|
| Computational responsibility | Different techniques perform different parts of the work. |
| Information | Previous results remain available to subsequent computation. |
| Time | Work can occur before, during or after an immediate interaction. |
| Resources | Computation can exploit available hardware according to its characteristics. |
| Composition | Individual contributions can participate in more complex functionality. |

The temporal dimension is particularly relevant to resource-constrained computers.

However, postponing inference alone does not make an application computationally more capable.

The potential benefit comes from what is computed, how it is decomposed and how the resulting information is subsequently exploited.

### D.15.2. Distinguishing several possible benefits

The early research already established reasons to distinguish different improvements.

| Improvement | Meaning |
|---|---|
| Reduced immediate waiting | Work is performed before the owner requires its result. |
| Reduced repeated computation | Previously obtained information can be reused. |
| Improved computational adequacy | The problem is decomposed into more suitable contributions. |
| Improved resource utilization | Work can exploit available resources at appropriate moments. |
| Improved continuity | Useful information survives the end of an interaction or session. |

These benefits are not interchangeable.

An implementation can improve perceived responsiveness without reducing total computation. Another can improve computational adequacy while increasing the total number of operations.

### D.15.3. Relationship to escorIA

Several elements of this hypothesis remain visible in escorIA:

- Resident execution independent of the visible interface.
- Reusable computational functionality.
- Ordinary retained information.
- Composition through Java.
- Preparation and subsequent reuse of computational results.
- Independent execution of established activities.

The original DRE terminology is valuable for explaining the intellectual history.

It does not establish a requirement to recover MADRE's former scheduler, inference architecture or other historical mechanisms.

**Primary evidence:** [PAC1 — Definition of Delayed Reasoning Effort](https://github.com/DidacLL/escorIA/blob/319cbbb38cdc46bc74c32245ab9a22d0a8e529b0/documentation/tex/PAC1/DidacLlorens_TFG_PAC1.tex?utm_source=chatgpt.com).

---

## D.16. The original research objectives and their evolution

PAC1 established eight specific objectives.

Recovering them is useful because they provide a historical reference against which the subsequent work can be interpreted.

They should not be silently rewritten to correspond to the final implementation.

| Original PAC1 objective | Relationship to subsequent research |
|---|---|
| Continuity without permanent LLM conversation | Resident application, retained information and execution inspection |
| Separation of semantic understanding from software execution | Computational contributions combined with ordinary software |
| Composition of small local models and conventional operations | Broader investigation of heterogeneous computational techniques |
| Deferred reasoning and interrupted-work recovery | Independent execution, preparation, persistence and Routine continuation investigations |
| Effective sovereignty over information and work | Owner-controlled application, configuration and information |
| Characterization of modest local inference | Computational experiments recovered in A |
| Identification of the proposal's limitations | Negative results, semantic errors and computational trade-offs |
| Analysis of technological dependency | Local-first product rationale and owner sovereignty |

The original objectives contain both enduring research questions and more specific proposed realizations.

Their distinction matters.

For example, continuity without a permanent conversation remains a fundamental objective. The particular mechanism initially proposed for preserving pending work can evolve as the engineering investigation progresses.

Similarly, the investigation of small language models remains valuable even though the broader product conception no longer assumes that language models are its principal computational resources.

### D.16.1. Research continuity does not require implementation continuity

The development history contains substantial changes in architecture, implementation and delivery sequencing.

Those changes do not necessarily imply that the original research question was abandoned.

The relevant relationship is:

```text
Original research question
           │
           ▼
Investigation and experimentation
           │
           ▼
New engineering knowledge
           │
           ▼
Revised technical realization
```

The academic report should explain this progression rather than presenting the initial technical proposal as though it had been implemented unchanged.

---

## D.17. The early experimental results already challenged model-centric design

The October 22 observations recorded in PAC1 are particularly valuable because they precede the major Stage 1 development incidents.

They demonstrate that several later computational principles were grounded in earlier research rather than introduced retrospectively to justify architectural recovery.

### D.17.1. Small models could provide limited but meaningful contributions

The historical observations include:

| Model and task | Recorded result |
|---|---:|
| SmolLM2-135M — Definition selection | 22/33 |
| SmolLM2-135M — Evidence identification | 15/21 |
| Qwen3-0.6B — State update | 14/33 |
| Granite-4.1-3B — State update | 26/33 |
| Granite-4.1-3B — Transformation | 16/24 |
| Qwen2.5-Coder-3B — Semantic discrimination | 156/312 |

These results were already interpreted cautiously in PAC1.

They established that limited models could provide some useful computational contributions, while remaining unreliable for other tasks.

The research did not establish that small models could generally replace larger models.

### D.17.2. Computational structure and semantic adequacy were already distinguished

PAC1 explicitly recognized that the 678 restricted-output trials of SmolLM2-135M without formatting failures did not establish perfect semantic accuracy.

It also identified the methodological problem of comparing EuroLLM's open-generation and restricted-discrimination results across different case sets.

This is significant because the distinction later became central to the Stage 1 computational corrections.

The project already possessed evidence that:

| Property | Does not establish |
|---|---|
| Valid output format | Correct semantic interpretation |
| Successful inference | Useful contribution |
| Model availability | Adequacy for a particular problem |
| Greater model magnitude | Universal superiority |
| Successful local execution | Complete application feasibility |

The later research expanded these distinctions through additional computational techniques and integration experiments.

### D.17.3. The original observations supported a broader research opportunity

The early results suggested that computational difficulty could depend on how the problem was presented and which responsibilities were assigned to the model.

They therefore motivated investigation of alternatives to unrestricted generation.

The subsequent research broadened that investigation further, considering embeddings, statistical methods, specialized recognition models, extractive techniques and deterministic algorithms.

The evolution is intellectually coherent: from investigating what modest language models can accomplish toward investigating how diverse computational resources can contribute to useful software.

**Primary evidence:** [PAC1 — Preliminary observations of October 22, 2026](https://github.com/DidacLL/escorIA/blob/319cbbb38cdc46bc74c32245ab9a22d0a8e529b0/documentation/tex/PAC1/DidacLlorens_TFG_PAC1.tex?utm_source=chatgpt.com).

---

## D.18. The original experimental methodology

PAC1 proposed four complementary experimental comparisons.

These are valuable for understanding the intended scientific character of the TFG, even where the actual investigation subsequently followed different paths.

### D.18.1. Comparison A — Computational interface

The proposed comparison examined the same model on the same cases using open generation and restricted alternatives where appropriate.

The intention was to distinguish:

- Format validity.
- Semantic accuracy.
- Unresolved results.
- Computational cost.

This comparison investigated whether part of the difficulty arose from requiring the model to generate a conversational or otherwise open-ended response.

The later finite-label and probability-comparison experiments recovered in investigation A are related to this question, although they do not automatically constitute the exact comparison originally proposed.

### D.18.2. Comparison B — Distributed computation

The proposed comparison examined direct model-based resolution against a composition involving context preparation, specialized inference and conventional software.

The intended evaluation included both final result quality and the complete computational cost.

This is particularly relevant to the central research question.

A composition is not inherently preferable merely because it contains more specialized steps.

Its contribution depends on what those steps achieve.

### D.18.3. Comparison C — Contribution of individual mechanisms

The original methodology considered removing individual mechanisms from a composition while maintaining comparable experimental conditions.

The purpose was to identify the contribution of particular mechanisms rather than attributing every improvement to the overall architecture.

This was an appropriate proposed methodology for investigating composition.

However, the existence of the proposal does not establish that a complete ablation study was subsequently conducted.

### D.18.4. Comparison D — Immediate and deferred work

The fourth comparison distinguished immediate execution from deferred execution.

It explicitly recognized that deferring work does not accelerate the underlying model.

The relevant properties included waiting time, computational cost, interruption behavior and continuity.

### D.18.5. Relationship between proposed and conducted research

| Original experimental direction | Recovered related evidence |
|---|---|
| Computational interface | Restricted outputs, direct probability comparison, order sensitivity |
| Distributed computation | Exact algorithms complementing approximate computational methods |
| Contribution of mechanisms | Prepared representation reuse and specialized computational investigations |
| Immediate and deferred work | Resource initialization, preparation, resident execution and independent activity |

The final report should preserve the distinction between the proposed methodology and the investigations actually performed.

The recovered evidence is substantial without claiming that every originally planned comparison was completed exactly as specified.

---

## D.19. The transition from a bounded proof of concept to an experimental personal application

The historical PAC1 proposed a relatively concrete initial scenario involving personal material, folders, semantic contributions and retained work.

The original Catalan product definition subsequently established a broader conception.

This transition is important for understanding the evolution of escorIA.

### D.19.1. The initial proof-of-concept framing

PAC1 considered a program capable of incorporating personal material, detecting changes, producing semantic contributions, retaining results and presenting them through an interface.

This provided a realistic context for investigating local computation and software engineering.

However, the proposed scenario was not the complete conceptual boundary of the research.

PAC1 itself explicitly recognized that folders were a source of owner context rather than a universal information hierarchy.

### D.19.2. The broader product conception

The Catalan product definition subsequently established:

- Reusable Operations and Routines.
- Different forms of interaction.
- Owner-controlled persistent information.
- Resident and autonomous activities.
- Direct computational experimentation.
- Adaptation through retained experience.
- Use of existing applications and software facilities.

The product was no longer principally described through one document-management journey.

It became an extensible personal assistant in which different assistance activities could be developed.

### D.19.3. Preserving the distinction between product and academic scope

The historical product definition explicitly states that the complete product vision is not the work that must be implemented in its entirety during the TFG.

It also identifies contextual information capture and managed folders as possible proof-of-concept candidates without approving either as the obligatory implementation.

This establishes three separate levels.

| Level | Meaning |
|---|---|
| Research | Investigate useful computation through software engineering and limited resources. |
| Product | Explore an extensible personal assistant embodying those possibilities. |
| Academic delivery | Implement and evaluate a bounded contribution within the available time. |

This distinction was already present before the December recovery.

It is not a retrospective justification for incomplete functionality.

**Primary evidence:** [Original Catalan product definition, dbe722f1](https://github.com/DidacLL/escorIA/blob/dbe722f1a7ced69a8231bc5a7c6f766d1d583186/documentation/PRODUCT.md?utm_source=chatgpt.com).

---

## D.20. Incremental usefulness as an alternative measure of assistant quality

The original Catalan product definition provides particularly concrete evidence of how the engineer conceived useful assistance.

It identifies *utilitat incremental* as a fundamental principle.

A limited functionality need not wait for more sophisticated capabilities before becoming useful.

### D.20.1. The minimum useful contribution

The original document includes several examples of computational contributions that can independently provide value.

| Situation | Minimum potentially useful contribution |
|---|---|
| Saving selected material | Associate it with a probable destination. |
| Retrieving information | Find an existing retained entry. |
| Executing an action | Select among available Operations. |
| Organizing a folder | Enumerate files and describe them briefly. |
| Reviewing text | Identify a potentially anomalous term. |
| Completing a field | Associate it with an existing value. |
| Naming something | Suggest an acceptable name. |
| Responding with limited resources | Recover a previously prepared response. |

These examples reveal an important difference in how the product's usefulness is evaluated.

The objective is not necessarily to produce the best conceivable answer.

It can be sufficient to reduce friction in an ordinary activity.

### D.20.2. Resolving trivial decisions has practical value

The historical naming example is especially revealing.

The owner may need to name a file, folder or collection without the decision having substantial consequences.

A computation that quickly produces an acceptable suggestion can be useful even if a more capable model could produce a better one.

This illustrates a relationship between computational cost and practical utility.

The quality required from a computation depends partly on the activity it supports.

### D.20.3. Graceful reduction of sophistication

The managed-folder example establishes another interesting principle.

Even without semantic inference, an ordinary file listing and literal metadata can provide useful information.

Additional computational contributions can progressively improve descriptions, associations and retrieval.

The absence of a particular model therefore need not eliminate the entire functionality.

This is not a requirement to provide arbitrary fallback implementations for every Operation.

It is a product-level observation: ordinary software can continue contributing useful behavior when some computational resources are unavailable.

---

## D.21. Information acquisition and exploitation as complementary activities

Two examples from the original product exploration are particularly useful for explaining the role of information in escorIA.

They concern form completion and personal information collectors.

### D.21.1. Exploiting existing information

In the form-completion example, the owner already possesses information that must be associated with fields in a form.

The computational problem is identifying the relationship between the requested field and the retained value.

The actual value need not be generated by a model.

```text
Available personal information
             │
             ▼
Identify correspondence with field
             │
             ▼
Retrieve the existing value
             │
             ▼
Use the value
```

### D.21.2. Acquiring new information

The personal collector example considers the complementary direction.

The owner establishes a collection containing particular fields.

Computational techniques attempt to obtain relevant values from selected sources and incorporate them into the collection.

```text
Source information
        │
        ▼
Recognition, extraction or association
        │
        ▼
Retained structured information
        │
        ▼
Subsequent availability
```

### D.21.3. The significance of combining these activities

Together, the examples establish a possible information cycle.

Information obtained through earlier computational activity can later become an input to ordinary software or another computational contribution.

The value of the first computation therefore extends beyond its immediate result.

This is a particularly important aspect of the original research because it connects acquisition, persistence, composition and temporal distribution.

It also demonstrates why a model's context window need not define the amount of information available to the application.

**Primary evidence:** [Original product exploration — Form completion and personal collectors](https://github.com/DidacLL/escorIA/blob/dbe722f1a7ced69a8231bc5a7c6f766d1d583186/documentation/PRODUCT.md?utm_source=chatgpt.com).

---

## D.22. Adaptation through experience rather than mandatory model training

The original product definition explicitly distinguishes adaptation from training computational models.

This is not merely a concession to limited hardware.

It opens a broader range of computational possibilities.

### D.22.1. Learning an association

The shopping-list example provides a simple illustration.

The owner initially refers to a collection using one expression and later uses another expression that may refer to the same collection.

If the correspondence is established, the application can retain it.

Subsequent functionality can retrieve the accepted association directly.

No neural model needs to learn the relationship through weight updates.

### D.22.2. Learning from the use of alternative implementations

The historical product definition also considers retaining information about the performance of different implementations or Routines in comparable circumstances.

Such information could eventually contribute to implementation preferences.

The possible mechanisms include ordinary records, explicit rules and statistical techniques.

The source presents this as a prospective opportunity, not as an already demonstrated adaptive-selection system.

### D.22.3. Adaptation can occur at different computational levels

| Level | Possible adaptation |
|---|---|
| Information | Retain a newly established fact. |
| Correspondence | Retain an accepted association. |
| Configuration | Change an editable parameter. |
| Statistical representation | Incorporate additional observations. |
| Functionality | Modify an established Routine. |
| Implementation selection | Change a preference based on relevant experience. |
| Model | Update model parameters where appropriate and feasible. |

The final level is only one possible form of adaptation.

The project investigates how much useful adaptation can emerge from the other levels.

This is directly related to the research objective of displacing computational responsibility from models to software and retained information.

---

## D.23. Reusing the owner's existing computational environment

The original product conception explicitly rejects rebuilding functionality already available through ordinary software when direct reuse is sufficient.

This principle appears in several historical examples.

For instance, sending a retained list by email does not require escorIA to implement an email client.

Executing a known command does not require developing a complete macro engine.

Opening an installed application does not require inventing a separate application-management system.

### D.23.1. The distinctive computational contribution

The historical comparison with tools such as VoiceMacro clarifies the intended contribution.

escorIA is interested in relating flexible requests and available information to existing functionality.

It does not need to reproduce every existing automation mechanism.

| Existing capability | Possible escorIA contribution |
|---|---|
| Installed application | Identify and invoke it appropriately. |
| Existing script | Relate a request to its functionality. |
| Filesystem | Organize information using computational contributions. |
| Document parser | Exploit extracted material in subsequent computation. |
| Existing communication software | Supply relevant retained information. |

The computational contribution and the mechanism performing the final action can remain distinct.

### D.23.2. Consequences for software engineering

This principle supports the later architectural preference for ordinary Java libraries and direct operating-system facilities.

The application should introduce reusable mechanisms where they provide genuine value.

It need not mediate every interaction with the computer through its own abstractions.

This establishes a historical rationale for several later anti-overengineering corrections recovered in investigation C.

---

## D.24. AI-native as a property of application conception

The original project title identifies AI-native applications as a principal subject of investigation.

The historical sources allow a more precise interpretation of what that means in escorIA.

It does not mean that every software component uses artificial intelligence.

Nor does it mean that a language model governs the application.

### D.24.1. Computational assistance as an ordinary software capability

In escorIA, computational techniques can participate directly in the application's functionality.

They can receive ordinary information, produce values, contribute to compositions and exploit previous results.

Their integration is not limited to an externally attached conversational interface.

### D.24.2. The distinction from an AI-enhanced interface

A conventional application might introduce a conversational feature that receives information from the application and produces suggestions.

escorIA investigates a different relationship: computational assistance can be integrated into the organization of the application's functionality itself.

| Dimension | Conversational augmentation | escorIA's investigated conception |
|---|---|---|
| Primary interaction | Conversation | Multiple forms of functionality access |
| Computational organization | Often centered on model invocation | Heterogeneous computational contributions |
| Persistent information | Supplied as context where needed | Independently reusable application information |
| Composition | Frequently mediated by model or tool instructions | Ordinary software composition |
| Output | Frequently generated text | Arbitrary useful values and effects |
| Execution | Frequently interaction-driven | Immediate or independent activity |

This is a conceptual comparison, not a claim that all existing AI-enhanced applications follow the first column.

### D.24.3. Why the distinction is important

The term AI-native could otherwise be interpreted as requiring an increasingly intelligent central controller.

The historical evidence establishes that escorIA investigates the opposite possibility: integrating computational contributions into software without making a general-purpose model responsible for the complete application.

---

# D.25. Intellectual continuity across the historical sources

The earlier primary sources and December recovery artifacts now establish a clearer intellectual progression.

| Historical stage | Principal contribution |
|---|---|
| AAAAT | Experience with AI assistance inside conventional software |
| MADRE | Exploration of distributed computational responsibility |
| PAC0 | Academic framing around AI-native applications, local inference and sovereignty |
| October experiments | Evidence of useful but limited small-model capabilities |
| PAC1 | Research objectives and proposed experimental methodology |
| Catalan product exploration | Broader conception of an extensible personal assistant |
| Stage 1 investigations | Computational and engineering feasibility knowledge |
| December recovery | Reconciliation of product conception, research findings and architecture |

This progression should not be presented as a perfectly linear development process.

The chronological diary and investigation C establish that substantial deviations, rejected implementations and repeated corrections occurred.

Nevertheless, the original intellectual direction remains identifiable throughout the historical sources.

## D.26. Enduring principles and evolving technical decisions

A particularly useful distinction for the final report is between enduring research principles and evolving engineering choices.

| Enduring principle | Technical realization may evolve |
|---|---|
| Owner sovereignty | Storage, configuration and application distribution |
| Limited computational resources | Models, libraries and execution techniques |
| Computational composition | Callable interfaces and implementation structures |
| Retained information | Files, records, databases and prepared representations |
| Temporal distribution | Execution and continuation mechanisms |
| Incremental usefulness | Particular Operations and assistance journeys |
| Experimentation | Dashboard facilities and comparison mechanisms |
| Software responsibility | Internal architecture and component relationships |

The research principles establish the direction of the investigation.

The technical decisions establish how the application attempts to realize that direction at a particular development stage.

This distinction permits the academic report to explain engineering evolution without presenting every architectural change as a change in the research question.

---

## D.27. The strongest recovered intellectual contribution

The accumulated evidence suggests that the most distinctive aspect of escorIA is not any particular model, algorithm or architectural mechanism.

It is the investigation of their relationships.

The project explores how:

- Software can transform a difficult computational problem into more tractable contributions.
- Information obtained once can remain useful independently of the computation that produced it.
- Different computational techniques can complement one another.
- Work performed at different moments can contribute to subsequent assistance.
- Modest computational results can provide meaningful practical value.
- The owner can retain control over the resulting application and information.

These relationships explain why the computational experiments, application architecture and product conception belong to the same TFG.

They also establish why the project's research remains meaningful even where particular computational approaches proved unsuitable.

---

# D — Original research, computational philosophy and product rationale (closure)

The final part of investigation D establishes the relationship between the original research, the product conception and the accepted engineering direction.

It also closes the broader historical investigation by consolidating the evidence recovered throughout A, B, C and D, including the quantitative material originally reserved for investigation E.

The objective is to leave a coherent research foundation from which the final TFG report can subsequently be developed, without prematurely deciding its structure or reducing its content to a description of the current implementation.

---

## D.28. From research principles to architectural decisions

One of the most important conclusions of the historical investigation is that escorIA's architecture should not be explained independently of its computational philosophy.

The architecture exists to enable the investigation and exploitation of computational possibilities.

The relationship between the two can now be established with considerable precision.

| Research principle | Architectural consequence | Rationale |
|---|---|---|
| Computational heterogeneity | Operations encapsulate different computational implementations. | No single technique must organize the entire application. |
| Computational composition | Routines compose functionality through ordinary Java. | Existing programming mechanisms provide expressive composition without requiring a new execution language. |
| Reusable computational resources | Operation implementations are distinguished from individual Runs. | Computational resources and invocation-specific information have different lifetimes. |
| Information independence | Information can persist independently of its originating computation. | Previous computational work remains available to other functionality. |
| Temporal distribution | Core operates independently of interaction surfaces. | Computation need not coincide with immediate owner interaction. |
| Owner sovereignty | The application executes within the owner's computing environment. | Application functionality and information remain under owner control. |
| Incremental usefulness | Individual Operations can be invoked independently. | A contribution need not belong to a complete intelligent activity to provide value. |
| Experimentation | Functionality and execution information are directly inspectable. | Computational behavior can be investigated rather than merely consumed. |
| Extensibility | Ordinary software implementations and authored Routines extend functionality. | New computational possibilities do not require redesigning the application. |
| Proportionality | Existing Java and operating-system mechanisms are exploited directly. | Engineering effort remains concentrated on the actual research and product. |

This table is a retrospective synthesis of the recovered rationale. It is not an additional architectural specification.

Its value is explanatory: it establishes why these architectural decisions belong to the same research project.

## D.29. Operations as units of computational contribution

The Operation abstraction is particularly significant because it provides a common software relationship for fundamentally different forms of computation.

An Operation can represent a conventional algorithm, a statistical computation, an inference technique, an information-acquisition mechanism or an ordinary computer action.

The application does not need to redefine its execution architecture according to which technique an implementation employs.

### D.29.1. Computational diversity without architectural fragmentation

Consider the following contributions investigated during the project.

| Contribution | Computational basis |
|---|---|
| Finding differences between sequences | Deterministic algorithm |
| Allocating items under constraints | Combinatorial optimization |
| Comparing textual meaning | Neural representations |
| Recognizing document content | OCR |
| Recognizing speech | Specialized recognition models |
| Identifying a source passage | Extractive computation |
| Comparing alternatives | Statistical, algorithmic or neural techniques |
| Accessing a file | Operating-system facilities |

Their implementations can be substantially different.

Nevertheless, they can participate in the same software composition mechanisms.

This is important because computational diversity would become difficult to exploit if every new technique required a corresponding architectural subsystem.

### D.29.2. The abstraction does not establish computational equivalence

A common execution mechanism does not imply that different computations provide interchangeable contributions.

This distinction was repeatedly demonstrated throughout the development history.

An embedding similarity score is not equivalent to an evidence judgment. A generated answer is not equivalent to an extracted source span. A lexical correspondence is not necessarily a semantic correspondence.

The application architecture permits these techniques to coexist.

The computational research determines what each technique actually contributes.

This distinction connects the architecture directly to the findings recovered in investigation A.

---

## D.30. Families and alternative computational implementations

The investigation also established the relevance of having alternative implementations for an appropriately defined computational contribution.

This creates an opportunity to investigate how different techniques perform under different conditions.

However, the historical evidence establishes that grouping implementations requires more than matching input and output types.

### D.30.1. Functional correspondence

Two implementations may accept identical Java types and produce identically structured results while performing materially different computations.

For example, two methods returning a numerical score might respectively represent lexical overlap and semantic similarity.

Their signatures alone do not establish that the scores have the same meaning.

The earlier Java callable investigations demonstrated the distinction between structural similarity and nominal contract conformance.

The computational investigations demonstrated the corresponding semantic problem.

### D.30.2. Alternative implementations as an experimental opportunity

Where implementations genuinely provide comparable contributions, several dimensions become interesting to investigate.

| Dimension | Experimental question |
|---|---|
| Computational quality | Which implementation produces more suitable results under particular conditions? |
| Latency | How long does each contribution require? |
| Initialization | What preparation or resource loading is necessary? |
| Memory | What resources must remain available? |
| Reuse | Can previously obtained information reduce subsequent work? |
| Input characteristics | Under which circumstances does each technique perform adequately? |
| Failure characteristics | What kinds of incorrect or unresolved results occur? |

This creates an opportunity for computational experimentation within the application itself.

It does not establish a universal implementation-selection policy.

The December 20 development incidents are particularly relevant here: model availability, computational expense and model magnitude cannot independently establish suitability.

### D.30.3. Research significance

The architectural possibility of alternative implementations is valuable because the research does not assume that one computational technique will permanently resolve every problem of a particular kind.

The application can evolve as further knowledge is obtained.

The actual definition and implementation of computational Families remain engineering work requiring appropriate grounding.

---

## D.31. Routines as the materialization of computational composition

The Routine concept connects the original computational hypothesis with ordinary software development.

A Routine can combine information, computational contributions, control flow and computer actions.

It does not require a language model to interpret the composition at execution time.

### D.31.1. Composition is itself computational work

Consider an abstract activity involving a collection of documents.

Before a neural computation becomes necessary, ordinary software might already have:

- Enumerated the documents.
- Identified their formats.
- Detected modifications.
- Recovered previously extracted content.
- Established relevant dates.
- Identified known associations.
- Eliminated unsuitable candidates.

The remaining computational problem may be substantially narrower than the original activity.

This is precisely the relationship investigated by escorIA.

Software does not merely transport information to an inference engine. It participates in transforming and resolving the problem.

### D.31.2. Ordinary programming mechanisms preserve expressive freedom

Java already provides variables, types, iteration, conditional execution, libraries, exceptions and method composition.

Using these mechanisms avoids introducing an additional artificial representation of computational activities.

The owner-authored Routine mechanism is therefore not simply a convenience for automation.

It provides an environment in which computational ideas can be expressed using an existing general-purpose programming language.

### D.31.3. Routines can embody acquired knowledge

An established Routine can preserve a useful way of performing an activity.

This represents another form of retained knowledge.

The application need not repeatedly infer how an established activity should be performed if that knowledge has already been expressed as executable software.

The computational contribution can instead be concentrated on the parts of the activity that genuinely require interpretation, estimation, recognition or another specialized technique.

---

## D.32. The resident application and the temporal dimension

The independence of Core from Dashboard is not merely a conventional frontend–backend separation.

It also has a direct relationship with the original research.

A personal assistant that can only perform work while its interaction interface remains open would be unnecessarily constrained to the owner's immediate activity.

The resident application permits a different relationship.

| Interaction-bound application | Resident application |
|---|---|
| Work is initiated and observed through an active interface. | Execution can continue independently of an interface. |
| Closing the interface may terminate the activity. | The interface can detach while Core continues operating. |
| Results are primarily associated with the immediate interaction. | Execution information can remain available subsequently. |
| Preparation is often performed when requested. | Preparation can potentially occur independently of immediate use. |

The historical resident-process proofs established important technical properties supporting this direction.

The later implementation corrections preserved the independence of Core from Dashboard.

However, resident execution is an enabling property. It does not by itself establish complete autonomous assistance, event-driven behavior or general recovery of interrupted computation.

Those are distinct engineering and computational concerns.

---

## D.33. Inspection as part of the experimental product

The Dashboard has a particularly interesting role in the relationship between research and product.

It is not the source of escorIA's intelligence, nor the component responsible for its computational execution.

It provides access to functionality and information produced by the application.

### D.33.1. Different forms of interaction serve different purposes

| Product area | Principal purpose |
|---|---|
| Home | Access established functionality and relevant application information. |
| Activity | Examine actual executions and their results. |
| Configuration | Access and modify applicable configuration. |
| Playground | Explore computational functionality directly. |

The separation reflects different owner activities rather than different computational architectures.

An owner executing an established Routine has different needs from an owner investigating the behavior of an unfamiliar computational implementation.

### D.33.2. Playground as an experimental facility

Direct access to Operations creates the possibility of investigating computational behavior without first developing a complete assistance journey.

For example, the owner can examine how a particular technique responds to an input, compare its result with another technique or investigate the consequences of changing its configuration.

This makes experimentation a legitimate product activity.

The extensive JavaFX investigations recovered in B were therefore not merely cosmetic interface work.

They addressed the technical mechanisms required to present and manipulate computational information accurately.

### D.33.3. Activity as an information-access facility

Execution inspection provides access to actual computational events and results.

This supports debugging, experimentation and ordinary use.

The distinction between live execution, session information and persistent historical information is consequently important both technically and from the owner's perspective.

The December implementation corrections concerning Runs, consumers, asynchronous recording and execution summaries can be understood in relation to this requirement.

---

## D.34. Simplicity as a means of preserving research capacity

A recurring principle throughout escorIA's development has been the preference for simple, modular software engineering.

The historical investigation establishes why this principle matters particularly in this project.

escorIA is developed by one engineer with AI assistance, within an academic timeframe and with a substantial computational research component.

Engineering effort spent constructing unnecessary infrastructure is effort unavailable for investigating computational possibilities.

However, the research itself can legitimately require sophisticated techniques.

| Complexity serving the investigation | Complexity without an established contribution |
|---|---|
| Compiler-assisted generation of continuation code | Speculative extension infrastructure |
| Native-library integration | Unnecessary mediation of ordinary software access |
| Appropriate graph optimization algorithms | Generalized execution machinery for hypothetical cases |
| Specialized neural computation | Treating every functionality as a model-driven activity |
| Correct concurrent execution | Redundant recording dependencies |
| Accurate structured information presentation | Artificially restrictive universal data contracts |

The distinction is not between sophisticated and unsophisticated software.

It is between complexity that provides a justified contribution and complexity that does not.

This principle applies equally to application architecture, computational implementations and the AI-assisted development process.

---

## D.35. The boundaries of the research

The historical sources also establish several important boundaries.

These prevent the final report from attributing objectives to escorIA that were not part of its intended investigation.

| Area | Relationship to escorIA |
|---|---|
| Foundation-model training | Not the principal research objective |
| Universal conversational intelligence | Not a required product capability |
| Enterprise agent orchestration | Not the intended application |
| Multi-user hosted infrastructure | Not the product conception |
| Complete operating-system automation | Not a necessary delivery commitment |
| Replacement of existing applications | Not required where existing functionality can be reused |
| Universal computational correctness | Not an assumption of the research |
| Exhaustive implementation of prospective uses | Not the academic delivery scope |
| Formal measurement of AI developer productivity | Not an experiment conducted during the TFG |

These boundaries do not diminish the scope of the investigation.

They identify where its actual contributions lie.

---

## D.36. Original academic commitments, research discoveries and delivered software

The final report will need to distinguish three related but non-identical bodies of work.

### Original academic commitments

PAC0 and PAC1 established the research direction, motivation, objectives and initially proposed evaluation.

They provide the historical academic reference.

Their specific implementation proposals should be represented as proposals made at that stage, rather than silently transformed into descriptions of the final application.

### Research discoveries

The project subsequently produced knowledge through computational experimentation, feasibility investigations, implementation, review and correction.

Some discoveries supported the original hypotheses. Others established limitations or exposed inappropriate approaches.

This knowledge remains valuable independently of whether every investigated mechanism appears in the final software.

### Delivered software

The application represents the engineering realization achieved within the available development period.

Its actual capabilities must be established through the relevant final implementation and verification evidence.

The broader product vision and historical experimental successes cannot substitute for that evidence.

| Body of work | Principal question |
|---|---|
| Academic commitments | What did the project originally undertake to investigate? |
| Research discoveries | What was learned through conducting the investigation? |
| Delivered software | What was actually realized and demonstrated? |

A credible final report must connect these three dimensions without conflating them.

---

# D.37. Consolidated findings of investigation D

The complete investigation of the original research and product rationale establishes twelve principal findings.

| Finding | Recovered intellectual contribution |
|---|---|
| D1 | Computational capability can be investigated at the level of software organization, not exclusively model capacity. |
| D2 | Owner sovereignty is a fundamental product motivation rather than an incidental deployment preference. |
| D3 | Limited computational contributions can possess independent practical value. |
| D4 | Different computational techniques provide different kinds of useful information and behavior. |
| D5 | The way a computational resource is exploited matters independently of the resource itself. |
| D6 | Retained information can eliminate or simplify subsequent computational work. |
| D7 | Adaptation can occur through information, configuration, statistics and executable functionality without mandatory model training. |
| D8 | Temporal distribution can change responsiveness and reuse without necessarily accelerating computation. |
| D9 | Composition can transform the computational difficulty of an activity. |
| D10 | Unified personal assistance does not require centralized intelligence or permanent conversation. |
| D11 | Computational experimentation is an intended use of the product. |
| D12 | The architecture should enable computational exploration without introducing unrelated engineering obligations. |

Together, these findings establish the intellectual continuity between the original TFG proposal, its antecedents, the computational investigations and the accepted direction of escorIA.

## D.38. Closure of investigation D

**Investigation D is complete.**

The recovered primary sources establish that the central computational conception substantially predates the December architectural recovery.

The project evolved considerably, but its enduring research direction remains identifiable.

The most concise representation of that direction is the investigation of how software engineering, available computational techniques, retained information and composition can collectively provide useful personal assistance on ordinary owner-controlled computers.

This is a synthesis of the recovered research, not a replacement for the original academic proposal.

---

# E — Quantitative evidence consolidation

To close the complete investigation, the quantitative material recovered throughout A, B and C can now be consolidated.

This does not require treating every feasibility proof as a benchmark or retrieving every original experimental input.

The purpose is to establish which numerical evidence is available, what it supports and how it can appropriately contribute to the final report.

## E.1. Preliminary local-inference research

The October investigations constitute the earliest substantial quantitative computational evidence recovered.

| Investigation | Recorded result |
|---|---:|
| Individual inference measurements reported in PAC1 | More than 6,400 |
| SmolLM2-135M definition selection | 22/33 — 66.7% |
| SmolLM2-135M evidence identification | 15/21 — 71.4% |
| SmolLM2-135M restricted-output trials without formatting failure | 678 |
| SmolLM2-135M approximate inference duration | 0.08 s |
| Qwen3-0.6B state update | 14/33 — 42.4% |
| Granite-4.1-3B state update | 26/33 — 78.8% |
| Granite-4.1-3B transformation | 16/24 — 66.7% |
| Qwen2.5-Coder-3B semantic discrimination | 156/312 — 50.0% |
| EuroLLM-1.7B open generation | 140/902 — 15.5% |
| EuroLLM-1.7B restricted discrimination | 16/26 — 61.5% |

**Principal contribution:** modest models demonstrated some useful bounded capabilities, substantial limitations and sensitivity to the computational task.

The EuroLLM results are not a paired comparison. The 678 restricted-output trials establish formatting behavior, not semantic correctness.

These figures are historical aggregates reported in PAC1. The original October measurement corpus was not independently reconstructed during this investigation.

## E.2. Computational representation and reuse

The E5 investigations provide particularly useful evidence concerning the separation between computational preparation and subsequent exploitation.

| Measurement | Recorded result |
|---|---:|
| Java/Python tokenization comparison | 6 matching sequences |
| Maximum component difference using the same graph | Approximately \(5.6 \times 10^{-17}\) |
| Minimum cosine similarity against the upstream floating-point representation | 0.99484 |
| Preparation of 100 short passages, one thread | 646 ms |
| Preparation of 100 short passages, two threads | 561 ms |
| Prepared comparison scan | Approximately 0.55 ms |
| Unrelated chess query versus recipe passage | Similarity approximately 0.746 |

The most interesting result is not simply the execution speed.

It is the combination of efficient prepared-information reuse with the demonstrated limitations of semantic similarity.

The computation can be useful for ranking and retrieval without its score constituting proof of relevance or correctness.

## E.3. Specialized semantic computation

The NLI investigations provide evidence concerning the trade-off between decisive results, missed conclusions and incorrect conclusions.

| Investigation | Expected outcomes | Missed decisive outcomes | Incorrect decisive outcomes |
|---|---:|---:|---:|
| mDeBERTa, 25 development cases | 15 | 10 | 0 |
| MiniLMv2, same 25 cases | 14 | 5 | 6 |
| mDeBERTa, 30 holdout cases | 19 | 10 | 1 |

The results demonstrate meaningful differences between computational implementations.

They also establish that a technique can reduce incorrect decisive outcomes while failing to resolve more valid cases.

This is more informative than presenting a single aggregate accuracy figure without considering the nature of the errors.

The tested score threshold was not established as a generally calibrated confidence measure.

## E.4. Selection through local language models

The later finite-alternative investigations compared constrained decoding with direct token-probability comparison.

| Model | Grammar-constrained selection | Direct probability comparison |
|---|---:|---:|
| Qwen3-0.6B | 7/12 | 7/12 |
| Qwen3-4B | 8/12 | 8/12 |

Both techniques retained semantic limitations.

A subsequent experiment involving order agreement and a minimum score difference produced the following outcomes across 21 cases.

| Outcome | Cases |
|---|---:|
| Correct selection | 6 |
| Correct abstention | 8 |
| Missed valid selection | 7 |
| Incorrect selection | 0 |

This establishes an observed trade-off between resolving valid alternatives and avoiding incorrect selections under the tested conditions.

It does not establish a universally reliable selection mechanism.

## E.5. Algorithmic investigations

Several conventional computational implementations were examined against independently constructed reference solutions.

| Investigation | Recorded verification scope |
|---|---:|
| Line-difference reconstruction and LCS relationships | 132,496 ordered sequence pairs |
| Weighted matching graph configurations | 512 |
| Weighted matching configurations plus additional fixtures | 514 |
| Capacity-constrained allocation cases | 768 |

These investigations differ fundamentally from model-quality evaluations.

Their significance lies in verifying explicit computational properties against reference solutions within the tested domains.

They also illustrate how conventional algorithms can provide contributions with substantially different correctness characteristics from probabilistic inference.

## E.6. Recognition and information acquisition

The recognition experiments established local integration feasibility and exposed relevant computational limitations.

| Investigation | Recorded evidence |
|---|---|
| Tesseract OCR | Exact clean-text recognition in English, Spanish and Catalan fixtures |
| OCR source geometry | In-bounds word positions |
| OCR blank input | Zero recognized words |
| Vosk English fixture | 15 timed words |
| Vosk Spanish fixture | 6 edits over 29 reference words |
| Vosk Catalan fixture | 5 edits over 27 reference words |
| Audio conversion | 16,001 mono frames from tested one-second stereo inputs |
| OCR repeated extraction | First 989 ms; repeat 86 ms |

These were bounded technical and computational investigations.

Their purpose was to establish useful properties, integration feasibility and limitations rather than to produce comprehensive recognition benchmarks.

The cause of the repeated OCR timing improvement was not independently isolated.

## E.7. Local computational resource characterization

The native computational resource investigations were conducted on ordinary hardware, principally using CPU inference.

| Resource | Recorded fresh-process or initialization evidence |
|---|---|
| OCR | Approximately 2.10 s; 154 MiB working set |
| Speech recognition | Approximately 6.56 s; 241 MiB working set |
| E5, one thread | Approximately 4.05 s; 708 MiB working set |
| E5, two threads | Approximately 3.77 s; 704 MiB working set |
| Local generation server | Approximately 1,237 MiB working set |
| Generator readiness | Approximately 940 ms |
| Observed generator completion times | Approximately 1.21–2.52 s |

The investigations additionally established coexistence of OCR, speech recognition and embedding resources under the tested loading arrangements.

These figures are useful for characterizing the feasibility and resource differences of computational techniques.

They are not universal resource requirements for those techniques.

## E.8. Resident application resource characterization

The November engineering proofs established an initial resource baseline for the resident application mechanisms.

The reference computer was an MSI P65 Creator 8RD with an Intel Core i7-8750H, 24 GiB RAM and an NVIDIA GTX 1050 Ti, running Windows 10.

| Measurement | Recorded range |
|---|---:|
| Resident Core idle working set | 45.5–45.6 MiB |
| Core idle Java heap used | Approximately 5.1 MiB |
| JavaFX proof working set | 158.4–159.1 MiB |
| Combined idle working set | 204–204.9 MiB |
| Paced computational invocations | 164 |
| Completion of invocation sequence | 5.136–5.201 s |
| Detached waiting observation | 8 s without observed Core CPU ticks |
| Combined burst working set | 211.6–212 MiB |

These measurements establish that the investigated resident-process and graphical mechanisms were feasible on the reference hardware.

They belong to historical proof implementations, not to the final Stage 1 application.

## E.9. Routine compilation resource characterization

The packaged Java compiler investigations produced additional evidence.

| Measurement | Recorded range |
|---|---:|
| Working set before compilation | 40.8–40.9 MiB |
| Peak working set during compilation | 99.6–114.7 MiB |
| Working set after compilation | 93.2–93.7 MiB |
| Compilation fixture duration | 518–626 ms |
| CPU consumption | 1.23–1.61 CPU-seconds |

The investigation established the feasibility of compiling owner-authored Java functionality within a distributed application environment.

The measurements do not establish final Routine compilation performance across arbitrary source complexity.

## E.10. Interface and transport feasibility

Several numerical observations provide evidence for specific engineering mechanisms.

| Investigation | Recorded evidence |
|---|---|
| Initial JavaFX mechanism investigation | 30 checks |
| Later expanded Dashboard proof record | 34 checks |
| Virtualized hierarchical presentation | 1,200 updates from four threads |
| Resulting tree fixture | 1,220 nodes |
| Batched presentation work | Approximately 71.35 ms |
| Resident IPC large-result fixture | 16,000,000 bytes |
| Long Windows filesystem path fixture | Approximately 420 characters |

These quantities describe the conditions under which particular mechanisms were investigated.

They should not be combined into an overall performance score.

Their value lies in establishing concrete engineering feasibility and, in some cases, exposing implementation defects.

## E.11. Development history and methodological evidence

The historical investigation also recovered quantitative information concerning the development process itself.

| Evidence | Recovered quantity |
|---|---:|
| Pull requests in the retrieved historical inventory | 67 |
| Retained pull-request head references in that inventory | 67 |
| GitHub Actions executions reported for the queried historical period | 759 |
| Qualitative development case studies recovered in C | 26 |
| Consolidated methodological findings | 10 |
| Academic container-download duration in one investigated run | Approximately 70 s |

These figures establish the scale and diversity of the engineering activity.

They do not measure engineering productivity.

In particular, the number of commits, pull requests, workflow executions or generated lines of code cannot establish how much useful software was produced.

The historical case studies provide the necessary qualitative context for understanding that activity.

---

## E.12. Classification of quantitative evidence

The recovered numerical material belongs to several distinct evidential categories.

| Category | Examples | Appropriate academic use |
|---|---|---|
| Computational measurements | Model accuracy, latency and unresolved cases | Discuss computational capabilities and limitations |
| Algorithmic verification | Exhaustive bounded comparisons | Establish investigated correctness properties |
| Resource characterization | Working set, heap, CPU and initialization | Discuss feasibility and resource trade-offs |
| Engineering proof dimensions | Payload sizes, tree sizes and path lengths | Describe conditions of technical feasibility |
| Development records | Pull requests and workflow executions | Contextualize engineering activity |
| Qualitative case studies | Development incidents and corrections | Analyze engineering methodology |

Maintaining these distinctions avoids transforming every observed number into an artificial benchmark.

It also prevents unrelated measurements from being combined into unsupported aggregate conclusions.

**Investigation E is complete as a consolidation of the quantitative evidence recovered during the preceding investigations.** No additional measurements have been invented or extrapolated.

---

# Final closure — escorIA historical and engineering research

## 1. Completed investigation

The complete historical research has now recovered six complementary bodies of material.

| Investigation | Recovered material | Status |
|---|---|---|
| Chronological engineering diary | Historical development activity, parallel contributions, corrections and discarded work | Complete within recovered coverage |
| A — Computational research | Experimental findings, computational techniques, limitations and opportunities | Complete |
| B — Engineering research | Technical feasibility, implementation mechanisms, resource characterization and integration knowledge | Complete |
| C — AI-assisted development | Development case studies, methodological problems and productive collaboration | Complete |
| D — Original research and product rationale | Intellectual antecedents, original objectives, computational philosophy and architectural rationale | Complete |
| E — Quantitative consolidation | Numerical evidence and its appropriate interpretation | Complete |

The accumulated material is substantially broader than an ordinary account of Stage 1 implementation.

It establishes the research behind the application, the technological work required to realize it, the development process through which it evolved and the knowledge obtained from both successful and unsuccessful approaches.

## 2. The principal contributions of the TFG

The recovered evidence supports identifying five complementary areas of contribution.

### I. Computational investigation

The project investigated the properties of computational techniques that can operate on ordinary personal computers.

It established useful observations concerning small language models, specialized neural models, conventional algorithms, statistical techniques, prepared representations and different computational interfaces.

The findings include both useful capabilities and substantive limitations.

### II. Computational organization

The project explored how software engineering can alter the computational problem itself.

This includes narrowing alternatives, preparing information, retaining previous results, composing specialized contributions and exploiting ordinary software mechanisms.

The investigation therefore extends beyond evaluating individual models.

### III. Software engineering realization

The project investigated and implemented mechanisms supporting a resident, extensible personal application.

The recovered engineering knowledge includes typed Java composition, execution-state ownership, independent interaction surfaces, native integration, persistence, runtime compilation, continuation generation, local communication and structured presentation.

The historical proofs and corrections establish substantial engineering work independently of the final functionality inventory.

### IV. Personal computing and owner sovereignty

The product conception explores how useful AI-native functionality can exist within an owner-controlled computing environment.

It treats information, executable functionality and computational resources as parts of personal software rather than capabilities exclusively mediated by a remote general-purpose model.

### V. AI-assisted engineering methodology

The project produced substantial qualitative knowledge concerning the development of software by one engineer assisted by multiple AI services.

The experience includes productive technical exploration, independent investigation, implementation, review and integration, alongside recurring problems of interpretation, continuity, authority and speculative complexity.

This constitutes a meaningful secondary dimension of the TFG.

---

## 3. The central relationship between the contributions

The recovered material can be represented through the following conceptual relationship.

```text
ORIGINAL RESEARCH MOTIVATION
│
├── Useful computation on ordinary hardware
├── Owner sovereignty
└── AI-native software engineering
          │
          ▼
COMPUTATIONAL INVESTIGATION
│
├── Conventional algorithms
├── Statistical techniques
├── Specialized neural computation
├── Local language models
└── Information preparation and reuse
          │
          ▼
SOFTWARE ENGINEERING
│
├── Computational composition
├── Resident execution
├── Retained information
├── Extensible functionality
└── Inspection and experimentation
          │
          ▼
ESCORIA
│
├── Personal assistance
├── Computational exploration
└── Owner-controlled functionality
```

The AI-assisted development investigation concerns the process through which these contributions were researched, engineered and realized.

It is external to the architecture of escorIA itself.

## 4. What the investigation has established

The accumulated evidence supports several substantive conclusions.

**First, computational usefulness is not determined exclusively by the capacity of an individual model.** Software, information and the organization of computation can materially change the problem that a computational resource must address.

**Second, modest computational techniques can provide meaningful bounded contributions.** Their limitations do not eliminate their usefulness, but they must be understood rather than hidden behind structurally valid outputs.

**Third, computational preparation and retained information offer important opportunities for reuse.** The application need not repeatedly perform work whose useful result is already available.

**Fourth, the technological mechanisms supporting this conception are feasible on ordinary personal hardware under the investigated conditions.** The historical Java, native-library, resident-process and graphical proofs establish concrete engineering foundations.

**Fifth, AI-assisted development can contribute substantive engineering knowledge while introducing distinctive continuity problems.** The project provides grounded evidence of both productive collaboration and consequential development failures.

**Sixth, the resulting application provides a foundation for continued experimentation.** Its value is not restricted to the particular assistance functionality completed during the TFG.

## 5. What the investigation does not establish

The evidence does not justify claiming that:

- Small local models can generally replace frontier models.
- Every computational composition improves accuracy or reduces cost.
- escorIA has achieved general autonomous intelligence.
- Every historical feasibility proof corresponds to a completed application feature.
- All originally proposed experimental comparisons were conducted exactly as specified.
- AI collaboration produced a measured net productivity improvement.
- Every accepted architectural decision has already been completely implemented and verified.
- The current computational repertoire constitutes a completed research achievement.

These limitations define the appropriate scope of the conclusions.

They do not invalidate the substantial research and engineering work recovered.

---

## 6. Available material for the final memòria

We now possess enough material to develop a technically substantial and academically coherent final report.

| Potential report dimension | Available research foundation |
|---|---|
| Motivation and problem formulation | PAC0, PAC1 and investigation D |
| Intellectual and technological antecedents | AAAAT, MADRE and original research sources |
| Computational research | Investigation A |
| Experimental results | Investigations A and E |
| Product conception | Investigation D |
| Architecture and engineering rationale | Investigations B and D |
| Development process | Chronological diary |
| Technical difficulties and their resolution | Investigations B and C |
| AI-assisted methodology | Investigation C |
| Evaluation and limitations | Investigations A, B and E |
| Discussion and conclusions | Consolidated findings across all investigations |
| Future research | Established computational opportunities and unfinished product directions |

This is a material inventory, not a proposed table of contents.

The eventual academic structure should be determined separately according to the actual assessment requirements, the desired narrative and the completed application.

---

## 7. Remaining work outside this historical investigation

The historical research can now be closed without requiring exhaustive archaeological recovery of every development artifact.

Three activities remain distinct from it.

| Activity | Purpose |
|---|---|
| Final application verification | Establish exactly what the delivered version accomplishes. |
| Academic synthesis | Transform the recovered knowledge into a coherent memòria aligned with the assessment requirements. |
| Selective evidence retrieval | Recover particular diffs, figures, records or experimental details when needed to support a specific report claim. |

The last activity should be driven by the needs of the report rather than by an obligation to reconstruct every historical artifact.

The research already contains sufficient substance to begin academic synthesis.

---

## Final assessment

What initially appeared to be a large and difficult-to-reconstruct development history has yielded a coherent body of computational, technological and methodological knowledge.

The discarded implementations are part of that history, but they are not its defining contribution.

The defining contribution is the knowledge obtained through investigating computational possibilities, engineering their realization, identifying inappropriate approaches and progressively establishing a personal application consistent with the original research direction.

**The TFG has considerably more substantive material than a conventional implementation report would reveal.** It contains an exploratory computational investigation, a software engineering realization, an evolving product conception and a documented experience of multi-provider AI-assisted engineering.

The next academic challenge is selecting and communicating that material effectively, rather than accumulating further evidence indiscriminately.

**Research status: closed.**

**Scope and limitations:** This closure consolidates the GitHub evidence retrieved throughout the preceding investigation increments. No new repository retrieval was performed in this final response. The architectural rationale tables, contribution classification and consolidated conclusions are my analytical synthesis, not newly accepted specifications. Historical coverage is substantial but not proven exhaustive, the original October experimental corpus was not independently recovered, and final application acceptance remains separate from this research. No experiments were rerun, no unsupported aggregate performance metrics were calculated, and no repository changes were made.

