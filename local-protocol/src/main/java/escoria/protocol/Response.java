package escoria.protocol;

import tools.jackson.databind.JsonNode;

/**
 * Envelope for a local-protocol reply from the Core.
 *
 * @param result JSON result on success (may be {@code null} for void endpoints)
 * @param error  error message on failure, or {@code null} when the request succeeded
 */
public record Response(
    JsonNode result,
    String error
) {}
