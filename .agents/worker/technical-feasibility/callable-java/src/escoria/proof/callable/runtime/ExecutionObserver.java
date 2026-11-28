package escoria.proof.callable.runtime;

import escoria.proof.callable.api.CheckedWork;
import escoria.proof.callable.api.Operation;
import escoria.proof.callable.api.OperationLookup;
import escoria.proof.callable.api.RuntimeBindings;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Minimal RuntimeBindings implementation exercising:
 * - ThreadLocal synchronous call nesting + execution context binding/cleanup
 * - Recording of calls from unbound owner-created threads without NPE or silent drop
 * - Pre-mutation entry/exit value snapshots
 * - Exact return value and Exception/Error propagation
 * - Explicit reportEffect scoping to the active call
 * - java.util.logging integration
 */
public final class ExecutionObserver implements RuntimeBindings {
    public static final String UNBOUND_EXECUTION_ID = "<unbound-thread>";

    private static final class ActiveCall {
        final long callId;
        final List<String> effects = new ArrayList<>();

        ActiveCall(long callId) {
            this.callId = callId;
        }
    }

    private final OperationLookup lookup;
    private final Function<Operation<?, ?>, String> idResolver;
    private final Logger logger;
    private final AtomicLong nextCallId = new AtomicLong(1);
    private final ThreadLocal<String> currentExecutionId = new ThreadLocal<>();
    private final ThreadLocal<Deque<ActiveCall>> callStack =
            ThreadLocal.withInitial(ArrayDeque::new);
    private final List<CallRecord> records = new CopyOnWriteArrayList<>();

    public ExecutionObserver(
            OperationLookup lookup,
            Function<Operation<?, ?>, String> idResolver,
            Logger logger) {
        this.lookup = lookup;
        this.idResolver = idResolver;
        this.logger = logger;
    }

    public <T> T runExecution(String executionId, CheckedWork<T> work) throws Exception {
        String previous = currentExecutionId.get();
        Deque<ActiveCall> stack = callStack.get();
        int depthBefore = stack.size();
        currentExecutionId.set(executionId);
        try {
            return work.run();
        } finally {
            while (stack.size() > depthBefore) {
                stack.pop();
            }
            if (previous == null) {
                currentExecutionId.remove();
                if (stack.isEmpty()) {
                    callStack.remove();
                }
            } else {
                currentExecutionId.set(previous);
            }
        }
    }

    @Override
    public OperationLookup operations() {
        return lookup;
    }

    @Override
    public <I, O> O observe(Operation<I, O> operation, I input, CheckedWork<O> body)
            throws Exception {
        String execId = currentExecutionId.get();
        if (execId == null) {
            execId = UNBOUND_EXECUTION_ID;
        }
        Deque<ActiveCall> stack = callStack.get();
        Long parentCallId = stack.isEmpty() ? null : stack.peek().callId;
        long callId = nextCallId.getAndIncrement();
        ActiveCall frame = new ActiveCall(callId);
        stack.push(frame);

        String opId = idResolver.apply(operation);
        String implClass = operation.getClass().getName();
        String inputType = input == null ? "null" : input.getClass().getName();
        String inputSnapshot = snapshot(input);
        long startNanos = System.nanoTime();

        String outputType = null;
        String outputSnapshot = null;
        String failureType = null;
        String failureMessage = null;
        try {
            O result = body.run();
            outputType = result == null ? "null" : result.getClass().getName();
            outputSnapshot = snapshot(result);
            return result;
        } catch (Throwable t) {
            failureType = t.getClass().getName();
            failureMessage = t.getMessage();
            if (t instanceof Exception e) {
                throw e;
            }
            if (t instanceof Error err) {
                throw err;
            }
            throw new RuntimeException(t);
        } finally {
            long elapsed = System.nanoTime() - startNanos;
            stack.pop();
            if (stack.isEmpty() && currentExecutionId.get() == null) {
                callStack.remove();
            }
            Thread current = Thread.currentThread();
            CallRecord record = new CallRecord(
                    execId,
                    callId,
                    parentCallId,
                    opId,
                    implClass,
                    current.getName(),
                    current.isVirtual(),
                    inputType,
                    inputSnapshot,
                    outputType,
                    outputSnapshot,
                    failureType,
                    failureMessage,
                    elapsed,
                    List.copyOf(frame.effects));
            records.add(record);
            logRecord(record);
        }
    }

    @Override
    public void reportEffect(String description) {
        Deque<ActiveCall> stack = callStack.get();
        if (!stack.isEmpty()) {
            stack.peek().effects.add(description);
        } else {
            logger.warning("reportEffect called outside active Operation boundary: " + description);
        }
    }

    public List<CallRecord> records() {
        return Collections.unmodifiableList(records);
    }

    public List<CallRecord> recordsForExecution(String executionId) {
        return records.stream()
                .filter(r -> r.executionId().equals(executionId))
                .toList();
    }

    public void clearRecords() {
        records.clear();
    }

    private void logRecord(CallRecord r) {
        if (r.succeeded()) {
            logger.log(
                    Level.INFO,
                    "exec={0} call={1} parent={2} op={3} elapsedNs={4} effects={5}",
                    new Object[] {
                        r.executionId(),
                        r.callId(),
                        r.parentCallId(),
                        r.operationId(),
                        r.elapsedNanos(),
                        r.effects()
                    });
        } else {
            logger.log(
                    Level.WARNING,
                    "exec={0} call={1} parent={2} op={3} failed={4}: {5}",
                    new Object[] {
                        r.executionId(),
                        r.callId(),
                        r.parentCallId(),
                        r.operationId(),
                        r.failureType(),
                        r.failureMessage()
                    });
        }
    }

    private static String snapshot(Object value) {
        // Explicit eager textual capture before execute() or caller can mutate the object.
        return value == null ? "null" : value.toString();
    }
}
