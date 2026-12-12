package org.escoria.core;

import com.fasterxml.jackson.databind.JsonNode;
import org.escoria.protocol.LocalProtocol.Execution;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.escoria.protocol.LocalProtocol.JSON;
import static org.junit.jupiter.api.Assertions.*;

class CoreTest {
    abstract static class Parent<T> extends Operation<T, String> {
        @Override public String execute(T value) { return value.getClass().getName() + ":" + value; }
    }
    static final class NumberOperation extends Parent<Integer> {}
    static final class TimeOperation extends Operation<Instant, Instant> {
        @Override public Instant execute(Instant value) { return value.plusSeconds(1); }
    }
    static final class AskingOperation extends Operation<String, String> {
        @Override public String execute(String value) { return value + ":" + Owner.ask(value); }
    }

    @Test void resolvesInheritedGenericInputAndRejectsAnInvalidValue() {
        try (var core = new Core()) {
            core.register(new NumberOperation());
            String id = NumberOperation.class.getName();
            assertThrows(IllegalArgumentException.class, () -> core.execute(id, JSON.valueToTree("not an integer")));
            String run = core.execute(id, JSON.valueToTree(42));
            assertEquals("java.lang.Integer:42", completed(core, run).result().asText());
        }
    }

    @Test void javaTimeValuesRoundTripAcrossTheBoundary() {
        try (var core = new Core()) {
            core.register(new TimeOperation());
            String run = core.execute(TimeOperation.class.getName(), JSON.valueToTree("2026-12-13T00:00:00Z"));
            assertEquals("2026-12-13T00:00:01Z", completed(core, run).result().asText());
        }
    }

    @Test void separatelyWaitingExecutionsReceiveTheirOwnAnswers() {
        try (var core = new Core()) {
            core.register(new AskingOperation());
            String id = AskingOperation.class.getName();
            String first = core.execute(id, JSON.valueToTree("first"));
            String second = core.execute(id, JSON.valueToTree("second"));
            assertTimeoutPreemptively(Duration.ofSeconds(5), () -> {
                while (core.questions().size() != 2) Thread.sleep(5);
            });
            for (var question : core.questions()) core.answer(question.id(), "answer-" + question.prompt());
            assertEquals("first:answer-first", completed(core, first).result().asText());
            assertEquals("second:answer-second", completed(core, second).result().asText());
            assertTrue(core.questions().isEmpty());
        }
    }

    private static Execution completed(Core core, String run) {
        return assertTimeoutPreemptively(Duration.ofSeconds(5), () -> {
            Execution execution;
            while ((execution = core.execution(run)).status().equals("running")) Thread.sleep(5);
            assertEquals("completed", execution.status(), execution.error());
            return execution;
        });
    }
}
