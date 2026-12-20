package escoria.operations.clustering;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Operation;
import escoria.families.Cluster;
import escoria.operations.ranking.OnnxVectorPrepare;
import escoria.toolkit.ComputationalStateStore;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Standalone deterministic-seed cosine k-means clustering over retained {@link OnnxVectorPrepare}
 * vectors, reusing stored embeddings without re-encoding.
 *
 * <p>Kept standalone rather than wrapped in a single-implementation family; reuses
 * {@link Cluster.Result} directly for canonical group output.
 */
@Describe(title = "Vector K-Means Cluster", value = "Clusters a prepared vector collection into k cosine-similarity groups using deterministic farthest-first seeding.")
public class VectorKMeansCluster extends Operation<VectorKMeansCluster.Input, Cluster.Result> {

    @Describe("Prepared vector collection name and target cluster count k.")
    public record Input(
        @Describe("Name of the stored vector collection to cluster.") String vectorCollectionName,
        @Describe("Number of clusters k (between 1 and the collection size).") int k
    ) {}

    private static final int MAX_ITERATIONS = 100;

    public VectorKMeansCluster(Core core) {
        super(core);
    }

    @Override
    protected Cluster.Result execute(Input input, Consumer<Cluster.Result> output) {
        if (input == null) {
            throw new IllegalArgumentException("Vector cluster input is required.");
        }
        ComputationalStateStore.Artifact<OnnxVectorPrepare.Vectors> artifact;
        try {
            artifact = new ComputationalStateStore().read(
                    OnnxVectorPrepare.KIND, input.vectorCollectionName(), OnnxVectorPrepare.Vectors.class);
        } catch (IOException failure) {
            throw new UncheckedIOException("Cannot load vector collection " + input.vectorCollectionName(), failure);
        }

        var metadata = artifact.metadata();
        var state = artifact.payload();
        if (!OnnxVectorPrepare.FORMAT.equals(metadata.format())
                || metadata.modelId() == null
                || metadata.dimensions() == null
                || metadata.dimensions() <= 0
                || state.role() == null
                || state.items() == null
                || state.vectors() == null
                || state.vectors().length == 0
                || state.items().size() != state.vectors().length
                || state.items().stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("Incompatible retained vector collection.");
        }

        int n = state.vectors().length;
        int dimensions = metadata.dimensions();
        int k = input.k();
        if (k < 1 || k > n) {
            throw new IllegalArgumentException("Cluster count k must be between 1 and " + n + ".");
        }

        // Stage 1: validate and L2-normalize all retained vectors once in O(N * D) so the
        // seeding and Lloyd's assignment loops reduce to pure dot products.
        float[][] rawVectors = state.vectors();
        double[][] unitVectors = new double[n][dimensions];
        for (int i = 0; i < n; i++) {
            float[] vec = rawVectors[i];
            if (vec == null || vec.length != dimensions) {
                throw new IllegalArgumentException("Invalid vector dimensions at item " + i);
            }
            double scale = 0.0;
            for (int d = 0; d < dimensions; d++) {
                if (!Float.isFinite(vec[d])) {
                    throw new IllegalArgumentException("Nonfinite vector component at item " + i);
                }
                scale = Math.max(scale, Math.abs((double) vec[d]));
            }
            if (scale == 0.0) {
                throw new IllegalArgumentException("Zero-magnitude vector at item " + i);
            }
            double normSq = 0.0;
            double[] dst = unitVectors[i];
            for (int d = 0; d < dimensions; d++) {
                double v = vec[d] / scale;
                dst[d] = v;
                normSq += v * v;
            }
            double invNorm = 1.0 / Math.sqrt(normSq);
            for (int d = 0; d < dimensions; d++) {
                dst[d] *= invNorm;
            }
        }

        // Stage 2: deterministic farthest-first seeding (avoids random-seed nondeterminism).
        double[][] centroids = initializeCentroidsFarthestFirst(unitVectors, k, dimensions);

        int[] assignments = new int[n];
        Arrays.fill(assignments, -1);

        // Stage 3: Lloyd's cosine k-means loop — assign each unit vector to its nearest unit
        // centroid via dot product, stop early on convergence, then recompute normalized centroids.
        for (int iter = 0; iter < MAX_ITERATIONS; iter++) {
            int[] nextAssignments = new int[n];
            for (int i = 0; i < n; i++) {
                int bestCentroid = 0;
                double bestSim = Double.NEGATIVE_INFINITY;
                double[] vec = unitVectors[i];
                for (int c = 0; c < k; c++) {
                    double sim = dot(vec, centroids[c]);
                    if (sim > bestSim) {
                        bestSim = sim;
                        bestCentroid = c;
                    }
                }
                nextAssignments[i] = bestCentroid;
            }
            if (Arrays.equals(assignments, nextAssignments)) {
                break;
            }
            assignments = nextAssignments;

            double[][] sums = new double[k][dimensions];
            int[] counts = new int[k];
            for (int i = 0; i < n; i++) {
                int c = assignments[i];
                counts[c]++;
                double[] vec = unitVectors[i];
                double[] sum = sums[c];
                for (int d = 0; d < dimensions; d++) {
                    sum[d] += vec[d];
                }
            }
            for (int c = 0; c < k; c++) {
                if (counts[c] > 0) {
                    centroids[c] = normalize(sums[c], centroids[c]);
                }
            }
        }

        var clusters = new ArrayList<List<Integer>>(k);
        for (int c = 0; c < k; c++) {
            clusters.add(new ArrayList<>());
        }
        for (int i = 0; i < n; i++) {
            clusters.get(assignments[i]).add(i);
        }

        // Stage 4: drop empty clusters and emit canonically ordered groups.
        var nonEmpty = new ArrayList<List<Integer>>();
        for (var cluster : clusters) {
            if (!cluster.isEmpty()) {
                nonEmpty.add(cluster);
            }
        }
        return ClusterGroups.finalizeGroups(nonEmpty);
    }

