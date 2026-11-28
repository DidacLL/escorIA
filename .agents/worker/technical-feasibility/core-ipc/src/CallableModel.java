import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.FileHandler;
import java.util.logging.Formatter;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

/**
 * Minimal callable contracts and core observation runtime aligned with
 * CALLABLES-TECHNICAL.md and APPLICATION-TECHNICAL.md.
 */
public final class CallableModel {

    public interface OperationCall<I, O> {
        O call(I input) throws Exception;
    }

    @FunctionalInterface
    public interface CheckedWork<O> {
        O run() throws Exception;
    }

    public interface OperationLookup {
        <F extends OperationCall<?, ?>> F require(String id, Class<F> contract);
        <I, O> OperationCall<I, O> require(String id, Class<I> inputType, Class<O> outputType);
    }

    public interface RuntimeBindings {
        OperationLookup operations();
        <I, O> O observe(Operation<I, O> operation, I input, CheckedWork<O> body) throws Exception;
        void reportEffect(String description);
    }

    public static abstract class Operation<I, O> implements OperationCall<I, O> {
        private final RuntimeBindings bindings;
        private final String id;

        protected Operation(RuntimeBindings bindings, String id) {
            this.bindings = bindings;
            this.id = id;
        }

        public final String id() {
            return id;
        }

        @Override
        public final O call(I input) throws Exception {
            return bindings.observe(this, input, () -> execute(input));
        }

        protected abstract O execute(I input) throws Exception;

        protected final OperationLookup operations() {
            return bindings.operations();
        }

        protected final void reportEffect(String description) {
            bindings.reportEffect(description);
        }
    }

    public static abstract class Routine<I, O> extends Operation<I, O> {
        protected Routine(RuntimeBindings bindings, String id) {
            super(bindings, id);
        }
    }

