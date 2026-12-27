package escoria.core;

import java.lang.reflect.RecordComponent;
import java.util.Objects;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Base class for Core-owned triggers, mirroring {@link Operation}{@code <I, O>}.
 *
 * <p>A {@code Trigger<C>} subclass represents an anonymous trigger concept parameterized by its
 * concrete configuration class {@code C} (or {@link Void} when unconfigured). An instantiated,
 * persisted {@code Trigger<C>} binds that condition to a concrete {@link Operation} or
 * {@link Routine} class, an optional static input, and an {@code enabled} flag.
 *
 * <p>Every concrete subclass declares one public constructor
 * {@code (Core, Trigger.Binding, C)} and is discovered automatically by {@link Core}.
 *
 * @param <C> concrete configuration record or simple type (use {@link Void} when unconfigured)
 */
public abstract class Trigger<C> implements AutoCloseable {

    private static final Logger logger = Logger.getLogger(Trigger.class.getName());

    /** Identity and target Operation binding shared by every Trigger instance. */
    public record Binding(
        UUID id,
        String name,
        Class<? extends Operation<?, ?>> operationClass,
        Object input,
        boolean enabled
    ) {
        public Binding {
            Objects.requireNonNull(id, "id");
            if (name == null || name.isBlank()) {
                throw new IllegalArgumentException("Trigger name must not be blank.");
            }
            name = name.strip();
            Objects.requireNonNull(operationClass, "operationClass");
        }
    }

    protected final Core core;
    private final UUID id;
    private final String name;
    private final Class<? extends Operation<?, ?>> operationClass;
    private final Object input;
    private final C config;
    private volatile boolean enabled;

    protected Trigger(Core core, Binding binding, C config) {
        this.core = Objects.requireNonNull(core, "core");
        Objects.requireNonNull(binding, "binding");
        this.id = binding.id();
        this.name = binding.name();
        this.operationClass = binding.operationClass();
        this.input = binding.input();
        this.enabled = binding.enabled();
        this.config = config;
    }

    /** Starts observing for this trigger instance using the owning {@link TriggerRegistry}. */
    protected abstract void start(TriggerRegistry registry) throws Exception;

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
     * Returns the started {@link Run}, or {@code null} if this trigger is disabled or the event
     * payload is incompatible with the bound Operation's input type.
     */
    protected final Run fire(Object eventData) {
        if (!enabled) {
            return null;
        }
        Core.OperationInfo info = core.getOperations().get(operationClass.getName());
        if (info == null) {
            logger.warning("Trigger " + name + " (" + id + ") skipped: Operation unavailable: "
                + operationClass.getName());
            return null;
        }
        Object resolved;
        if (input != null) {
            resolved = input;
        } else if (info.inputType() == Void.class || eventData == null) {
            resolved = null;
        } else {
            resolved = resolveEventInput(eventData, info.inputType());
            if (resolved == UNRESOLVED) {
                return null;
            }
        }
        RunExecutor currentExecutor = core.getRunExecutor();
        if (currentExecutor == null) {
            return null;
        }
        return currentExecutor.runRaw(operationClass, resolved, callerId());
    }

    private static final Object UNRESOLVED = new Object();

    private Object resolveEventInput(Object eventData, Class<?> inputType) {
        if (eventData instanceof EventPayload remote) {
            try {
                return remote.decodeAs(inputType);
            } catch (RuntimeException mismatch) {
                logger.log(Level.WARNING, "Trigger " + name + " (" + id
                    + ") skipped: event payload cannot decode as " + inputType.getName(), mismatch);
                return UNRESOLVED;
            }
        }
        if (inputType.isInstance(eventData)) {
            return eventData;
        }
        // Allow String event data (e.g. DirectoryTrigger file path) to satisfy single-String-field records
        // such as DocumentTextExtract.Input(String path).
        if (eventData instanceof String text && inputType.isRecord()) {
            RecordComponent[] components = inputType.getRecordComponents();
            if (components.length == 1 && components[0].getType() == String.class) {
                try {
                    return inputType.getConstructor(String.class).newInstance(text);
                } catch (ReflectiveOperationException failure) {
                    logger.log(Level.WARNING, "Trigger " + name + " (" + id
                        + ") could not construct " + inputType.getName() + " from String event", failure);
                    return UNRESOLVED;
                }
            }
        }
        logger.warning("Trigger " + name + " (" + id + ") skipped: incompatible event payload "
            + eventData.getClass().getName() + " for input type " + inputType.getName());
        return UNRESOLVED;
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public C getConfig() {
        return config;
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
