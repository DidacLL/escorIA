package escoria.dashboard;

import escoria.protocol.RunSummary;
import escoria.protocol.RunSummaryUpdate;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RunObservationTest {
    @Test
    void sessionUpdatesPreservePersistedHistoryAndAvoidIdleRebuilds() {
        var observation = new RunObservation();
        var historical = run(Instant.EPOCH, Instant.EPOCH);
        var active = run(Instant.ofEpochSecond(1), null);
        assertTrue(observation.apply(update(1, true, List.of(historical), 1, active), true));
        assertEquals(List.of(active, historical), observation.runs());

        var prior = observation.runs();
        assertFalse(observation.apply(update(1, false, List.of(), 1), true));
        assertSame(prior, observation.runs());

        var completed = new RunSummary(active.id(), null, active.operationClass(), active.startedAt(),
            Instant.ofEpochSecond(2), false);
        assertTrue(observation.apply(update(1, false, List.of(), 2, completed), true));
        assertEquals(List.of(completed, historical), observation.runs());

        var next = run(Instant.ofEpochSecond(3), null);
        assertTrue(observation.apply(update(2, true, List.of(), 1, next), false));
        assertEquals(List.of(next), observation.runs());
    }

    private static RunSummary run(Instant start, Instant finish) {
        return new RunSummary(UUID.randomUUID(), null, "Operation", start, finish, false);
    }

    private static RunObservation.Update update(long generation, boolean reset, List<RunSummary> history,
                                                 long revision, RunSummary... changed) {
        return new RunObservation.Update(generation, history, reset, new RunSummaryUpdate(revision, List.of(changed)));
    }
}
