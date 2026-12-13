package org.escoria.core;

import com.fasterxml.jackson.databind.JsonNode;
import org.escoria.protocol.LocalProtocol.Execution;
import org.escoria.protocol.LocalProtocol.OperationDescription;
import org.escoria.protocol.LocalProtocol.Question;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.logging.Level;
import java.util.logging.Logger;

import static org.escoria.protocol.LocalProtocol.JSON;

/** Owns the available objects and executions, independently of any frontend connection. */
public final class Core implements AutoCloseable {
    private static final Logger LOG = Logger.getLogger(Core.class.getName());

    private final OperationCatalog catalog = new OperationCatalog();
    private final ConcurrentMap<String, Execution> executions = new ConcurrentHashMap<>();
    private final ConcurrentMap<String, Question> questions = new ConcurrentHashMap<>();
    private final ConcurrentMap<String, CompletableFuture<String>> answers = new ConcurrentHashMap<>();
    private final ExecutorService workers = Executors.newVirtualThreadPerTaskExecutor();

    /** Register during startup, before accepting client connections. */
    public void register(Operation<?, ?> operation) {
        catalog.add(operation);
    }

    public List<OperationDescription> available() { return catalog.descriptions(); }
    public List<Execution> executions() { return List.copyOf(executions.values()); }
    public List<Question> questions() { return List.copyOf(questions.values()); }

    public Execution execution(String id) {
        var execution = executions.get(id);
        if (execution == null) throw new IllegalArgumentException("Unknown execution: " + id);
        return execution;
    }

    /** Convert the input before accepting the work, then execute it on an independent worker. */
    public String execute(String id, JsonNode input) {
        var entry = catalog.get(id);
        Object value = JSON.convertValue(input, entry.input());
        String run = UUID.randomUUID().toString();
        String started = Instant.now().toString();
        executions.put(run, new Execution(run, id, "running", started, null, null, null));
        workers.submit(() -> execute(entry, value, run, id, started));
        return run;
    }

    private void execute(OperationCatalog.Entry entry, Object value, String run, String id, String started) {
        Owner.CURRENT.set(prompt -> ask(run, prompt));
        try {
            Object result = entry.operation().execute(value);
            // Serialization is a separate boundary: Java calls between Operations need no JSON.
            JsonNode json;
            try {
                json = JSON.valueToTree(result);
            } catch (IllegalArgumentException ex) {
                throw new IllegalStateException("Operation returned, but its result could not be represented as JSON", ex);
            }
            executions.put(run, new Execution(run, id, "completed", started, Instant.now().toString(), json, null));
            LOG.info(() -> "Execution " + run + " completed: " + id);
        } catch (Throwable ex) {
            executions.put(run, new Execution(run, id, "failed", started, Instant.now().toString(), null, ex.toString()));
            LOG.log(Level.WARNING, "Execution " + run + " failed: " + id, ex);
        } finally {
            Owner.CURRENT.remove();
        }
    }

    private String ask(String run, String prompt) {
        String id = UUID.randomUUID().toString();
        var answer = new CompletableFuture<String>();
        answers.put(id, answer);
        questions.put(id, new Question(id, run, prompt));
        try {
            return answer.get();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interaction interrupted", ex);
        } catch (ExecutionException ex) {
            throw new IllegalStateException("Interaction failed", ex.getCause());
        } finally {
            questions.remove(id);
            answers.remove(id);
        }
    }

    public void answer(String id, String value) {
        var answer = answers.get(id);
        if (answer == null || !answer.complete(value)) throw new IllegalArgumentException("Unknown or answered question: " + id);
        questions.remove(id);
    }

    @Override public void close() {
        workers.shutdownNow();
    }
}
