# Dashboard — owner experience and activity

Contribution to [Plan #51](https://github.com/DidacLL/escorIA/pull/51), [issue #52](https://github.com/DidacLL/escorIA/issues/52). Design at `0d6adcc`; integration with the invocation/inspection and configuration contributions remains for the Plan. Sources: [Product](../../../../documentation/PRODUCT.md), [Product map](../../../../documentation/PRODUCT-MAP.md), [Architecture](../../../../documentation/ARCHITECTURE.md), [Stage 1](../../../../STAGE-1.md), [application technical design](../../../../documentation/design/APPLICATION-TECHNICAL.md), [callable technical design](../../../../documentation/design/CALLABLES-TECHNICAL.md) and [Operation designs](../../../../documentation/design/operations/README.md).

## 1. Application experience

Opening escorIA should let the owner do something useful immediately, see what the application is doing, and return to what it has done. The owner need not first understand the Operation model. The same application must let an engineer change that functionality and investigate its actual behaviour.

Use a single JavaFX dashboard window with a small persistent navigation area, a working area and a connection/interaction indicator. The following destinations arise from different owner tasks:

| Destination | Owner's task | Presentation |
|---|---|---|
| Home | Use a known action, find another one, see what needs attention or has happened | Preferred actions, searchable access to all callable functionality, pending questions, ongoing work and recent outcomes. |
| Activity | Find work from any frontend or earlier session and understand its outcome | Current executions, recent/historical records, and the shared execution inspector. |
| Configuration | Change what the application uses or what a Routine does | Editable application information, settings, implementation preferences, saved Routine definitions and callable documentation, as designed in #55. |
| Playground | Try functionality, change inputs or techniques and compare results | Invocation and inspection components with an experimental working area, as designed in #53. |

Home is the initial destination on a successful attachment. Activity is an expanded view of Home's work summaries, not a second execution facility. It can be opened from the work summary, the current result or the navigation. Finding an Operation on Home opens the same invocation component used by the Playground; a single ordinary call need not become an experiment. Configuration and Playground can directly open a particular callable or Routine where appropriate. The persistent connection and pending-question indicator is visible in all destinations.

Ordinary action controls use useful names (e.g. Open a file, Read clipboard text, or the owner's own Routine name). Show a short statement of the action and ask for the inputs it needs. Expose identifiers, Java types and implementation details on request and where they distinguish otherwise ambiguous choices. Do not equate an available Operation with a preconfigured everyday action: some require a fairly technical input. The owner can still find and use them. No mandatory command parser, conversation surface, background trigger or selection/context capture is implied by the welcome view. A conversation Routine, if added, is accessible like other functionality.

### Home

Illustrative layout, with hypothetical work and saved preferences rather than default shipped Routines:

```text
escorIA                                     Core connected   Questions (1)
Home | Activity | Configuration | Playground

What would you like to do?
[ Find functionality by name or purpose ...                  ]

Preferred actions                                [Edit]
  Open a file             Read clipboard text
  My document Routine     [Find more functionality]

Needs an answer
  My document Routine • Which directory should I use?        [Answer]

Ongoing work
  My document Routine     Waiting for answer                 [Details]
  Obtain document text   Running since 14:02                 [Details]

Recent outcomes                                             [All activity]
  Open a file            Dispatch reported: C:/Notes/a.pdf    [Details]
  Read clipboard text    Returned text                        [View result]
  Obtain document text   Failed: file not accessible         [Details]

Open a selected action or result in the main working area.
```

Search uses names and descriptions of available callable descriptors, with identifier fallback; literal case-insensitive filtering suffices. Show matching entries even if they are not preferred. Use #53's discovery controls to differentiate compatible implementations and select one where needed. Search is not an executable natural-language instruction. An empty search can browse available functionality. Display no-match, loading and query-failure states explicitly.

The preferred action list is an owner-edited, ordered list of references to currently callable functionality, not a new Operation type. The owner can add/remove/reorder an entry from Home or from discovery. On first use, show an empty preferred section with a clear link to discovery rather than inventing favourites or starting a tutorial. A preference for an implementation and a preferred action on Home are different things: invocation still resolves the selected callable/implementation under its actual contract. Pins use stable Operation IDs (including installed Routine IDs); no saved arbitrary argument template is required. If a pinned Routine is no longer callable or a pinned implementation is absent, keep its reference visible as unavailable, with a way to remove it and, for an editable Routine, open its configuration. Do not execute a similarly named replacement.

Persist the ordered list as a small dashboard-specific settings file in the user's application-data directory, using ordinary atomic replacement. This is presentation preference, not core behavioural configuration; no IPC or new store is required. Read at startup and when revisiting the editor if another dashboard may have changed it. Apply edits to the latest file contents; simultaneous edits need not provide real-time synchronization. If saving fails, show the error and keep the last saved list. Integrate with #55 if it provides an appropriate existing settings representation. Names and descriptions are sourced from callable discovery, not guessed from historical records.

Application information on Home consists initially of attachment state and work summaries; Configuration is the place to see/manage actual application settings and retained data. Avoid live CPU/GPU charts or polling system Operations simply to populate Home. The owner may run the actual system-observation Operation when desired. Resource/model availability is shown where relevant to the selected implementation and known by the core; do not infer availability from an arbitrary machine specification.

## 2. Invoke, receive and return to work

From Home, selecting an available action opens an invocation area in the working region. It shows the callable's purpose, applicable inputs and explicit Run action. The component from #53 supplies typed controls, conversions, implementation choice, result rendering and inspection. The owner supplies a file, text, choice, record or other supported input; explicit available context can be used if the particular input supports it. Closing this area is navigation, not cancellation.

Example: Open a file selects `computer.file.open`. The control supplies an absolute Path as a JSON string (a file/directory picker and editable path are suitable). Run sends:

```json
{"kind":"request","id":"r1","method":"operation.invoke","params":{"operationId":"computer.file.open","arguments":{"input":"C:/Notes/a.pdf"}}}
```

On acceptance, use the returned execution ID in the current core session. The invocation area displays progress as known (running, awaiting an answer, or completed), and Home/Activity includes that same execution. On completion, show the actual DispatchReceipt target and reported dispatch effect; for example, "Open requested for C:/Notes/a.pdf", not "PDF opened successfully". For a read-text action, present returned text using the shared result renderer. The owner can continue using other functionality while a result is pending; a completion never navigates the owner away from Configuration or Playground.

If an Operation's output is naturally a list, text, structured evidence, image or numerical result, the area shows the appropriate result presentation, not an artificial chat message. Actual result/representation limits apply. An Operation-specific choice returned as a value is a result, not a pending owner interaction. A Routine can use the owner-input Operation if it needs an answer to continue.

A result has a path to inspect the execution; an existing Activity record can reopen its result and inspection without rerunning anything. A new invocation from that callable (or a new experiment with it) uses the current callable definition and editable inputs. If the original implementation is no longer available, state that rather than silently choosing a replacement. A previous argument representation is not necessarily a re-invocable exact input; #53 determines which values can actually be copied into an editor. Never automatically repeat a call with effects.

## 3. Activity and outcomes

Show top-level invocations as rows; nested calls belong to the shared inspector, not separate unrelated activity entries. The execution owner is the core, so include work initiated by other frontends and work continuing while detached. Activity presents two sections, current work and recorded work (newest first). Home displays the current summary and a compact recent subset (initially five recorded outcomes, with All activity to expand). If many active calls exist, show a count and a path to the complete current list. Activity provides a name/ID filter and a failure filter, plus Load older for the retained records; query more rather than read the entire log into the UI. Do not require a separate dashboard history or duplicate execution storage.

Example Activity:

```text
Activity                                  [Find by callable name or ID]
Current work
  Started    Functionality               State
  14:02      My document Routine         Waiting for owner    [Answer] [Inspect]
  14:05      Obtain document text        Running              [Inspect]

Recorded work                             [All outcomes v] [Refresh]
  14:01      Read clipboard text         Returned text        [Result] [Inspect]
  13:58      Open a file                  Dispatch reported    [Result] [Inspect]
  13:50      Obtain document text        Call failed           [Inspect]
  Yesterday  My document Routine         No recorded end      [Inspect]
                                                          [Load older]
```

Each row identifies the callable and, when applicable, the actual implementation; show start time, end time or observed duration when known, and an outcome/state summary. Use elapsed duration from the recorded measurement for completed calls; do not infer percentage complete, remaining duration, semantic progress or a definitive failure cause from elapsed time. The name of a removed callable can fall back to its recorded identity. The state derives from authoritative current execution information, root call observations and pending questions, not frontend-owned lifecycle state.

| Evidence | Owner-visible summary |
|---|---|
| Invocation accepted; current core reports execution in progress | Running (or starting if the core has not recorded call entry yet). |
| One or more pending interactions associated with a live execution | Waiting for owner / N questions. A Routine may still have other work proceeding; this label means at least one call needs an answer, not that every call is blocked. |
| Root call returned a result | Returned / actual concise Operation-specific outcome, where supported. |
| Root call threw a failure | Call failed; show the recorded failure message or type and link to nested details. |
| A nested call threw and the root returned | Root returned; the inspector preserves the failed call. Do not claim that the entire Routine failed or succeeded semantically. |
| Historical call entry but no recorded end, from a core session no longer live | No recorded end (previous session); show available observations, not Running, a guessed failure or a resumed call. |
| Current connection lost | State last observed at time X; not current. A missing event or disconnected socket cannot establish completion. |

The summary should distinguish successful invocation transport from returned computational result and distinguish either from desired real-world outcome. For example, `computer.program.run` returning EXITED with exitCode 2 is a returned ProgramResult with a nonzero program exit, not an IPC or necessarily Java call failure. TIMED_OUT with processAliveAtReturn true reports those facts. The shared renderer shows captured stdout/stderr and their completeness/truncation flags. For a discovery result with incompleteSources, identify the partial catalogue rather than imply an exhaustive list. A chooser returning no selection is an ordinary contract outcome, not a thrown failure. The Activity failure filter selects recorded root call failures; Operation-specific adverse results remain searchable/viewable as their actual results. The owner need not review or acknowledge routine completions or failures. Unrelated calls remain available.

Use an inline outcome area for a call just started by the owner; Home's recent list and the connection/interaction indicator support later discovery without a modal flood. Failure presentation is local to the relevant action or row, including a concise message and an inspection affordance. A request error before execution (invalid input, unavailable ID, malformed request) stays with the relevant control: preserve editable input, explain the core error and allow correction. It is not a fabricated execution record. A lost connection before acknowledgement means the request outcome is unknown, not rejected. Reattach and inspect current/recorded work before deliberately issuing a new call; never automatically resend invocation.

### Three different kinds of information

| Information | What the owner can do with it |
|---|---|
| Live execution / pending question | Observe or answer it through the current core. It has no durable completion handle after core termination. |
| Retained inspection records | View observed inputs, outputs, timings, reported effects and failure details through the inspector, including older sessions. An inspection representation may be partial; it is not editable input or the authoritative current content of a file. |
| Information explicitly retained by functionality | Open/edit the actual data using its appropriate representation and configuration/access path, or use ordinary file Operations. A later Routine can read the retained data independently of Activity. |

For example, a Routine obtains document text and writes an index to an owner-selected file. The inspector can display its observed `files.write-text` input, returned destination and reported effect. The Activity row's result is not the index itself. The owner can open the actual file with the appropriate file/Configuration interaction; a later Routine can call `files.read-text` on that path. The earlier inspection record does not update when the file is edited. Do not fabricate an association between later executions and earlier ones simply because paths or values match.

## 4. Owner questions

Questions must remain accessible while the owner works elsewhere in the dashboard. Use an always-visible Questions indicator with count, a list in Home and an Answer link on the corresponding live Activity row. Selecting any of these opens the same nonmodal question area. Show requesting callable, prompt exactly as supplied, and the context of its originating top-level execution with an optional link to inspection. Several outstanding questions are independently selectable; no first-in queue forcing unrelated work to wait. New question arrival updates the indicator and list without moving focus or closing the owner's current work.

The actual initial owner-input contract is `owner.ask` with `String` reply. Display the prompt as readable multiline text and a text input (empty string is valid); Send is explicit. For `owner.choose`, the existing Routine formats numbered alternatives in its prompt and calls owner.ask. Preserve the numbering and duplicates; do not parse the prompt into an inferred structured-choice protocol. The owner can enter the indicated number, including 0 for no selection. Malformed choice text is handled by the Routine's defined single-answer contract, not universal frontend validation or reprompting.

```text
Question from My document Routine > owner.ask
Which directory should I use?
[ C:/Notes                                      ]
[Send answer]                              [Inspect requesting call]
```

Fetch current questions with `interaction.pending`. The selected interaction is identified by its session and interaction ID, not by its prompt or the last invocation. Submit `interaction.reply` with `interactionId` and the actual string `answer`. While sending, disable duplicate submissions for that question only. On acknowledged acceptance, refresh pending and execution information; acknowledgement means delivery accepted, not Routine completion. If invalid, keep the question and entered answer with the core message. If another frontend answered first, refresh and report that the question is no longer pending. If delivery was uncertain due to detachment, refresh on reattachment; never silently resend a reply or send it to a new session. Dismissing the presentation or closing the dashboard is not an answer.

## 5. Start, attach, detach and restart

On launching the dashboard, present the application shell with an explicit connection state. Use the existing launcher/descriptor/lock/handshake sequence in APPLICATION-TECHNICAL; do not start a separate local core simply because the welcome query is slow.

| Condition | Presentation and action |
|---|---|
| Connecting to an existing endpoint | Show Connecting to core; perform attachment off the JavaFX thread. |
| No responsive endpoint and instance lock free | Show Starting core while the independent launcher starts and announces its endpoint. |
| Lock held but endpoint not yet responding | Show Waiting for existing core; follow the accepted attachment path. On failure show actual error and Retry, with owner-controlled stop/restart guidance. |
| Compatible handshake | Show Connected; query available callable descriptors, execution summaries and pending questions. Display each when ready; a query failure has its own Retry, not a fabricated empty list. |
| Live incompatible core / authentication or attachment error | Explain the attachment failure; offer Retry and guidance to stop the existing core and launch compatible software. Never kill or launch another core automatically. |
| Connection lost | Mark state and any displayed live information as disconnected/last observed. Disable new core-dependent invocation, replies and changes; preserve editable local input where practicable. Offer Reconnect. A query retry does not repeat a prior invocation or edit. |
| Window closed | Detach only; close dashboard connection/process, not the resident core. On reopening, load current state instead of replaying missed events. |

A small persistent status label communicates the difference between Connected, Connecting/Starting and Disconnected. When attached, closing the window needs no execution confirmation: work and pending questions stay in the core. A concise explanation on Home while there is active work ("Work continues if you close this window") makes the behaviour discoverable. Unsaved Routine edits are a separate editing concern.

Provide an explicit Stop core action in the connection area, distinct from closing the dashboard. Before an intentional stop, show that active calls and pending questions in this core will end; saved information and inspection records survive, no automatic continuation. Show actual current counts if known, not a promise that they cannot change. Require a deliberate confirmation because this is an application-lifetime action, not approval of individual Operations. On compatible connection, a minimal core stop request would support this directly (see integration below); ordinary owner-controlled OS termination remains the accepted fallback, especially for a core with which handshake is impossible. Do not expose a force-kill or guess a PID from the descriptor. Once stopped, show Core stopped and Start core/Attach. If a restart is requested for saved Routine activation, #55 can reuse this path; the activation outcome is re-queried from the core, not assumed from successful attachment.

Representative detached journey: start a saved Routine which reads documents and explicitly retains results; close Home while it runs; reopen the dashboard later. If the same core session is live, refresh its work and pending questions. A question may have arisen while no frontend was attached; answer it from Home and see the originating execution's returned result when it finishes. If the core was stopped, attach to the new session, display retained inspection records under Activity with previous-session identity, and use only explicitly saved information in subsequent work. An earlier uncompleted record cannot be answered or resumed.

## 6. Frontend responsibilities and core exchanges

Use a JavaFX shell with reusable working-area views, an IPC client and a small shared view model for connection, callable descriptors, current/recent execution summaries and pending interactions. Views render these values and submit user actions through the client. The core is the only source of execution truth; this view model is a disposable presentation cache, not a scheduler, execution manager or retained information catalogue. Home and Activity use the same summary-row and question components; #53 supplies invocation, outcome and detailed inspection components; #55 supplies configuration/editors. Opening a destination passes a stable callable, execution or Routine identity as applicable rather than copying its underlying data into another subsystem.

| Interaction | Existing core exchange | Presentation consequence |
|---|---|---|
| Attach or reconnect | hello, then operation.list, execution.list, interaction.pending | Establish session, replace live data, load the available actions and work. |
| Find and select a callable | operation.list, filter locally | Available definitions and relevant callable metadata; saved but uninstalled Routine source is reached through Configuration. |
| Start work | operation.invoke with arguments.input and optional implementation | Use the returned executionId; render acknowledgement separately from completion. |
| Inspect or return to an outcome | execution.list, execution.inspect | Summary rows and actual root/nested observations through shared inspector. |
| Receive changes | execution.changed, interaction.requested | Refresh affected queries. Event data is advisory, never the only record. |
| Answer | interaction.pending, interaction.reply | Correlate with the exact current question; refresh affected work after acknowledgement. |
| Edit or activate | routine.get, routine.save and the selected activation path; configuration exchanges from #55 | Return to callable discovery after effective changes, not on the assumption that saving implies installation. |
| Close or lose connection | Close socket / reconnect and hello | No execution cancellation or automatic retransmission. |

All IPC runs off the JavaFX application thread. Apply presentation updates on the FX thread. On connection changes discard responses associated with an old connection/session; for snapshot refreshes coalesce notifications while a query is in flight, then query again if dirty. An execution or question can change between the initial queries; query again on the corresponding event, on view entry or explicit Refresh. After reconnect, query everything current regardless of remembered event IDs. Bound listing requests and inspection detail to the view's needs; no periodic full log reload. Keep a last-observed label for data shown disconnected.

### Integration decisions needed from the owning contracts

These are proposed concrete additions/clarifications only where existing messages do not specify sufficient data for the design; they do not amend the accepted documents in this contribution.

- Callable descriptions: `operation.list` already exposes descriptor/metadata. Include an owner-facing name and concise purpose for discovery (Routine name from its declaration/configuration), falling back to the stable ID where absent. #53 and #55 should reconcile how this metadata is supplied and edited. Do not require a taxonomy or semantic search service.
- Listing/inspection: define `execution.list` filters for current work and retained records (bounded page, newest first; optional identity/name and recorded root-failure filter). A row needs core session ID, execution ID, root callable and actual implementation where applicable, available start/end and duration, current-versus-recorded status and root outcome kind/failure summary. Use existing root observations and live execution information, not separate persistent summaries. `interaction.pending` already supplies execution/call association; the dashboard joins that with current rows. Use session ID plus execution ID to address historical inspection and distinguish identical execution IDs across restarts. `execution.inspect` must resolve that pair from retained logs and include live state only for the current matching session. If a concise result cannot be obtained economically from the root record, show Returned and open the result renderer on demand; do not load large observations into every summary row.
- Core stop: the accepted process design allows an explicit owner stop but does not name an IPC method. Propose a compatible authenticated `core.stop` request for the deliberate Stop core control, with acknowledgement before planned endpoint closure where possible. It asks the existing process to exit and perform ordinary clean shutdown, not to recover or drain indefinite work. If the acknowledgement is lost, check attachment/lock outcome instead of asserting success. If this request is not selected, use the accepted owner-controlled OS stop/restart path and do not provide an inert button. Align with the activation strategy in #55; no additional process manager.
- Availability/activation: discovery after a configuration change or activation must reflect the current callable definition. Whether resource eligibility is exposed as additional descriptor information or just invocation failures depends on the selected implementation/contract; Home cannot invent eligibility or make probes with side effects. A distinct implementation preference is not a Home pin.

No additional persistent activity state, inbox store, generic progress protocol, cancellation method or autonomous activation mechanism is needed for these interactions. The initial text owner-input contract suffices.

## 7. Integration verification scenarios

Verify these against the actual dashboard and core when implemented. They are functional design checks, not tests run here.

| Owner journey | Expected observable behaviour |
|---|---|
| First attachment, then choose a real built-in by name and add it to Home | Available callable and applicable inputs are understandable; pin survives dashboard restart; ordinary action uses the common invocation component. An unavailable pin remains distinguishable from a valid replacement. |
| Start `computer.file.open` on a fixture path, and run a program returning nonzero | The first reports dispatch, not successful target application use; the second displays the real program outcome and captured flags. Both are inspectable independently of the initiating view. Invalid input produces no execution row. |
| Start a Routine that waits for owner.ask; leave it, execute another Operation, close dashboard, reopen and answer | Pending question is visible on Home and from Activity; exact reply reaches originating call; unrelated work finishes. A second frontend's stale reply cannot be redirected. |
| Run a document Routine that writes a retained index, then open a separate Routine that reads it | Activity shows the original observations; the later run reads the actual file, including edits made between executions. No automatic replay or cross-execution data binding. |
| Reconnect after several completions; open Activity then historical details | Current and historical work are distinguishable; missed events are not necessary; nested calls and reported effects are accessible with correct session/execution identity. |
| Lose connection during invocation; stop and restart while a question is pending | Ambiguous submission is not silently retried; old observations remain inspectable; the old interaction cannot receive a new answer. An incompatible live core does not cause duplicate launch. |
| Leave Home for Configuration, activate a Routine, then find it and open Playground | Common callable identity links configuration to invocation; saved-but-uninstalled source is not presented as callable. Invocation/inspection stay consistent across ordinary and experimental use. |

Verify ordinary keyboard navigation and readable text/controls in the integrated JavaFX window. No special widget library or runtime proof is required by this contribution; implementation must still exercise the selected JavaFX controls, process behaviour and actual IPC responses on the target Windows installation.
