package escoria.callable.semantic;

import java.util.Objects;

public record JudgeRequest(String evidence, TextCriterion criterion) {
    public JudgeRequest {
        Objects.requireNonNull(evidence, "evidence");
        Objects.requireNonNull(criterion, "criterion");
    }
}
