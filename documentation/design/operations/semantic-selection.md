# Semantic computation

Use useful functional contracts, not method names or a model's input/output format as the public abstraction. Initial implementations are selected for complementary computational value. Use ordinary Java to narrow candidates, retain identity, compare values, sort, filter and construct results.

## Comparison, representation and relevance

Text similarity compares two supplied strings and returns a numerical similarity with a documented meaning (larger means more similar). Edit distance and encoder similarity are useful alternatives. Do not equate exact equality with semantic equivalence or assume scores from unrelated measures are calibrated.

Reusable lexical terms and dense vectors can be exposed as ordinary collection/array values when preparation is useful. A compatible encoder implementation may require particular preprocessing; that is its own method/resource concern. Do not put an E5 model name, fixed dimension, query/passage role or token capacity into a general representation or family type. Compatible consumers must use the corresponding preparation and dimensions; the caller can retain ordinary vectors or terms, without a provenance system.

Relevance over a supplied collection uses lexical overlap or compatible encoder similarity. Return ordered original positions (and meaningful scores when useful); the caller retains the original objects. Retrieval selects relevant positions, ranking orders alternatives. Where the difference is only ordinary filtering/sorting, use a helper or Routine rather than duplicate the algorithm as mandatory built-ins. Initial lexical and dense methods can share their actual computational helper without a generic inference layer. Prepared representations allow computation to be reused, not another storage subsystem.

## Choice and evidence

A chooser selects among supplied alternatives for a supplied description or criterion and returns the original option position, or no choice. A basic lexical or semantic chooser resolves descriptions using the actual evidence. Distinct choice problems may warrant distinct contracts; an implementation must not silently redefine a relative criterion as an independent yes/no condition. Do not introduce a required named rule registry or interpret a criterion as a configuration lookup key. Caller-supplied exact mappings and explicit numerical conditions are ordinary code. Specialized scoring or direct model probabilities can provide evidence where their actual computation is useful; do not assume a small model will execute an instruction to choose a label.

Evidence judgment assesses the supplied claim against supplied evidence. A suitable entailment classifier supplies scores for support, contradiction and uncertainty; Java interprets the actual output under the method's meaning. Neither relatedness nor a valid output establishes entailment. Independent evidence may be combined in ordinary code when appropriate, without registering each composition.

## Initial resources

Use a multilingual encoder (the E5 resources already investigated are candidates) through its compatible graph, tokenizer and actual preprocessing. Use a suitable entailment graph (the investigated multilingual DeBERTa is a candidate). ONNX Runtime and the applicable tokenizer library are ordinary dependencies of their implementations. Configure actual compatible resource paths and only necessary execution settings. The model's dimension, capacity, label mapping and device support belong to the implementation. Reuse an actual native session when useful; no common model service. A resource failing to discriminate is a quality observation, not a reason to require output repair or a stronger instruction model.

Exercise actual lexical and semantic comparisons, relevance and choice with contrasting alternatives; verify actual source identity and prepared reuse. Evaluate entailment quality separately from execution. The core and other functionality work without these resources.
