package org.escoria.core;

import com.fasterxml.jackson.databind.*;
import java.lang.reflect.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.logging.*;
import static org.escoria.protocol.LocalProtocol.JSON;

/** Resident registry and independent execution lifecycle. */
public final class Core implements AutoCloseable {
    public record Description(String id, String inputType, String outputType, JsonNode inputStructure, JsonNode outputStructure) {}
    public record Execution(String id, String operation, String status, String started, String finished, JsonNode result, String error) {}
    public record Question(String id, String execution, String prompt) {}
    private record Entry(Operation<Object,Object> instance, Method method, Description description) {}
    private static final Logger LOG = Logger.getLogger(Core.class.getName());
    private final Map<String,Entry> operations = new LinkedHashMap<>();
    private final ConcurrentMap<String,Execution> executions = new ConcurrentHashMap<>();
    private final ConcurrentMap<String,Question> questions = new ConcurrentHashMap<>();
    private final ConcurrentMap<String,CompletableFuture<String>> answers = new ConcurrentHashMap<>();
    private final ExecutorService workers = Executors.newVirtualThreadPerTaskExecutor();

    @SuppressWarnings("unchecked")
    public void register(Operation<?,?> operation) {
        Method method = Arrays.stream(operation.getClass().getMethods()).filter(m -> m.getName().equals("execute") && !m.isBridge() && m.getParameterCount()==1).findFirst().orElseThrow();
        String id = operation.getClass().getName();
        var description = new Description(id, method.getGenericParameterTypes()[0].getTypeName(), method.getGenericReturnType().getTypeName(), structure(method.getGenericParameterTypes()[0]), structure(method.getGenericReturnType()));
        if (operations.putIfAbsent(id,new Entry((Operation<Object,Object>)operation,method,description)) != null) throw new IllegalArgumentException("Duplicate operation " + id);
    }
    private JsonNode structure(Type type) {
        var result = JSON.createObjectNode(); var jt = JSON.getTypeFactory().constructType(type);
        result.put("type",jt.toCanonical());
        if (jt.isCollectionLikeType()) result.set("element", structure(jt.getContentType()));
        else if (jt.isMapLikeType()) result.put("valueType",jt.getContentType().toCanonical());
        else if (jt.getRawClass().isRecord()) {
            var fields = result.putObject("fields");
            for (var c : jt.getRawClass().getRecordComponents()) fields.put(c.getName(),c.getGenericType().getTypeName());
        }
        return result;
    }
    public List<Description> available() { return operations.values().stream().map(Entry::description).toList(); }
    public List<Execution> executions() { return List.copyOf(executions.values()); }
    public List<Question> questions() { return List.copyOf(questions.values()); }
    public Execution execution(String id) { var e=executions.get(id); if(e==null) throw new IllegalArgumentException("Unknown execution " + id); return e; }
    public String execute(String id, JsonNode input) {
        Entry entry=operations.get(id); if(entry==null) throw new IllegalArgumentException("Unknown operation " + id);
        Object value=JSON.convertValue(input,JSON.getTypeFactory().constructType(entry.method.getGenericParameterTypes()[0]));
        String run=UUID.randomUUID().toString(); String start=Instant.now().toString();
        executions.put(run,new Execution(run,id,"running",start,null,null,null));
        workers.submit(() -> {
            Owner.CURRENT.set(prompt -> ask(run,prompt));
            try {
                Object result=entry.instance.execute(value);
                JsonNode json=JSON.valueToTree(result);
                executions.put(run,new Execution(run,id,"completed",start,Instant.now().toString(),json,null));
                LOG.info(() -> "Execution " + run + " completed: " + id);
            } catch (Throwable ex) {
                executions.put(run,new Execution(run,id,"failed",start,Instant.now().toString(),null,ex.toString()));
                LOG.log(Level.WARNING,"Execution " + run + " failed: " + id,ex);
            } finally { Owner.CURRENT.remove(); }
        });
        return run;
    }
    private String ask(String run, String prompt) {
        String id=UUID.randomUUID().toString(); var answer=new CompletableFuture<String>();
        answers.put(id,answer); questions.put(id,new Question(id,run,prompt));
        try { return answer.get(); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new IllegalStateException("Interaction interrupted",e); }
        catch (ExecutionException e) { throw new IllegalStateException(e); }
        finally { questions.remove(id); answers.remove(id); }
    }
    public void answer(String id,String value) {
        var answer=answers.get(id); if(answer==null || !answer.complete(value)) throw new IllegalArgumentException("Unknown or answered question " + id);
        questions.remove(id);
    }
    public void close() { workers.shutdownNow(); }
}
