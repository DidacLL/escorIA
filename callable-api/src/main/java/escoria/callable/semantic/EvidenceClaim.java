package escoria.callable.semantic;

import java.util.Objects;

public record EvidenceClaim(String evidence, String claim) {
    public EvidenceClaim {
        Objects.requireNonNull(evidence, "evidence");
        Objects.requireNonNull(claim, "claim");
    }
}
