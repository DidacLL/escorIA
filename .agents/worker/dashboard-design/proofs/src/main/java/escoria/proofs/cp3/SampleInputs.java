package escoria.proofs.cp3;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public final class SampleInputs {

    private SampleInputs() {
    }

    public record DocumentSpec(
            Path sourcePath,
            Optional<String> encodingHint
    ) {
    }

    public record CriteriaSpec(
            BigDecimal threshold,
            Map<String, Long> termWeights
    ) {
    }

    public record TagEntry(
            String tag,
            int priority
    ) {
    }

    public record SampleInvocationInput(
            DocumentSpec document,
            CriteriaSpec criteria,
            List<TagEntry> entries
    ) {
    }
}
