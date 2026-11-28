package escoria.proof.callable.runtime;

import java.util.List;

public record CallRecord(
        String executionId,
        long callId,
        Long parentCallId,
        String operationId,
        String implementationClass,
        String threadName,
        boolean virtualThread,
        String inputType,
        String inputSnapshot,
        String outputType,
        String outputSnapshot,
        String failureType,
        String failureMessage,
        long elapsedNanos,
        List<String> effects) {

    public boolean succeeded() {
        return failureType == null;
    }
}
