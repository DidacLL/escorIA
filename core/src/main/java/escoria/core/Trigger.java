package escoria.core;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/**
 * Base class for persisted, configurable Triggers that invoke an {@link Operation} via {@link Core}.
 *
 * <p>Concrete {@code Trigger} subclasses are discovered once at {@link Core} startup via ClassGraph
 * and must declare a public constructor taking either
 * {@code (Core, UUID, String, Class, Object, boolean, ConfigType)} (for a concrete configuration
 * class) or {@code (Core, UUID, String, Class, Object, boolean)} (for {@code Void} configuration).
 *
 * <p>Triggers stay free of JSON or transport DTO concerns; persistence and wire conversion belong
 * strictly to {@link Database} and {@link CoreEndpoints}.
 */
public abstract class Trigger implements AutoCloseable {

    /** Resident Core instance used to access configuration paths, registries and Run execution. */
    protected final Core core;

    private final UUID id;
    private final String name;
    private final Class<? extends Operation<?, ?>> operationClass;
    private final Object input;
    private final Object config;
    // Each transition changes the stamp; odd values denote an enabled binding.
    private volatile long activationState;

    /**
     * Constructs a configured Trigger bound to an Operation class.
     *
     * @param core           resident Core instance
     * @param id             unique persisted Trigger identifier
     * @param name           owner-facing Trigger name
     * @param operationClass concrete {@link Operation} class to execute when fired
     * @param input          optional configured Operation input (may be {@code null})
     * @param enabled        initial activation flag
     * @param config         concrete Trigger configuration instance (may be {@code null} for {@code Void})
     */
    protected Trigger(
        Core core,
        UUID id,
        String name,
        Class<? extends Operation<?, ?>> operationClass,
        Object input,
        boolean enabled,
        Object config
    ) {
        this.core = Objects.requireNonNull(core, "core");
        this.id = Objects.requireNonNull(id, "id");
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Trigger name must not be blank");
        }
        this.name = name.strip();
        this.operationClass = Objects.requireNonNull(operationClass, "operationClass");
        this.input = input;
        this.activationState = enabled ? 1 : 0;
        this.config = config;
    }

    /** Returns this Trigger's unique identifier. */
    public UUID getId() {
        return id;
    }

    /** Returns the owner-facing name of this Trigger. */
    public String getName() {
        return name;
    }

    /** Returns the concrete {@link Operation} class executed when this Trigger fires. */
    public Class<? extends Operation<?, ?>> getOperationClass() {
        return operationClass;
    }

    /** Returns the optional configured Operation input, or {@code null} when unset. */
    public Object getInput() {
        return input;
    }

    /** Returns the Trigger-specific configuration object, or {@code null} for {@code Void}. */
    public Object getConfig() {
        return config;
    }

    /** Returns {@code true} if this Trigger is currently enabled. */
    public boolean isEnabled() {
        return (activationState & 1) != 0;
    }

    void setEnabled(boolean enabled) {
        if (isEnabled() != enabled) {
            activationState++;
        }
    }

    long activationState() {
        return activationState;
    }

    boolean isEnabled(long observedState) {
        return (observedState & 1) != 0 && activationState == observedState;
    }

    /**
     * Activates any underlying listener or registration required while this Trigger is enabled.
     *
     * @throws IOException if activation fails (for example an invalid watched path)
     */
    protected void onEnable() throws IOException {}

    /** Deactivates any listener or registration held by this Trigger. */
    protected void onDisable() {}

    /**
     * Releases transient in-process listeners when {@link Core} stops cleanly.
     *
     * <p>Defaults to {@link #onDisable()}. Persistent external registrations (such as Windows
     * Explorer context menu entries) may override this to remain registered across restarts.
     */
    protected void onShutdown() {
        onDisable();
    }

    /** Deactivates this Trigger and releases any held listener resources. */
    @Override
    public void close() {
        setEnabled(false);
        onDisable();
    }

    /**
     * Fires the bound {@link Operation} through {@link Core}, resolving the effective input from
     * the configured {@link #getInput()} and {@code eventData}.
     *
     * @param eventData optional event-provided input data (may be {@code null})
     */
    protected final void fire(Object eventData) {
        fireAndReturnRun(eventData);
    }

    /**
     * Supplies a native observation as its documented record field when the bound Operation
     * declares that field, or as the direct value for scalar and single-value inputs.
     */
    protected final Run fireNamed(String field, Object value) {
        var inputType = core.getOperations().get(operationClass.getName()).inputType();
        if (inputType.isRecord() && Arrays.stream(inputType.getRecordComponents())
                .anyMatch(component -> component.getName().equals(field))) {
            return fireAndReturnRun(Collections.singletonMap(field, value));
        }
        return fireAndReturnRun(value);
    }

    /** Handles direct activation (e.g. from {@link Core#fireTrigger(UUID, Object)} or CLI). */
    Run onManualActivation(Object eventData) {
        return fireAndReturnRun(eventData);
    }

    final Run fireAndReturnRun(Object eventData) {
        var info = core.getOperations().get(operationClass.getName());
        if (info == null) {
            throw new IllegalStateException("Unknown Operation: " + operationClass.getName());
        }
        Object resolvedInput = TriggerInputResolver.resolve(info.inputType(), input, eventData);
        String callerId = name.isBlank() ? "trigger" : name;
        return core.getRunExecutor().runRaw(operationClass, resolvedInput, callerId);
    }

    static List<String> normalizeExtensions(List<String> raw) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        var result = new ArrayList<String>(raw.size());
        for (String ext : raw) {
            if (ext == null || ext.isBlank()) {
                continue;
            }
            String cleaned = ext.strip().toLowerCase(Locale.ROOT);
            if (!cleaned.startsWith(".")) {
                cleaned = "." + cleaned;
            }
            if (!result.contains(cleaned)) {
                result.add(cleaned);
            }
        }
        return List.copyOf(result);
    }
}
