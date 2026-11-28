package escoria.proofs.cp2;

import java.util.List;

public final class CallObservationNode {

    public enum Status {
        IN_PROGRESS,
        RETURNED,
        THROWN
    }

    private final String executionId;
    private final String callId;
    private final String parentCallId;
    private final boolean unboundThread;
    private final String threadName;
    private final String operationId;
    private final String implementationId;
    private Status status;
    private long elapsedNanos;
    private String entryInputPayload;
    private String exitOutcomePayload;
    private List<String> reportedEffects;

    public CallObservationNode(
            String executionId,
            String callId,
            String parentCallId,
            boolean unboundThread,
            String threadName,
            String operationId,
            String implementationId,
            Status status,
            long elapsedNanos,
            String entryInputPayload,
            String exitOutcomePayload,
            List<String> reportedEffects
    ) {
        this.executionId = executionId;
        this.callId = callId;
        this.parentCallId = parentCallId;
        this.unboundThread = unboundThread;
        this.threadName = threadName;
        this.operationId = operationId;
        this.implementationId = implementationId;
        this.status = status;
        this.elapsedNanos = elapsedNanos;
        this.entryInputPayload = entryInputPayload;
        this.exitOutcomePayload = exitOutcomePayload;
        this.reportedEffects = reportedEffects;
    }

    public String getExecutionId() { return executionId; }
    public String getCallId() { return callId; }
    public String getParentCallId() { return parentCallId; }
    public boolean isUnboundThread() { return unboundThread; }
    public String getThreadName() { return threadName; }
    public String getOperationId() { return operationId; }
    public String getImplementationId() { return implementationId; }
    public Status getStatus() { return status; }
    public long getElapsedNanos() { return elapsedNanos; }
    public String getEntryInputPayload() { return entryInputPayload; }
    public String getExitOutcomePayload() { return exitOutcomePayload; }
    public List<String> getReportedEffects() { return reportedEffects; }

    public void updateOutcome(Status status, long elapsedNanos, String exitOutcomePayload, List<String> effects) {
        this.status = status;
        this.elapsedNanos = elapsedNanos;
        this.exitOutcomePayload = exitOutcomePayload;
        this.reportedEffects = effects;
    }

    public String displayOperationLabel() {
        String base = operationId + " [" + implementationId + "]";
        if (unboundThread) {
            return "[Unbound Thread: " + threadName + "] " + base;
        }
        return base;
    }

    public String summaryPreview() {
        int inLen = entryInputPayload != null ? entryInputPayload.length() : 0;
        int outLen = exitOutcomePayload != null ? exitOutcomePayload.length() : 0;
        int effCount = reportedEffects != null ? reportedEffects.size() : 0;
        return String.format("in=%dB out=%dB effects=%d", inLen, outLen, effCount);
    }
}
