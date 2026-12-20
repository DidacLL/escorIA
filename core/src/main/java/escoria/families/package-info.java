/**
 * Capability contracts ({@link escoria.core.Family}) shared by genuinely interchangeable
 * Operations and Routines.
 *
 * <p>Every family enforces Liskov substitutability on its {@code Input} and {@code Result}
 * semantics: any valid input has the same meaning across all implementations of the family.
 * Single-implementation capabilities (such as {@code LineDiff}, {@code VectorKMeansCluster},
 * {@code DocumentRecognizeRoutine}, {@code RuleClassify}, and {@code ExactKeyMatch}) remain
 * standalone Operations/Routines rather than artificial single-implementation families.
 *
 * <p>Inline (cold) families ({@link escoria.families.Rank}, {@link escoria.families.Classify},
 * {@link escoria.families.Cluster}) are kept separate from prepared (stateful) families
 * ({@link escoria.families.PreparedRank}, {@link escoria.families.PreparedClassify}) so prepared
 * implementations never recompute or refit from raw inputs on every run.
 */
package escoria.families;
