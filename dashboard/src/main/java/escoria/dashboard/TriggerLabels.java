package escoria.dashboard;

import escoria.protocol.TriggerDTO;
import java.util.ArrayList;
import java.util.List;
import tools.jackson.databind.JsonNode;

/** Pure formatting helpers for displaying {@link TriggerDTO} values without Trigger-subclass coupling. */
final class TriggerLabels {

    private TriggerLabels() {}

    static String sourceSummary(TriggerDTO trigger) {
        return formatConfig(trigger, true);
    }

    static String fullSummary(TriggerDTO trigger) {
        return formatConfig(trigger, false);
    }

    private static String formatConfig(TriggerDTO trigger, boolean compact) {
        if (trigger == null) {
            return "";
        }
        JsonNode cfg = trigger.config();
        if (cfg == null || cfg.isNull()) {
            return "";
        }
        if (cfg.isString()) {
            return formatScalar(cfg.asString().strip(), compact);
        }
        if (cfg.isObject()) {
            var values = new ArrayList<String>();
            var pairs = new ArrayList<String>();
            for (var entry : cfg.properties()) {
                JsonNode val = entry.getValue();
                if (val == null || val.isNull()) {
                    continue;
                }
                String text = formatNode(val, compact);
                if (!text.isEmpty()) {
                    values.add(text);
                    pairs.add(entry.getKey() + "=" + text);
                }
            }
            if (values.isEmpty()) {
                return "";
            }
            if (values.size() == 1) {
                return values.getFirst();
            }
            return String.join(", ", pairs);
        }
        return formatNode(cfg, compact);
    }

    private static String formatNode(JsonNode node, boolean compact) {
        if (node.isString()) {
            return formatScalar(node.asString().strip(), compact);
        }
        if (node.isArray()) {
            List<String> items = new ArrayList<>();
            for (JsonNode el : node) {
                if (el != null && !el.isNull()) {
                    String s = el.isString() ? el.asString().strip() : el.toString();
                    if (!s.isEmpty()) {
                        items.add(s);
                    }
                }
            }
            return String.join(", ", items);
        }
        return node.toString();
    }

    private static String formatScalar(String text, boolean compact) {
        return text;
    }

    static String describeRule(TriggerDTO trigger, String triggerTypeTitle, String operationTitle) {
        String source = sourceSummary(trigger);
        String condition = source.isEmpty() ? triggerTypeTitle : source;
        return "When " + condition + " → " + operationTitle;
    }
}
