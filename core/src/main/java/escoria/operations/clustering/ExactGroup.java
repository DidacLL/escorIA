package escoria.operations.clustering;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Operation;
import escoria.families.Cluster;
import escoria.toolkit.TextProcessing;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/** Groups items by normalized string equality, optionally merging smallest groups down to maxClusters. */
@Describe(title = "Exact Text Group", value = "Groups identical texts after case/diacritic/whitespace normalization, optionally merging down to maxClusters.")
public class ExactGroup extends Operation<Cluster.Input, Cluster.Result> implements Cluster {

    private static final Pattern WHITESPACE = Pattern.compile("(?U)\\s+");

    public ExactGroup(Core core) {
        super(core);
    }

    @Override
    protected Cluster.Result execute(Cluster.Input input, Consumer<Cluster.Result> output) {
        ClusterGroups.validateInlineInput(input);
        List<String> items = input.items();
        if (items.isEmpty()) {
            return new Cluster.Result(List.of());
        }

        // Bucket item indices by normalized text while preserving first-seen group order.
        var byNormalized = new LinkedHashMap<String, List<Integer>>();
        for (int i = 0; i < items.size(); i++) {
            String normalized = normalize(items.get(i));
            byNormalized.computeIfAbsent(normalized, ignored -> new ArrayList<>()).add(i);
        }

        var groups = new ArrayList<List<Integer>>(byNormalized.values());
        int maxClusters = input.maxClusters();
        if (maxClusters > 0) {
            while (groups.size() > maxClusters) {
                // Groups stay ordered by smallest itemIndex, so list position equals provisional groupId.
                int donorIndex = groups.size() - 1;
                int minSize = groups.get(donorIndex).size();
                for (int i = groups.size() - 2; i >= 0; i--) {
                    if (groups.get(i).size() < minSize) {
                        minSize = groups.get(i).size();
                        donorIndex = i;
                    }
                }

                int recipientIndex = -1;
                int recipientMinSize = Integer.MAX_VALUE;
                for (int i = 0; i < groups.size(); i++) {
                    if (i == donorIndex) {
                        continue;
                    }
                    int size = groups.get(i).size();
                    if (size < recipientMinSize) {
                        recipientMinSize = size;
                        recipientIndex = i;
                    }
                }

                List<Integer> donor = groups.remove(donorIndex);
                if (donorIndex < recipientIndex) {
                    recipientIndex--;
                }
                List<Integer> recipient = groups.get(recipientIndex);
                recipient.addAll(donor);
                Collections.sort(recipient);
                groups.sort(Comparator.comparingInt(group -> group.get(0)));
            }
        }

        return ClusterGroups.finalizeGroups(groups);
    }

    private static String normalize(String text) {
        return WHITESPACE.matcher(TextProcessing.normalize(text)).replaceAll(" ").strip();
    }
}
