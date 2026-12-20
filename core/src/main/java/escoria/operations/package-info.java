/**
 * Minimal, composable computational Operations available as Core Runs.
 *
 * <p>Operations fall into three roles:
 * <ul>
 *   <li><b>Preparation / state-producing Operations</b> (e.g. {@code LexicalIndexPrepare},
 *       {@code OnnxVectorPrepare}, {@code NaiveBayesFit}, {@code VectorCentroidFit},
 *       {@code NumericBaselineFit}) compute and persist reusable artifacts via
 *       {@link escoria.toolkit.ComputationalStateStore}, returning lightweight summaries.</li>
 *   <li><b>Base &amp; algorithmic Operations</b> provide minimal deterministic, statistical,
 *       structural, similarity, clustering, matching, and media-recognition primitives.</li>
 *   <li><b>Optional model Operations</b> ({@code OnnxQaExtract}, {@code OnnxNliJudge}) supply
 *       specialized neural inference alongside engineered deterministic Routines.</li>
 * </ul>
 *
 * <p>Plain I/O utilities and trivial string helpers stay in ordinary Java / {@link escoria.toolkit}
 * rather than being wrapped as Operations.
 */
package escoria.operations;