    public record CallObservation(
            String sessionId,
            String executionId,
            String callId,
            String parentCallId,
            String operationId,
            String inputType,
            Object inputValue,
            String outputType,
            Object outputValue,
            String error,
            long durationNanos,
            List<String> effects) {
        public Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("sessionId", sessionId);
            m.put("executionId", executionId);
            m.put("callId", callId);
            m.put("parentCallId", parentCallId);
            m.put("operationId", operationId);
            m.put("inputType", inputType);
            m.put("inputValue", inputValue);
            m.put("outputType", outputType);
            m.put("outputValue", outputValue);
            m.put("error", error);
            m.put("durationNanos", durationNanos);
            m.put("effects", effects);
            return m;
        }
    }

    public static final class CallFrame {
        final String executionId;
        final String callId;
        final String parentCallId;
        final List<String> effects = new CopyOnWriteArrayList<>();

        CallFrame(String executionId, String callId, String parentCallId) {
            this.executionId = executionId;
            this.callId = callId;
            this.parentCallId = parentCallId;
        }
    }

    public static final class CoreRuntime implements RuntimeBindings, OperationLookup {
        private final String sessionId;
        private final AtomicLong callSeq = new AtomicLong(0);
        private final ThreadLocal<Deque<CallFrame>> callStack = ThreadLocal.withInitial(ArrayDeque::new);
        private final ThreadLocal<String> boundExecutionId = new ThreadLocal<>();
        private final Map<String, Operation<?, ?>> registry = new ConcurrentHashMap<>();
        private final Map<String, List<CallObservation>> observationsByExec = new ConcurrentHashMap<>();
        private final Logger julLogger;
        private final FileHandler logHandler;

        public CoreRuntime(String sessionId, Path logFile) throws IOException {
            this.sessionId = sessionId;
            this.julLogger = Logger.getLogger("escoria.proof.observations." + sessionId);
            this.julLogger.setUseParentHandlers(false);
            this.julLogger.setLevel(Level.INFO);
            this.logHandler = new FileHandler(logFile.toAbsolutePath().toString(), true);
            this.logHandler.setEncoding("UTF-8");
            this.logHandler.setFormatter(new Formatter() {
                @Override
                public String format(LogRecord record) {
                    return record.getMessage() + "\n";
                }
            });
            this.julLogger.addHandler(this.logHandler);
        }

        public void register(Operation<?, ?> op) {
            registry.put(op.id(), op);
        }

        public Operation<?, ?> getOperation(String id) {
            return registry.get(id);
        }

        public void bindExecution(String executionId) {
            boundExecutionId.set(executionId);
        }

        public void clearExecution() {
            boundExecutionId.remove();
            callStack.remove();
        }

        public CallFrame currentFrame() {
            Deque<CallFrame> stack = callStack.get();
            return stack.isEmpty() ? null : stack.peek();
        }

        public List<CallObservation> observations(String executionId) {
            List<CallObservation> list = observationsByExec.get(executionId);
            return list == null ? List.of() : List.copyOf(list);
        }

        public void closeLog() {
            logHandler.flush();
            logHandler.close();
        }

        @Override
        public OperationLookup operations() {
            return this;
        }

        @Override
        @SuppressWarnings("unchecked")
        public <F extends OperationCall<?, ?>> F require(String id, Class<F> contract) {
            Operation<?, ?> op = registry.get(id);
            if (op == null || !contract.isInstance(op)) {
                throw new IllegalArgumentException("Missing or incompatible operation: " + id);
            }
            return (F) op;
        }

        @Override
        @SuppressWarnings("unchecked")
        public <I, O> OperationCall<I, O> require(String id, Class<I> inputType, Class<O> outputType) {
            Operation<?, ?> op = registry.get(id);
            if (op == null) {
                throw new IllegalArgumentException("Missing operation: " + id);
            }
            return (OperationCall<I, O>) op;
        }

        @Override
        public <I, O> O observe(Operation<I, O> operation, I input, CheckedWork<O> body) throws Exception {
            String execId = boundExecutionId.get();
            if (execId == null) {
                throw new IllegalStateException("No executionId bound to current thread");
            }
            Deque<CallFrame> stack = callStack.get();
            String parentCallId = stack.isEmpty() ? null : stack.peek().callId;
            String callId = "c" + callSeq.incrementAndGet();
            CallFrame frame = new CallFrame(execId, callId, parentCallId);
            stack.push(frame);
            long start = System.nanoTime();
            O result = null;
            String errorMsg = null;
            try {
                result = body.run();
                return result;
            } catch (Throwable t) {
                errorMsg = t.getClass().getName() + ": " + t.getMessage();
                throw t;
            } finally {
                long elapsed = System.nanoTime() - start;
                stack.pop();
                String inType = input == null ? "null" : input.getClass().getName();
                String outType = result == null ? "null" : result.getClass().getName();
                CallObservation obs = new CallObservation(
                        sessionId,
                        execId,
                        callId,
                        parentCallId,
                        operation.id(),
                        inType,
                        toJsonSafe(input),
                        outType,
                        toJsonSafe(result),
                        errorMsg,
                        elapsed,
                        new ArrayList<>(frame.effects));
                observationsByExec
                        .computeIfAbsent(execId, k -> new CopyOnWriteArrayList<>())
                        .add(obs);
                Map<String, Object> logEntry = new LinkedHashMap<>();
                logEntry.put("ts", Instant.now().toString());
                logEntry.putAll(obs.toMap());
                julLogger.info(MiniJson.stringify(logEntry));
            }
        }

        @Override
        public void reportEffect(String description) {
            CallFrame frame = currentFrame();
            if (frame != null && description != null) {
                frame.effects.add(description);
            }
        }

        private static Object toJsonSafe(Object v) {
            if (v == null || v instanceof String || v instanceof Number || v instanceof Boolean
                    || v instanceof Map<?, ?> || v instanceof Iterable<?>) {
                return v;
            }
            return String.valueOf(v);
        }
    }
}
