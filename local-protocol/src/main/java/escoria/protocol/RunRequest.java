package escoria.protocol;

import tools.jackson.databind.JsonNode;

/**
 * Arguments for the {@code "run"} local-protocol endpoint.
 *
 * @param operationClass fully qualified class name of the discovered Operation to run
 * @param input          input value as JSON, decoded to the Operation's concrete input class by {@code CoreEndpoints}
 * @param callerId       optional caller identifier (e.g. {@code "dashboard"}, {@code "companion"}, {@code "shortcut"}), or {@code null}
 */
public record RunRequest(
    String operationClass,
    JsonNode input,
    String callerId
) {}