    private static double[][] initializeCentroidsFarthestFirst(
            double[][] unitVectors, int k, int dimensions) {
        int n = unitVectors.length;
        double[][] centroids = new double[k][];
        boolean[] chosen = new boolean[n];

        chosen[0] = true;
        centroids[0] = Arrays.copyOf(unitVectors[0], dimensions);
        if (k == 1) {
            return centroids;
        }

        double[] minDistances = new double[n];
        for (int i = 1; i < n; i++) {
            minDistances[i] = 1.0 - dot(unitVectors[i], centroids[0]);
        }

        for (int c = 1; c < k; c++) {
            int bestIdx = -1;
            double farthestDist = Double.NEGATIVE_INFINITY;
            for (int i = 0; i < n; i++) {
                if (!chosen[i] && minDistances[i] > farthestDist) {
                    farthestDist = minDistances[i];
                    bestIdx = i;
                }
            }
            chosen[bestIdx] = true;
            centroids[c] = Arrays.copyOf(unitVectors[bestIdx], dimensions);
            for (int i = 0; i < n; i++) {
                if (!chosen[i]) {
                    double dist = 1.0 - dot(unitVectors[i], centroids[c]);
                    if (dist < minDistances[i]) {
                        minDistances[i] = dist;
                    }
                }
            }
        }
        return centroids;
    }

    private static double dot(double[] a, double[] b) {
        double sum = 0.0;
        for (int d = 0; d < a.length; d++) {
            sum += a[d] * b[d];
        }
        return sum;
    }

    private static double[] normalize(double[] sum, double[] fallback) {
        double scale = 0.0;
        for (double v : sum) {
            scale = Math.max(scale, Math.abs(v));
        }
        if (scale == 0.0) {
            return Arrays.copyOf(fallback, fallback.length);
        }
        double normSq = 0.0;
        for (int d = 0; d < sum.length; d++) {
            double v = sum[d] / scale;
            sum[d] = v;
            normSq += v * v;
        }
        double invNorm = 1.0 / Math.sqrt(normSq);
        for (int d = 0; d < sum.length; d++) {
            sum[d] *= invNorm;
        }
        return sum;
    }
}
