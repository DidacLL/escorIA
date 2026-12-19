package escoria.protocol;

import java.time.Instant;
import java.util.UUID;

/**
 * Pending notification or question emitted by a running Operation/Routine for any connected UI
 * (Dashboard, Companion) to present and, when {@code expectsReply} is true, answer.
 *
 * @param id           unique notification identifier
 * @param runId        originating Run UUID if emitted inside a Run, otherwise {@code null}
 * @param message      plain text notification or question prompt for the owner
 * @param expectsReply {@code true} when a Run is waiting for an owner reply; {@code false} for one-way notices
 * @param createdAt    timestamp when the notification was created
 */
public record Notification(
    UUID id,
    UUID runId,
    String message,
    boolean expectsReply,
    Instant createdAt
) {}
