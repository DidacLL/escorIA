# Learning and structural computation

Expose reusable computational contributions, not a parallel Java numerical or collection API.

**Classification.** Assign supplied text to labels established by caller-supplied labelled examples. Nearest-example similarity and multinomial naive Bayes provide complementary initial methods. A fitted count representation is ordinary data and may be exposed for repeated use if useful. Do not require an owner configuration file or lexical overlap in the family contract. The selected methods' limitations are their own.

**Estimation.** Derive a numeric estimate from supplied observations. Mean and median provide useful interchangeable baselines with different sensitivity to the data. Use ordinary numerical types and standard Java operations. Retaining sufficient statistics can reduce repeated work when appropriate; do not introduce a special persistence or update subsystem. Arithmetic bounds and explicit weighted expressions can be ordinary code.

**Correspondence.** Joint one-to-one matching from supplied pair evidence can resolve competing assignments. A direct weighted matching algorithm (JGraphT) is appropriate. Return original pair positions/identities and meaningful unmatched items if needed. Exact key lookup is ordinary Map logic. Do not add a separate Operation for every collection manipulation.

**Allocation.** Given actual items, demands, eligibility and capacities, find a feasible placement using a straightforward search. A stopped search is not proof of infeasibility. Use the simplest actual result representation distinguishing these outcomes; the caller owns the subsequent effects. No generic solver framework or policy engine.

Use shared interfaces only for genuine alternatives. Use ordinary lists, maps, numbers and small domain values where necessary. Verify actual classification, retained computation, numerical estimates, conflicting matches and feasible placement rather than the number of registered wrappers.
