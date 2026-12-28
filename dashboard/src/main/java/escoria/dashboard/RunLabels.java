package escoria.dashboard;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import escoria.protocol.OperationDTO;
import escoria.protocol.RunSummary;

/** Presentation metadata for live and historical Runs, keyed by their stable class identities. */
final class RunLabels {
    private static final DateTimeFormatter LOCAL_TIME =
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());

    private final Map<String, OperationDTO> operations = new HashMap<>();
    private final DashboardOrganization organization;

    RunLabels() {
        this(null);
    }

    RunLabels(DashboardOrganization organization) {
        this.organization = organization;
    }

    void update(List<OperationDTO> discovered) {
        operations.clear();
        for (var operation : discovered) {
            operations.put(operation.className(), operation);
        }
    }

    OperationDTO operation(String className) {
        return operations.get(className);
    }

    String title(String className) {
        var operation = operation(className);
        var title = operation == null ? null : operation.title();
        if (organization != null) {
            return organization.displayName(className, title);
        }
        return title == null || title.isBlank() ? ClassNames.display(className) : title;
    }

    static String time(Instant instant) {
        return instant == null ? "Not started" : LOCAL_TIME.format(instant);
    }

    static String state(RunSummary run) {
        return run.failed() ? "Failed"
            : run.finishedAt() != null ? "Completed"
            : run.startedAt() == null ? "Queued"
            : "Unfinished";
    }
}
