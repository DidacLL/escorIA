package escoria.families;

import escoria.core.Core;
import escoria.core.Family;
import escoria.core.Operation;
import escoria.operations.LexicalEvidenceJudge;
import escoria.operations.LlmEvidenceJudge;
import escoria.operations.OnnxNliJudge;
import escoria.toolkit.LlamaClient;
import escoria.toolkit.ModelConfig;

/**
 * Family for judging whether a premise supports, contradicts, or is neutral toward a hypothesis.
 */
public interface EvidenceJudge extends Family<EvidenceJudge.Input, EvidenceJudge.Result> {

    enum Verdict { SUPPORTED, CONTRADICTED, NEUTRAL }

    record Input(String premise, String hypothesis) {}

    record Result(Verdict verdict, double confidence, String explanation) {}

    /** Fastest implementation (deterministic lexical/negation heuristic). */
    static Class<? extends Operation<Input, Result>> fastest() {
        return LexicalEvidenceJudge.class;
    }

    /** Most capable available implementation: ONNX NLI cross-encoder, else local LLM, else lexical. */
    static Operation<Input, Result> best(Core core) {
        if (ModelConfig.hasExistingPaths("nli.onnx.model", "nli.onnx.tokenizer")) {
            return new OnnxNliJudge(core);
        }
        if (LlamaClient.isReachable()) {
            return new LlmEvidenceJudge(core);
        }
        return new LexicalEvidenceJudge(core);
    }

    /** Adaptive selector preferring local NLI ONNX when configured, else lexical heuristic. */
    static Operation<Input, Result> adaptive(Core core) {
        if (ModelConfig.hasExistingPaths("nli.onnx.model", "nli.onnx.tokenizer")) {
            return new OnnxNliJudge(core);
        }
        return new LexicalEvidenceJudge(core);
    }
}
