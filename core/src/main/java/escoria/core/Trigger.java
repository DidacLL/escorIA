package escoria.core;

import java.lang.reflect.Constructor;
import java.lang.reflect.RecordComponent;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Base class for Core-owned triggers.
 *
 * <p>A {@code Trigger} subclass represents an anonymous trigger concept (named event, directory
 * arrival, global hotkey, schedule, etc.). An instantiated, persisted {@code Trigger} binds that
 * condition to a concrete {@link Operation} or {@link Routine} class, an optional configured
 * input, and an {@code enabled} flag.
 *
 * <p>Every concrete subclass declares a public constructor accepting
 * {@code (Core, UUID, String, <Config>, Class<? extends Operation<?, ?>>, Object, boolean)}
 * (or without the config parameter when no configuration is needed), and overrides
 * {@link #getConfig()} when it carries configuration.
 */
public abstract class Trigger implements AutoCloseable {

    private final UUID id;
    private final String name;
    private final Class<? extends Operation<?, ?>> operationClass;
    private final Object input;
    private volatile boolean enabled;
    protected final Core core;

    protected Trigger(
        Core core,
        UUID id,
        String name,
        Class<? extends Operation<?, ?>> operationClass,
        Object input,
        boolean enabled
    ) {
        this.core = Objects.requireNonNull(core, "core");
        this.id = Objects.requireNonNull(id, "id");
        this.name = Objects.requireNonNull(name, "name");
        this.operationClass = Objects.requireNonNull(operationClass, "operationClass");
        this.input = input;
        this.enabled = enabled;
    }

    /** Optional immutable configuration object (typically a record) persisted alongside this trigger. */
    public Object getConfig() {
        return null;
    }

    /** Starts observing for this trigger instance. Called by {@link TriggerRegistry} when enabled. */
    protected abstract void start() throws Exception;

    @Override
    public void close() throws Exception {
        // Subclasses release registrations or resources here.
    }

    /** Caller identifier recorded on Runs started by this trigger. */
    public final String callerId() {
        return "trigger:" + id;
    }

    /**
     * Fires this trigger with optional event data, invoking the bound Operation through Core.
     * Returns the started {@link Run}, or {@code null} if this trigger is disabled.
     */
    protected final Run fire(Object eventData) {
        if (!enabled) {
            return null;
        }
        Object resolved = resolveInput(eventData);
        return core.getRunExecutor().runRaw(operationClass, resolved, callerId());
    }

    private Object resolveInput(Object eventData) {
        if (input != null) {
            return input;
        }
        Core.OperationInfo info = core.getOperations().get(operationClass.getName());
        if (info == null || info.inputType() == Void.class || eventData == null) {
            return null;
        }
        return coerceValue(eventData, info.inputType());
    }

    /** Pure-Java coercion from in-process event data (or Map from remote emit) to a target input type. */
    private static Object coerceValue(Object value, Class<?> targetType) {
        if (value == null) {
            return null;
        }
        if (targetType.isInstance(value)) {
            return value;
        }
        if (targetType == String.class) {
            return value.toString();
        }
        if (value instanceof Number n) {
            if (targetType == int.class || targetType == Integer.class) return n.intValue();
            if (targetType == long.class || targetType == Long.class) return n.longValue();
            if (targetType == double.class || targetType == Double.class) return n.doubleValue();
            if (targetType == float.class || targetType == Float.class) return n.floatValue();
        }
        if ((targetType == boolean.class || targetType == Boolean.class) && value instanceof Boolean b) {
            return b;
        }
        if (value instanceof Map<?, ?> map && targetType.isRecord()) {
            return bindRecord(map, targetType);
        }
        return null;
    }

    private static Object bindRecord(Map<?, ?> map, Class<?> recordType) {
        RecordComponent[] components = recordType.getRecordComponents();
        Class<?>[] paramTypes = new Class<?>[components.length];
        Object[] args = new Object[components.length];
        for (int i = 0; i < components.length; i++) {
            paramTypes[i] = components[i].getType();
            Object raw = map.get(components[i].getName());
            args[i] = raw == null ? defaultPrimitive(paramTypes[i]) : coerceValue(raw, paramTypes[i]);
        }
        try {
            return recordType.getDeclaredConstructor(paramTypes).newInstance(args);
        } catch (ReflectiveOperationException ignored) {
            return null;
        }
    }

    private static Object defaultPrimitive(Class<?> type) {
        if (!type.isPrimitive()) return null;
        if (type == boolean.class) return Boolean.FALSE;
        if (type == int.class) return 0;
        if (type == long.class) return 0L;
        if (type == double.class) return 0.0d;
        if (type == float.class) return 0.0f;
        if (type == short.class) return (short) 0;
        if (type == byte.class) return (byte) 0;
        if (type == char.class) return '\0';
        return null;
    }

    /** Loads a concrete {@link Trigger} subclass by class name (accepting short names in {@code escoria.core}). */
    @SuppressWarnings("unchecked")
    public static Class<? extends Trigger> resolveClass(String className) {
        if (className == null || className.isBlank()) {
            throw new IllegalArgumentException("triggerClass must not be blank.");
        }
        String trimmed = className.strip();
        String fullName = trimmed.indexOf('.') >= 0 ? trimmed : Trigger.class.getPackageName() + "." + trimmed;
        try {
            Class<?> loaded = Class.forName(fullName);
            if (!Trigger.class.isAssignableFrom(loaded) || java.lang.reflect.Modifier.isAbstract(loaded.getModifiers())) {
                throw new IllegalArgumentException("Not a concrete Trigger class: " + fullName);
            }
            return (Class<? extends Trigger>) loaded;
        } catch (ClassNotFoundException missing) {
            throw new IllegalArgumentException("Unknown Trigger class: " + fullName, missing);
        }
    }

    /** Returns the configuration type declared by {@code triggerClass}'s standard constructor, or {@code null}. */
    public static Class<?> configTypeOf(Class<? extends Trigger> triggerClass) {
        Constructor<?> ctor = findConstructor(triggerClass);
        return ctor.getParameterCount() == 7 ? ctor.getParameterTypes()[3] : null;
    }

    /** Instantiates a {@link Trigger} subclass dynamically without a hardcoded switch. */
    public static Trigger instantiate(
        Class<? extends Trigger> triggerClass,
        Core core,
        UUID id,
        String name,
        Object config,
        Class<? extends Operation<?, ?>> operationClass,
        Object input,
        boolean enabled
    ) {
        Constructor<?> ctor = findConstructor(triggerClass);
        try {
            if (ctor.getParameterCount() == 7) {
                return (Trigger) ctor.newInstance(core, id, name, config, operationClass, input, enabled);
            }
            return (Trigger) ctor.newInstance(core, id, name, operationClass, input, enabled);
        } catch (java.lang.reflect.InvocationTargetException wrapped) {
            if (wrapped.getCause() instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw new IllegalArgumentException("Cannot construct Trigger " + triggerClass.getName(), wrapped.getCause());
        } catch (ReflectiveOperationException failure) {
            throw new IllegalArgumentException("Cannot construct Trigger " + triggerClass.getName(), failure);
        }
    }

    private static Constructor<?> findConstructor(Class<? extends Trigger> triggerClass) {
        for (Constructor<?> ctor : triggerClass.getConstructors()) {
            Class<?>[] params = ctor.getParameterTypes();
            if (params.length == 7
                && params[0] == Core.class
                && params[1] == UUID.class
                && params[2] == String.class
                && params[4] == Class.class
                && params[5] == Object.class
                && params[6] == boolean.class) {
                return ctor;
            }
            if (params.length == 6
                && params[0] == Core.class
                && params[1] == UUID.class
                && params[2] == String.class
                && params[3] == Class.class
                && params[4] == Object.class
                && params[5] == boolean.class) {
                return ctor;
            }
        }
        throw new IllegalArgumentException(
            "Trigger class " + triggerClass.getName()
                + " must declare a public constructor (Core, UUID, String, [Config,] Class, Object, boolean)."
        );
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public Class<? extends Operation<?, ?>> getOperationClass() {
        return operationClass;
    }

    public Object getInput() {
        return input;
    }

    public boolean isEnabled() {
        return enabled;
    }

    void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }
}
