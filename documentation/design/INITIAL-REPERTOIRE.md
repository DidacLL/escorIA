# Initial Stage 1 repertoire

Stage 1 establishes a useful modular basis for Stage 2, not a closed catalogue of every function a personal assistant could perform. The architecture must work independently of the selected repertoire. Operations expose specific useful contributions; ordinary Java code and libraries remain available directly to Routines and built-ins.

The original functional and computational investigations identified a broad range of possibilities. Their methods, illustrative use cases and research candidates are not obligations to create separate Operations, public types or configuration workflows.

## Selected initial capabilities

| Contribution | Initial concrete approach and purpose |
|---|---|
| Compare text | Edit-distance similarity and compatible encoder similarity, providing different evidence for correspondence. |
| Represent text | Reusable lexical terms and dense embeddings where repeated computation benefits; representations are ordinary values with compatible consumers. |
| Retrieve | Obtain relevant original items from supplied material using lexical or compatible semantic relevance. |
| Rank | Order alternatives by meaningful evidence; reuse the actual relevance computation where appropriate. Ordinary sorting, limiting and filtering are code, not additional mandatory Operations. |
| Choose | Resolve an original alternative from a supplied description using lexical/semantic evidence; distinguish obtaining options from selecting among them. Try additional discriminative techniques only for their actual useful contribution. |
| Judge evidence | Specialized entailment scores with a suitable classifier; ordinary explicit conditions are Java expressions. A semantic verdict is not a truth certificate. |
| Extract information | Extractive answer-span computation over supplied text. Patterns and field parsing are ordinary code when the caller already knows how to locate the value. |
| Classify | Nearest labelled examples and naive Bayes; prepared counts can be reused where useful. |
| Summarize | Sentence selection using lexical or semantic evidence. Other compression and wording techniques can be added independently when they actually contribute. |
| Generate text | A directly callable plain-text generation capability using an optional compatible linguistic resource and caller-supplied prompt. |
| Reformulate | Express supplied information for a different purpose. A suitable linguistic computation and ordinary code may contribute; neither direct generation alone nor a named regex-policy workflow establishes this contribution. No separate unsubstantiated method is a delivery obligation. |
| Estimate | Mean and median as interchangeable simple numerical baselines; prepared statistics when reuse provides a real benefit. |
| Match / allocate | Weighted one-to-one matching and a simple feasible allocation algorithm; exact keys, explicit conditions and placement application are ordinary code. |
| Identify edits | A line-diff algorithm locating changes between supplied versions. |
| Recognize image text / speech | Tesseract OCR and Vosk recorded-speech recognition, using compatible configured resources. |
| Acquire structured document content | Focused PDF/DOCX extraction or page rendering where a reusable acquisition capability is useful; no file API parallel to the JDK. |
| Interact with owner | Obtain a response through the resident application's owner interaction. |

The initial selection is intentionally modest, but the contributions and implementations remain expandable. Some are deterministic, others statistical or use specialized or generative resources. The optional generator is not the basis of any other capability. The installation operates without any LLM. A model does not generate application serialization, identities, effects or software decisions by default. Software uses its actual computational outputs and does ordinary composition.

There is no required Operation count, no fixed number of alternatives per family and no obligation to expose intermediate helpers. The [domain notes](operations/README.md) give the initial engineering choices. They are not another product requirements catalogue. Add a concrete implementation when it makes a useful independent contribution or supports a meaningful comparison; do not make a new exposed callable merely to complete a table.

## Ordinary functionality

File discovery, reading/writing/moving/copying files, parsing known formats, standard image loading, clipboard access, process execution, opening paths and URIs, ordinary system queries, string replacement, formatting, arithmetic conditions and data retention use existing Java or library facilities directly. A nontrivial platform integration can have a focused ordinary helper. An owner can expose any useful composition as a Routine without a new built-in or framework. Expose a conventional capability as a built-in Operation only where it has independent value at escorIA's callable boundary. Owner interaction is a specific application facility, not justification for general wrappers.

The selected computational repertoire is the basis for ordinary implementation and experimentation, not a guarantee of effectiveness or a restriction on future functionality. Resource compatibility and semantic quality are empirical properties of a method and configuration.
