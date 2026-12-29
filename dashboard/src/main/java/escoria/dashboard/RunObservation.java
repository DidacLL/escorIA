package escoria.dashboard;

import escoria.protocol.RunSummary;
import escoria.protocol.RunSummaryUpdate;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;

/** Frontend cache of current Run summaries and, when selected, persisted Run history. */
final class RunObservation {
    private static final Comparator<RunSummary> NEWEST_FIRST = Comparator.comparing(
        RunSummary::startedAt, Comparator.nullsFirst(Comparator.reverseOrder())
    ).thenComparing(RunSummary::id);

    record Update(long generation, List<RunSummary> history, boolean reset, RunSummaryUpdate session) {}

    private final LinkedHashMap<UUID, RunSummary> entries = new LinkedHashMap<>();
    private List<RunSummary> runs = List.of();
    private long revision;
    private long generation = -1;
    private boolean history;

    /**
     * Captures the current cursor on the FX thread. The request uses a fresh snapshot after
     * reconnect, after a mode change, or on explicit Refresh. Full history is fetched only then.
     */
    CoreRequest.Request<Update> request(boolean includeHistory, boolean force) {
        long previousGeneration = generation;
        long previousRevision = revision;
        boolean modeChanged = history != includeHistory;
        return client -> {
            long currentGeneration = CoreRequest.connectionGeneration();
            boolean reset = force || modeChanged || currentGeneration != previousGeneration;
            List<RunSummary> persisted = includeHistory && reset ? client.getRunSummaries() : List.of();
            var update = client.getSessionRunSummaries(reset ? 0 : previousRevision);
            return new Update(currentGeneration, persisted, reset, update);
        };
    }

    /** Updates the FX-side cache, avoiding list rebuilds for idle polls. */
    boolean apply(Update update, boolean includeHistory) {
        boolean changed = update.reset();
        if (update.reset()) {
            entries.clear();
            for (var run : update.history()) entries.put(run.id(), run);
        }
        for (var run : update.session().summaries()) {
            var previous = entries.put(run.id(), run);
            changed |= !run.equals(previous);
        }
        revision = update.session().revision();
        generation = update.generation();
        history = includeHistory;
        if (changed) runs = entries.values().stream().sorted(NEWEST_FIRST).toList();
        return changed;
    }

    List<RunSummary> runs() {
        return runs;
    }
}
