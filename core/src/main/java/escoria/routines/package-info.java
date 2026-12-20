/**
 * Engineered {@link escoria.core.Routine} compositions chaining minimal Operations and retained
 * computational state through ordinary Java.
 *
 * <p>Routines can implement a {@link escoria.core.Family} directly (for example
 * {@link escoria.routines.ranking.HybridRankRoutine}, {@link escoria.routines.extraction.LocateAndExtractRoutine},
 * and {@link escoria.routines.evidence.ExtractAndEvaluateRoutine}) so engineered multi-step pipelines are
 * directly interchangeable with — and comparable against — monolithic or model-based Operations.
 */
package escoria.routines;
