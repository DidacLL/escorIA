# **escorIA \- Stakeholder Interview Log**

Direct interview between the product stakeholder (owner of the product idea) and Instinct (PM peer). Answers are the stakeholder's natural-language responses expressed in clean structured wording, without added interpretation.

# **Session 1 \- 20 November 2026 (WhatsApp)**

## **Capability names**

Q: How do compare(), choose(), reformulate() and extract() relate to the six capabilities described in the repo? Are those different levels, or is that catalogue itself part of the drift?

Reference given during the interview \- the six capability labels in documentation/ARCHITECTURE.md, section 4 (the catalogue also appears in documentation/tex/architecture/InformeDissenyEscorIA.tex):

1\. Bounded Interpretation  
2\. Semantic Association  
3\. Information Extraction  
4\. Contextual Judgment  
5\. Conversational Expression  
6\. Textual Reformulation

A: The four names refer to the same capabilities, in natural language (numbering follows the catalogue above):  
1\. compare  
2\. choose  
3\. extract  
6\. reformulate

In conversation the stakeholder refers to capabilities in natural language, not by the literal architecture labels.

## **Operations and routines**

Q: Do you envisage adding an operation by changing and rebuilding escorIA, or loading it separately into the existing application? That affects whether we need an extension boundary at all.

A: Operations are built into the application. Routines are created at runtime.

Q: Does a routine only combine operations, or can it also retain values of its own between runs?

A: Everything is saved; saved results are what allows chaining operations to obtain usable results. Simplicity is a standing design criterion; no plug-in boilerplate.

## **compare() implementation**

Q: For compare(), how do you intend to relate an expression to the known alternatives? Is there an approach you've already investigated that I should be following?

A: Not known yet. This is an implementation detail, completely unrelated to the architecture: the system basis should exist independently of which operations are finally implemented.

## **Choosing an action (choose and extract)**

Q: In a concrete case like comparing "open Firefox" with a list of available actions, is the useful result a selected action, or the similarities that choose would then use?

A: That case is choose, not compare: selecting an option. Tiny models are already capable of that semantic match.  
One possible implementation: an intention reader runs choose twice, once for the action (open, close, save, search) and once for the subject.  
Another possible implementation: extract() first, from rougher input (for example "please escorIA could you open the Firefox browser?"), extracting the action field and the subject field, then sending both to choose.  
Both implementations could coexist in escorIA.

Q: Would the two routes be two routines built from the available choose and extract operations?

A: Yes. Different implementations of the same operation families could also coexist.

## **Implementations of an operation**

## 

A compare could be a regex or an LLM; in between, BERTs or embeddings. Capabilities are incremental depending on the available resources. The final user might see something like "intelligence" or some friendlier abstraction.

Front-end refinement is Stage 2\.

Q: For Stage 1, do you want implementation choice to be explicit, or should escorIA choose based on available resources?

A: Both. The user chooses among what is available: at some point they can either force a particular available implementation, or set a preference and let escorIA decide. There is no reason to restrict the user to an escorIA-decided resource: the machine belongs to its owner, who is the maximum authority, not an adversary. This principle applies elsewhere too.

Q: If the forced implementation exhausts memory or fails, should escorIA report that failure and leave the choice with the owner, rather than silently substitute another implementation?

A: That would bloat the owner. The owner should not have to be a childcarer of escorIA.

Q: What would you want escorIA to handle automatically if the chosen implementation fails?

A: escorIA is inspectable at any point. A failed execution could be repeated autonomously, with the advanced dashboard offering the option to modify it. A wrong fact or result is not a failure: escorIA does not own intelligence and cannot know whether a response is correct.

Q: When you say everything is inspectable, does that include the intermediate results between operations in a routine?

A: If it exists, why not: everything should be inspectable and editable, in a less prominent place without filling the whole dashboard or taking too much effort on it. More broadly, escorIA does not certify any kind of correctness, authority or integrity: it works at a lower level than those semantic concerns.

## **Saved results and data**

Q: For that lower-level basis, what does escorIA need to know about a saved result so another operation can use it? Does each operation handle the stored data it receives, or does escorIA provide a common way to describe that data?

A: escorIA knows nothing. It cannot provide a way to describe all future implementable capabilities: multimodal, voice, whatever comes.

