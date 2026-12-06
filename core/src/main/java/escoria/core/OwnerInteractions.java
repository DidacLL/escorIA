package escoria.core;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;

import static escoria.protocol.LocalProtocol.requireText;

final class OwnerInteractions {
    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;

    private record Interaction(ObjectNode question, CompletableFuture<String> answer) {}

    private final ConcurrentHashMap<String, Interaction> pending = new ConcurrentHashMap<>();
    private final ExecutionTrace trace;

    OwnerInteractions(ExecutionTrace trace) {
        this.trace = trace;
    }

    String requestOwner(String prompt, Class<String> answerType) throws InterruptedException {
        var call = trace.current();
        if (call == null) throw new IllegalStateException("An owner question requires an active call");

        var id = UUID.randomUUID().toString();
        var execution = call.execution();
        var question = JSON.objectNode().put("interactionId", id).put("executionId", execution.id())
                .put("callId", call.id()).put("operationId", call.operationId()).put("prompt", prompt);
        var interaction = new Interaction(question, new CompletableFuture<>());
        execution.waiting().incrementAndGet();
        pending.put(id, interaction);
        try {
            trace.event("interaction.requested", question);
            trace.changed(execution.id());
            return answerType.cast(interaction.answer().get());
        } catch (ExecutionException impossible) {
            // The future is completed only with a validated String.
            throw new IllegalStateException(impossible.getCause());
        } finally {
            pending.remove(id, interaction);
            execution.waiting().decrementAndGet();
            trace.changed(execution.id());
        }
    }

    ObjectNode list() {
        var result = JSON.objectNode();
        var questions = result.putArray("interactions");
        pending.values().forEach(interaction -> questions.add(interaction.question()));
        return result;
    }

    ObjectNode reply(ObjectNode params) {
        String id = requireText(params, "interactionId");
        String answer = requireText(params, "answer");
        var interaction = pending.remove(id);
        if (interaction == null) throw new IllegalArgumentException("Unknown or already answered interaction: " + id);
        interaction.answer().complete(answer);
        return JSON.objectNode().put("interactionId", id);
    }
}
