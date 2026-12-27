package escoria.core;

import java.lang.reflect.Type;
import java.util.Set;

/**
 * Boundary adapter allowing {@link CoreEndpoints} to supply structured event payloads to
 * {@link TriggerInputResolver} without leaking Jackson types into {@link Core} or {@link Trigger}.
 */
interface EventPayload {

    /** Returns {@code true} if the payload represents a structured key-value object. */
    boolean isObject();

    /** Returns the explicit field names present in an object payload, or an empty set otherwise. */
    Set<String> fieldNames();

    /** Decodes a single named field from an object payload into {@code targetType}. */
    Object decodeField(String name, Type targetType);

    /** Decodes the full payload into {@code targetType}. */
    Object decodeAs(Class<?> targetType);
}
