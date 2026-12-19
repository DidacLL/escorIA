package escoria.operations;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.EvidenceJudge;
import escoria.toolkit.LlamaRuntime;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.function.Consumer;

/**
 * Grammar-constrained local LLM evidence judgment via {@link LlamaRuntime}.
 * Restricts decoding via GBNF strictly to {@code SUPPORTED}, {@code CONTRADICTED}, or {@code NEUTRAL}.
 */
public class LlmEvidenceJudge extends Operation<EvidenceJudge.Input, EvidenceJudge.Result>
    implements EvidenceJudge {

    private static final String VERDICT_GRAMMAR =
        LlamaRuntime.literalChoiceGrammar(List.of("SUPPORTED", "CONTRADICTED", "NEUTRAL"));

    public LlmEvidenceJudge(Core core) {
        super(core);
    }

    @Override
    public EvidenceJudge.Result execute(EvidenceJudge.Input input, Consumer<EvidenceJudge.Result> output) {
        String prompt = "Judge whether the premise supports, contradicts, or is neutral toward the hypothesis.\n"
            + "Premise: " + input.premise() + "\n"
            + "Hypothesis: " + input.hypothesis() + "\n"
            + "Verdict: ";
        try {
            String raw = LlamaRuntime.complete(prompt, 0.0, 12, VERDICT_GRAMMAR).strip();
            Verdict verdict = switch (raw) {
                case "SUPPORTED" -> Verdict.SUPPORTED;
                case "CONTRADICTED" -> Verdict.CONTRADICTED;
                default -> Verdict.NEUTRAL;
            };
            return new EvidenceJudge.Result(verdict, 1.0, "Grammar-constrained llama.cpp verdict: " + raw);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("LLM judgment interrupted", interrupted);
        }
    }
}