Q: A concrete example: extract saves the action and the subject from a sentence. How would you connect those saved values to the two choose operations when creating that routine?

A: Simply as console pipes, as a tentative mental model \- this could be wrong.

Q: In the extract example, would extract produce action and subject as separate outputs to connect, or one output that the next operation reads?

A: Open question under exploration. If extract returns a formatted output used by the next routine, and the routine has to send field 1 to routine A and field 2 to routine B, the routine would have to code that specific behavior, which would violate the composable nature of routines. Tentative supposition: a minimal contract for each operation family may be needed.

Q: For extract, would named output fields, such as action and subject, give you enough to make those connections?

A: Operation families are the generalization: a choose will always return the same format, an integer with the number of the selected option; an extractor will return a list of items, and so on.

Q: For the action-and-subject example, how would the routine distinguish the two items in extract's list: by their position or by a label?

A: Foreach: iterate over the items, rather than distinguishing them by position or label.

Q: Would foreach itself be an operation that receives the list and the operation or routine to apply?

A: Not known yet.

Q: How would each choose obtain the appropriate options?

A: Obtaining the relevant options is an operation.

Q: How would you describe what it receives and what it returns?

A: It receives a wide list and a target, and returns a shorter list of values related to the target.

Q: Could you give me a concrete target for narrowing the list in the Firefox example?

A: The wide list is all known executables and files that could be opened. The target is "could you open the Firefox browser?" The shorter list could include all browsers, maybe the firewall, or a file called theFireFoxLegend.pdf.

## **Selector candidate-set size**

Selector models are good with sets of roughly 4 to 6 possible responses.

The narrowing and selection approach was already discussed and is considered sound, but it needs to be tested; that is why a solid architecture is needed. The current target is that solid architecture, not further investigation of the algorithms. Policy questions, such as when a deferred result is worth bringing back, are premature before the operations and the basis to run them exist.

## **Core and frontend**

Q: If you close the frontend while a routine is running, should the core keep running it independently?

A: Yes. This was already established, not a new decision.

Q: If a routine needs to ask you something while the frontend is closed, what should happen?

A: It depends on allowing notifications or whatever; that detail is not a concern yet. The aim is to improve results by delaying results and avoiding the latency limitation, so stopping routines just because the owner closes one of its UIs would not make sense.

## **Routine representation**

Q: How do you picture a routine being represented so the core can run it?

A: A list of operations, with pure OOP relations, is the initial picture. The graph is an active alternative: adding the complexity to the routine representation instead of a complex conditional-as-operation. If the odd conditional operation is dropped, the graph is needed; a graph might also solve much of the other composable-behavior gaps.

Q: Would an arrow in the graph mean "run this operation next", "pass this result to that input", or both?

A: It might depend on the operation. Not known yet; a genuine unresolved design gap.

Q: Should the routine distinguish "B uses A's result" from "after A, run B rather than C"?

A: Agreed: branching and passing outputs are different things. But the aim is to avoid complexity.

Each example can be figured out; the problem is the incremental complexity that accumulates across them.

Another uncovered case: the same operation might deliver different output fields to two different operation instances, and sending both fields would be confusing for the models. If the destinations are two different operations rather than the same operation twice, foreach is not enough. This is a loophole.

An alternative under consideration: eliminate that complexity by allowing scripting in routines with simple OOP concepts, in Java. Clarified idea: scripting the flow logic through the UI, over OO objects and values managed internally and identified by qualified name, resolved and built at runtime with reflection. This is not compiling, building or importing standalone executable routines. Reflection might be resource-expensive, but the owner will not be defining routines very often. The original portability idea remains: updatable, expandable, and import/exportable. Imported code is trusted: the responsibility belongs to the owner, on their own machine.

A possible UI for the scripting: dropdown menus, with the VoiceMacro editor and IFTTT as examples of a simple yet powerful interaction.

A routine is itself an operation, not a wrapper around operations. Already clear and basic: routines could compose other routines, used from another routine in the same way as a built-in operation.

## **Project framing**

escorIA is an open-source project to allow low-resource computers to use AI technology (AI as the science, not LLMs). It can provide an experimental playground: faulty results with tiny models are acceptable, and benchmarks can be run later to find the best algorithms.  
All of that needs a solid basis to be built over. The framing should allow all that experimentation and, why not, fun: old free software used to be fun.  
