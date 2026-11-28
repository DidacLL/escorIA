package escoria.proof.callable.runtime;

import escoria.proof.callable.api.Operation;
import escoria.proof.callable.api.OperationCall;
import escoria.proof.callable.api.OperationLookup;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;

/**
 * Minimal in-process Operation registry implementing OperationLookup from CALLABLES-TECHNICAL.md.
 * Demonstrates:
 * - Stable ID registration (independent of generated Routine class name)
 * - Instance-identity reverse lookup required because Operation<I,O> carries no id field
 * - Family lookup, single-candidate default vs multi-candidate ambiguity, and owner preference
 * - Reifiable Class<I>, Class<O> check vs parameterized type erasure detection
 */
public final class OperationRegistry implements OperationLookup {
    public record Registration(
            String id,
            Operation<?, ?> instance,
            Type declaredInputType,
            Type declaredOutputType) {}

    private final Map<String, Registration> byId = new LinkedHashMap<>();
    private final Map<Operation<?, ?>, String> idByInstance = new IdentityHashMap<>();
    private final Map<Class<?>, String> familyPreferences = new LinkedHashMap<>();
    private boolean rejectRawParameterizedContracts = true;

    public synchronized void setRejectRawParameterizedContracts(boolean reject) {
        this.rejectRawParameterizedContracts = reject;
    }

    public synchronized void register(String id, Operation<?, ?> instance) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(instance, "instance");
        Type[] ioTypes = resolveOperationTypeArguments(instance.getClass());
        Registration reg = new Registration(id, instance, ioTypes[0], ioTypes[1]);
        Registration previous = byId.put(id, reg);
        if (previous != null) {
            idByInstance.remove(previous.instance());
        }
        idByInstance.put(instance, id);
    }

    public synchronized void unregister(String id) {
        Registration removed = byId.remove(id);
        if (removed != null) {
            idByInstance.remove(removed.instance());
        }
    }

    public synchronized void setPreference(
            Class<? extends OperationCall<?, ?>> family, String operationId) {
        Objects.requireNonNull(family, "family");
        if (operationId == null) {
            familyPreferences.remove(family);
        } else {
            familyPreferences.put(family, operationId);
        }
    }

    public synchronized String idOf(Operation<?, ?> operation) {
        String id = idByInstance.get(operation);
        return id != null ? id : "<unregistered:" + operation.getClass().getSimpleName() + ">";
    }

    @Override
    public synchronized <F extends OperationCall<?, ?>> F require(String id, Class<F> contract) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(contract, "contract");
        validateContractClass(contract);

        Registration reg = byId.get(id);
        if (reg == null) {
            throw new NoSuchElementException("Operation not found or removed: " + id);
        }
        if (!contract.isInstance(reg.instance())) {
            throw new IllegalArgumentException(
                    "Operation '" + id + "' (" + reg.instance().getClass().getName()
                            + ") does not satisfy contract " + contract.getName());
        }
        return contract.cast(reg.instance());
    }

    @Override
    @SuppressWarnings("unchecked")
    public synchronized <I, O> OperationCall<I, O> require(
            String id, Class<I> inputType, Class<O> outputType) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(inputType, "inputType");
        Objects.requireNonNull(outputType, "outputType");

        Registration reg = byId.get(id);
        if (reg == null) {
            throw new NoSuchElementException("Operation not found or removed: " + id);
        }
        if (!(reg.declaredInputType() instanceof Class<?> declaredIn)
                || !(reg.declaredOutputType() instanceof Class<?> declaredOut)) {
            throw new IllegalArgumentException(
                    "Operation '" + id + "' has non-reifiable parameterized signature <"
                            + reg.declaredInputType().getTypeName() + ", "
                            + reg.declaredOutputType().getTypeName()
                            + ">; use a concrete family/typed interface instead of Class<I>/Class<O> lookup");
        }
        if (!declaredIn.equals(inputType) || !declaredOut.equals(outputType)) {
            throw new IllegalArgumentException(
                    "Operation '" + id + "' signature <" + declaredIn.getName() + ", "
                            + declaredOut.getName() + "> does not match requested <"
                            + inputType.getName() + ", " + outputType.getName() + ">");
        }
        return (OperationCall<I, O>) reg.instance();
    }

    @Override
    public synchronized <F extends OperationCall<?, ?>> F preferred(Class<F> contract) {
        Objects.requireNonNull(contract, "contract");
        validateContractClass(contract);

        String preferredId = familyPreferences.get(contract);
        if (preferredId != null) {
            // Do NOT silently fall back if saved preference is removed or incompatible.
            return require(preferredId, contract);
        }

        List<Registration> matches = new ArrayList<>();
        for (Registration reg : byId.values()) {
            if (contract.isInstance(reg.instance())) {
                matches.add(reg);
            }
        }
        if (matches.isEmpty()) {
            throw new NoSuchElementException(
                    "No compatible implementation registered for " + contract.getName());
        }
        if (matches.size() > 1) {
            List<String> ids = matches.stream().map(Registration::id).toList();
            throw new IllegalStateException(
                    "Multiple compatible implementations for " + contract.getName()
                            + " without owner preference: " + ids);
        }
        return contract.cast(matches.getFirst().instance());
    }

    private void validateContractClass(Class<?> contract) {
        if (rejectRawParameterizedContracts && contract.getTypeParameters().length > 0) {
            throw new IllegalArgumentException(
                    "Raw generic family contract " + contract.getName()
                            + " erases type arguments; use a concrete typed subinterface");
        }
    }

    private static Type[] resolveOperationTypeArguments(Class<?> opClass) {
        Class<?> current = opClass;
        while (current != null && current != Object.class) {
            Type genericSuper = current.getGenericSuperclass();
            if (genericSuper instanceof ParameterizedType pt) {
                Type raw = pt.getRawType();
                if (raw == Operation.class
                        || raw == escoria.proof.callable.api.Routine.class) {
                    return pt.getActualTypeArguments();
                }
            }
            current = current.getSuperclass();
        }
        throw new IllegalArgumentException(
                "Could not resolve Operation<I, O> type arguments for " + opClass.getName());
    }
}
