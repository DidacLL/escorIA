package escoria.core.text;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.List;

/** Shared JSON schema builders and strict response validators for Qwen text Operations. */
final class TextQwenSupport {
    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;
    private static final ObjectMapper MAPPER = new ObjectMapper();
    static final ObjectNode TEXT_SCHEMA = buildTextSchema();

    private TextQwenSupport() {}

    static QwenLocalGenerator requireGenerator(QwenLocalGenerator qwen) {
        if (qwen == null) {
            throw new IllegalStateException("Qwen local generator is not configured");
        }
        return qwen;
    }

    static ObjectNode extractionSchema(List<String> candidateIds, int maxMatches) {
        ArrayNode idEnum = JSON.arrayNode();
        for (String candidateId : candidateIds) {
            idEnum.add(candidateId);
        }

        ObjectNode itemProps = JSON.objectNode();
        itemProps.set("candidateId", JSON.objectNode().put("type", "string").set("enum", idEnum));
        itemProps.set("quote", JSON.objectNode().put("type", "string").put("minLength", 1));

        ObjectNode itemSchema = JSON.objectNode();
        itemSchema.put("type", "object");
        itemSchema.set("properties", itemProps);
        itemSchema.set("required", JSON.arrayNode().add("candidateId").add("quote"));
        itemSchema.put("additionalProperties", false);

        ObjectNode matchesSchema = JSON.objectNode();
        matchesSchema.put("type", "array");
        matchesSchema.put("maxItems", maxMatches);
        matchesSchema.set("items", itemSchema);

        ObjectNode rootProps = JSON.objectNode();
        rootProps.set("matches", matchesSchema);

        ObjectNode schema = JSON.objectNode();
        schema.put("type", "object");
        schema.set("properties", rootProps);
        schema.set("required", JSON.arrayNode().add("matches"));
        schema.put("additionalProperties", false);
        return schema;
    }

    static String validateTextResponse(JsonNode response, int maxChars, String operationLabel) {
        if (response == null || !response.isObject()) {
            throw new IllegalStateException("Expected JSON object from Qwen " + operationLabel);
        }
        if (response.size() != 1 || !response.has("text")) {
            throw new IllegalStateException(
                    "Qwen " + operationLabel + " response must contain only the 'text' field");
        }
        JsonNode textNode = response.get("text");
        if (textNode == null || !textNode.isTextual()) {
            throw new IllegalStateException("Qwen " + operationLabel + " field 'text' must be a JSON string");
        }
        String text = textNode.textValue();
        if (!TextValidation.isWellFormedUnicode(text)) {
            throw new IllegalStateException("Qwen " + operationLabel + " returned invalid UTF-16 Unicode");
        }
        if (!text.isEmpty() && text.isBlank()) {
            throw new IllegalStateException("Qwen " + operationLabel + " returned whitespace-only text");
        }
        if (text.length() > maxChars) {
            throw new IllegalStateException("Qwen " + operationLabel + " output exceeded maxChars ("
                    + text.length() + " > " + maxChars + ")");
        }
        return text;
    }

    static String toJson(ObjectNode node) {
        try {
            return MAPPER.writeValueAsString(node);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize Qwen prompt payload", e);
        }
    }

    static ObjectNode objectNode() {
        return JSON.objectNode();
    }

    private static ObjectNode buildTextSchema() {
        ObjectNode props = JSON.objectNode();
        props.set("text", JSON.objectNode().put("type", "string"));

        ObjectNode schema = JSON.objectNode();
        schema.put("type", "object");
        schema.set("properties", props);
        schema.set("required", JSON.arrayNode().add("text"));
        schema.put("additionalProperties", false);
        return schema;
    }
}
