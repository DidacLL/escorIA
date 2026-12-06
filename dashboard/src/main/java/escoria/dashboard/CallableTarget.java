package escoria.dashboard;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import static com.fasterxml.jackson.databind.node.JsonNodeFactory.instance;

record CallableTarget(String operationId, String family) {
    static CallableTarget operation(String id) { return new CallableTarget(id, ""); }
    static CallableTarget family(String name) { return new CallableTarget("", name); }

    boolean empty() { return operationId.isEmpty() && family.isEmpty(); }
    boolean isFamily() { return operationId.isEmpty() && !family.isEmpty(); }

    ObjectNode reference() {
        return isFamily() ? instance.objectNode().put("family", family)
                : instance.objectNode().put("operationId", operationId);
    }

    JsonNode metadata(JsonNode catalog) {
        var key = isFamily() ? "family" : "operationId";
        String value = isFamily() ? family : operationId;
        for (JsonNode row : catalog.path(isFamily() ? "families" : "operations")) {
            if (row.path(key).asText().equals(value)) return row;
        }
        return instance.missingNode();
    }

    String name(JsonNode catalog) {
        if (!isFamily()) return metadata(catalog).path("name").asText(operationId);
        return simpleName(family).replaceAll("(?<=[a-z])(?=[A-Z])", " ");
    }

    boolean available(JsonNode catalog) {
        var row = metadata(catalog);
        if (!isFamily()) return row.path("available").asBoolean();
        return !row.path("availableIds").isEmpty();
    }

    String inputType(JsonNode catalog) { return metadata(catalog).path("inputType").asText(); }

    static String simpleName(String name) {
        return name.substring(name.lastIndexOf('.') + 1);
    }

    static List<CallableTarget> browse(JsonNode catalog) {
        var targets = new ArrayList<CallableTarget>();
        for (var row : catalog.path("families")) targets.add(family(row.path("family").asText()));
        for (var row : catalog.path("operations")) {
            if (row.path("family").asText("").isEmpty()) targets.add(operation(row.path("operationId").asText()));
        }
        targets.sort(Comparator.comparing(target -> target.name(catalog), String.CASE_INSENSITIVE_ORDER));
        return targets;
    }
}
