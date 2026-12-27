package escoria.core;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;

/**
 * Resolves the effective Operation input argument from a Trigger's configured input and
 * event-provided runtime data without depending on Jackson or transport DTOs.
 */
final class TriggerInputResolver {

    private TriggerInputResolver() {}

    static Object resolve(Class<?> targetInputType, Object configuredInput, Object eventData) {
        if (targetInputType == null || targetInputType == Void.class) {
            return null;
        }
        if (eventData == null) {
            return configuredInput;
        }
        if (eventData instanceof EventPayload payload) {
            return resolveFromPayload(targetInputType, configuredInput, payload);
        }
        if (configuredInput == null) {
            return resolveEventOnly(targetInputType, eventData);
        }
        return mergeConfiguredAndEvent(targetInputType, configuredInput, eventData);
    }

    private static Object resolveFromPayload(
        Class<?> targetInputType,
        Object configuredInput,
        EventPayload payload
    ) {
        if (configuredInput == null) {
            if (targetInputType.isRecord()) {
                RecordComponent[] components = targetInputType.getRecordComponents();
                if (payload.isObject()) {
                    Set<String> present = payload.fieldNames();
                    Object[] args = new Object[components.length];
                    for (int i = 0; i < components.length; i++) {
                        RecordComponent component = components[i];
                        if (present.contains(component.getName())) {
                            Object decoded = payload.decodeField(component.getName(), component.getGenericType());
                            args[i] = decoded == null && component.getType().isPrimitive()
                                ? defaultPrimitiveValue(component.getType())
                                : decoded;
                        } else {
                            args[i] = defaultValue(component.getType());
                        }
                    }
                    return instantiateRecord(targetInputType, components, args);
                }
                if (components.length == 1) {
                    Object single = payload.decodeAs(components[0].getType());
                    return instantiateRecord(targetInputType, components, new Object[] { single });
                }
            }
            return payload.decodeAs(targetInputType);
        }

        if (targetInputType.isRecord() && targetInputType.isInstance(configuredInput)) {
            RecordComponent[] components = targetInputType.getRecordComponents();
            if (payload.isObject()) {
                Set<String> present = payload.fieldNames();
                Object[] args = new Object[components.length];
                for (int i = 0; i < components.length; i++) {
                    RecordComponent component = components[i];
                    if (present.contains(component.getName())) {
                        Object decoded = payload.decodeField(component.getName(), component.getGenericType());
                        args[i] = decoded == null && component.getType().isPrimitive()
                            ? readComponent(component, configuredInput)
                            : decoded;
                    } else {
                        args[i] = readComponent(component, configuredInput);
                    }
                }
                return instantiateRecord(targetInputType, components, args);
            }

            Object[] args = new Object[components.length];
            for (int i = 0; i < components.length; i++) {
                args[i] = readComponent(components[i], configuredInput);
            }
            for (int i = 0; i < components.length; i++) {
                RecordComponent component = components[i];
                if (isNullOrBlank(args[i]) && component.getType() != Void.class) {
                    try {
                        Object decoded = payload.decodeAs(component.getType());
                        if (decoded != null) {
                            args[i] = decoded;
                            return instantiateRecord(targetInputType, components, args);
                        }
                    } catch (RuntimeException ignored) {
                        // Try next compatible empty component.
                    }
                }
            }
            return configuredInput;
        }

        return payload.decodeAs(targetInputType);
    }

    private static Object resolveEventOnly(Class<?> targetInputType, Object eventData) {
        if (targetInputType.isInstance(eventData)) {
            return eventData;
        }
        if (targetInputType.isRecord()) {
            RecordComponent[] components = targetInputType.getRecordComponents();
            if (components.length == 1 && isCompatible(components[0].getType(), eventData)) {
                Object coerced = coerceValue(components[0].getType(), eventData);
                return instantiateRecord(targetInputType, components, new Object[] { coerced });
            }
            if (eventData instanceof Map<?, ?> map) {
                Object[] args = new Object[components.length];
                for (int i = 0; i < components.length; i++) {
                    RecordComponent component = components[i];
                    if (map.containsKey(component.getName())) {
                        Object raw = map.get(component.getName());
                        if (raw == null) {
                            args[i] = component.getType().isPrimitive()
                                ? defaultPrimitiveValue(component.getType())
                                : null;
                        } else {
                            args[i] = coerceValue(component.getType(), raw);
                        }
                    } else {
                        args[i] = defaultValue(component.getType());
                    }
                }
                return instantiateRecord(targetInputType, components, args);
            }
        }
        if (targetInputType == String.class) {
            return eventData.toString();
        }
        if (isCompatible(targetInputType, eventData)) {
            return coerceValue(targetInputType, eventData);
        }
        throw new IllegalArgumentException(
            "Cannot adapt event payload of type " + eventData.getClass().getName()
                + " to Operation input type " + targetInputType.getName()
        );
    }

