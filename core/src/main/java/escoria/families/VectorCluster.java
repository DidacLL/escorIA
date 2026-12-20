package escoria.families;

import escoria.core.Family;
import escoria.core.Operation;
import escoria.operations.clustering.VectorKMeansCluster;

import java.util.List;

/**
 * Clusters a prepared vector collection into k groups without re-encoding items.
 */
public interface VectorCluster extends Family<VectorCluster.Input, VectorCluster.Result> {

    record Input(String vectorCollectionName, int k) {}

    record Result(List<Cluster.Group> groups) {}

    static Class<? extends Operation<Input, Result>> fastest() {
        return VectorKMeansCluster.class;
    }

    static Class<? extends Operation<Input, Result>> best() {
        return VectorKMeansCluster.class;
    }

    static Class<? extends Operation<Input, Result>> adaptive() {
        return VectorKMeansCluster.class;
    }
}
