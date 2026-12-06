package escoria.core.learning;

import escoria.callable.Operation;
import escoria.callable.RuntimeBindings;
import escoria.callable.learning.Correspondences;
import escoria.callable.learning.KeyedItem;
import escoria.callable.learning.MatchKeysRequest;
import escoria.callable.learning.MatchedPair;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class KeyMatcher extends Operation<MatchKeysRequest, Correspondences> {
    KeyMatcher(RuntimeBindings bindings) {
        super(bindings);
    }

    @Override
    protected Correspondences execute(MatchKeysRequest input) {
        if (input == null) {
            throw new IllegalArgumentException("MatchKeysRequest must not be null");
        }
        Map<String, List<KeyedItem>> leftByKey = indexSide(input.left(), "left");
        Map<String, List<KeyedItem>> rightByKey = indexSide(input.right(), "right");

        List<MatchedPair> pairs = new ArrayList<>();
        List<String> unmatchedLeft = new ArrayList<>();
        for (KeyedItem leftItem : input.left()) {
            List<KeyedItem> leftMatches = leftByKey.get(leftItem.key());
            List<KeyedItem> rightMatches = rightByKey.get(leftItem.key());
            if (leftMatches.size() == 1 && rightMatches != null && rightMatches.size() == 1) {
                pairs.add(new MatchedPair(leftItem.id(), rightMatches.getFirst().id()));
            } else {
                unmatchedLeft.add(leftItem.id());
            }
        }

        List<String> unmatchedRight = new ArrayList<>();
        for (KeyedItem rightItem : input.right()) {
            List<KeyedItem> leftMatches = leftByKey.get(rightItem.key());
            List<KeyedItem> rightMatches = rightByKey.get(rightItem.key());
            if (!(rightMatches.size() == 1 && leftMatches != null && leftMatches.size() == 1)) {
                unmatchedRight.add(rightItem.id());
            }
        }

        return new Correspondences(pairs, unmatchedLeft, unmatchedRight);
    }

    private static Map<String, List<KeyedItem>> indexSide(List<KeyedItem> items, String side) {
        Set<String> seenIds = new HashSet<>();
        Map<String, List<KeyedItem>> byKey = new HashMap<>();
        for (KeyedItem item : items) {
            if (item == null) {
                throw new IllegalArgumentException("KeyedItem on " + side + " must not be null");
            }
            if (item.id().isBlank()) {
                throw new IllegalArgumentException("Item ID on " + side + " must not be blank");
            }
            if (!seenIds.add(item.id())) {
                throw new IllegalArgumentException("Duplicate item ID on " + side + ": " + item.id());
            }
            if (item.key().isBlank()) {
                throw new IllegalArgumentException(
                        "Item key on " + side + " must not be blank for ID: " + item.id());
            }
            byKey.computeIfAbsent(item.key(), ignored -> new ArrayList<>()).add(item);
        }
        return byKey;
    }
}