    private static Object mergeConfiguredAndEvent(
        Class<?> targetInputType,
        Object configuredInput,
        Object eventData
    ) {
        if (targetInputType.isRecord() && targetInputType.isInstance(configuredInput)) {
            RecordComponent[] components = targetInputType.getRecordComponents();
            Object[] args = new Object[components.length];
            for (int i = 0; i < components.length; i++) {
                args[i] = readComponent(components[i], configuredInput);
            }

            if (eventData instanceof Map<?, ?> map) {
                for (int i = 0; i < components.length; i++) {
                    RecordComponent component = components[i];
                    if (map.containsKey(component.getName())) {
                        Object raw = map.get(component.getName());
                        if (raw != null) {
                            args[i] = coerceValue(component.getType(), raw);
                        } else if (!component.getType().isPrimitive()) {
                            args[i] = null;
                        }
                    }
                }
                return instantiateRecord(targetInputType, components, args);
            }

            if (targetInputType.isInstance(eventData)) {
                for (int i = 0; i < components.length; i++) {
                    RecordComponent component = components[i];
                    if (!component.getType().isPrimitive()) {
                        Object eventVal = readComponent(component, eventData);
                        if (eventVal != null && (!(eventVal instanceof String s) || !s.isBlank() || args[i] == null)) {
                            args[i] = eventVal;
                        }
                    }
                }
                return instantiateRecord(targetInputType, components, args);
            }

            for (int i = 0; i < components.length; i++) {
                RecordComponent component = components[i];
                if (isNullOrBlank(args[i]) && isCompatible(component.getType(), eventData)) {
                    args[i] = coerceValue(component.getType(), eventData);
                    return instantiateRecord(targetInputType, components, args);
                }
            }
            return configuredInput;
        }

        if (targetInputType.isInstance(eventData)) {
            return eventData;
        }
        if (targetInputType == String.class) {
            return eventData.toString();
        }
        if (isCompatible(targetInputType, eventData)) {
            return coerceValue(targetInputType, eventData);
        }
        return configuredInput;
    }

    private static Object readComponent(RecordComponent component, Object instance) {
        try {
            return component.getAccessor().invoke(instance);
        } catch (IllegalAccessException | InvocationTargetException failure) {
            throw new IllegalStateException(
                "Cannot read record component " + component.getName() + " of " + instance.getClass().getName(),
                failure
            );
        }
    }

    private static Object instantiateRecord(
        Class<?> recordType,
        RecordComponent[] components,
        Object[] args
    ) {
        try {
            Class<?>[] paramTypes = Arrays.stream(components)
                .map(RecordComponent::getType)
                .toArray(Class<?>[]::new);
            Constructor<?> constructor = recordType.getDeclaredConstructor(paramTypes);
            constructor.setAccessible(true);
            return constructor.newInstance(args);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalArgumentException(
                "Cannot construct Operation input record " + recordType.getName(),
                failure
            );
        }
    }

    private static boolean isNullOrBlank(Object value) {
        return value == null || (value instanceof String s && s.isBlank());
    }

    private static boolean isCompatible(Class<?> targetType, Object value) {
        if (value == null) {
            return !targetType.isPrimitive();
        }
        if (targetType.isInstance(value)) {
            return true;
        }
        if (targetType == String.class) {
            return true;
        }
        if (targetType.isEnum() && value instanceof String) {
            return true;
        }
        Class<?> boxed = box(targetType);
        if (boxed.isInstance(value)) {
            return true;
        }
        return value instanceof Number && Number.class.isAssignableFrom(boxed);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Object coerceValue(Class<?> targetType, Object value) {
        if (value == null) {
            return defaultValue(targetType);
        }
        if (targetType.isInstance(value)) {
            return value;
        }
        if (targetType == String.class) {
            return value.toString();
        }
        if (targetType.isEnum() && value instanceof String s) {
            return Enum.valueOf((Class<Enum>) targetType, s);
        }
        Class<?> boxed = box(targetType);
        if (boxed.isInstance(value)) {
            return value;
        }
        if (value instanceof Number number) {
            if (boxed == Integer.class) return number.intValue();
            if (boxed == Long.class) return number.longValue();
            if (boxed == Double.class) return number.doubleValue();
            if (boxed == Float.class) return number.floatValue();
            if (boxed == Short.class) return number.shortValue();
            if (boxed == Byte.class) return number.byteValue();
        }
        throw new IllegalArgumentException(
            "Incompatible value of type " + value.getClass().getName() + " for " + targetType.getName()
        );
    }

    private static Class<?> box(Class<?> type) {
        if (type == int.class) return Integer.class;
        if (type == long.class) return Long.class;
        if (type == double.class) return Double.class;
        if (type == float.class) return Float.class;
        if (type == boolean.class) return Boolean.class;
        if (type == byte.class) return Byte.class;
        if (type == short.class) return Short.class;
        if (type == char.class) return Character.class;
        return type;
    }

    private static Object defaultValue(Class<?> type) {
        return type.isPrimitive() ? defaultPrimitiveValue(type) : null;
    }

    private static Object defaultPrimitiveValue(Class<?> type) {
        if (type == boolean.class) return false;
        if (type == int.class) return 0;
        if (type == long.class) return 0L;
        if (type == double.class) return 0.0d;
        if (type == float.class) return 0.0f;
        if (type == short.class) return (short) 0;
        if (type == byte.class) return (byte) 0;
        if (type == char.class) return '\0';
        return null;
    }
}
