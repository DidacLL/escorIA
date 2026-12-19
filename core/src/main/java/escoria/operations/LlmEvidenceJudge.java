package escoria.operations;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.EvidenceJudge;
import escoria.toolkit.LlamaClient;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Premise/hypothesis evidence judgment using any local {@code llama-server}.
 */
public class LlmEvidenceJudge extends Operation<EvidenceJudge.Input, EvidenceJudge.Result>
    implements EvidenceJudge {

    public LlmEvidenceJudge(Core core) {
        super(core);
    }

    @Override
    public EvidenceJudge.Result execute(EvidenceJudge.Input input, Consumer<EvidenceJudge.Result> output) {
        String prompt = "Premise: " + input.premise()
            + "\nHypothesis: " + input.hypothesis()
            + "\nReply on the first line with exactly one of: SUPPORTED, CONTRADICTED, NEUTRAL. "
            + "On the second line give a brief reason.";
        try {
            String raw = LlamaClient.chat(
                "Judge strictly whether the premise supports, contradicts, or is neutral toward the hypothesis.",
                prompt,
                0.0,
                96
            ).strip();

            String firstLine = raw.lines().findFirst().orElse("").toUpperCase(Locale.ROOT);
            Verdict verdict = firstLine.contains("CONTRADICT") ? Verdict.CONTRADICTED
                : firstLine.contains("SUPPORT") ? Verdict.SUPPORTED
                : Verdict.NEUTRAL;
            return new EvidenceJudge.Result(verdict, 1.0, raw);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("LLM judgment interrupted", interrupted);
        }
    }
}
