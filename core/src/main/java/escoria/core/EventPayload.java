package escoria.core;

/**
 * Package-private wire-boundary adapter passed by {@link CoreEndpoints} when emitting JSON
 * payloads over TCP so Jackson decoding stays strictly inside {@code CoreEndpoints} and never
 * leaks into {@link Core} or {@link Trigger}.
 */
@FunctionalInterface
interface EventPayload {
    Object decodeAs(Class<?> targetType);
}
