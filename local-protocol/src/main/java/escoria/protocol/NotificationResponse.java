package escoria.protocol;

import java.util.UUID;

/**
 * Reply or dismissal sent by a frontend for a pending {@link Notification}.
 *
 * @param id     identifier of the pending notification
 * @param answer owner's reply text, or {@code null} when dismissing a one-way notification
 */
public record NotificationResponse(UUID id, String answer) {}
