package escoria.families;

import escoria.core.Core;
import escoria.core.Family;
import escoria.core.Operation;
import escoria.operations.LexicalEvidenceJudge;
import escoria.operations.LlmEvidenceJudge;
import escoria.operations.OnnxNliJudge;
import escoria.toolkit.LlamaRuntime;
import escoria.toolkit.ModelConfig;
import escoria.toolkit.SystemResources;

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

    /** Most capable available implementation: in-process ONNX NLI, else local LLM, else lexical. */
    static Class<? extends Operation<Input, Result>> best(Core core) {
        if (ModelConfig.hasExistingPaths("nli.onnx.model", "nli.onnx.tokenizer")) {
            return OnnxNliJudge.class;
        }
        if (LlamaRuntime.isConfigured()) {
            return LlmEvidenceJudge.class;
        }
        return LexicalEvidenceJudge.class;
    }

    /** Adaptive selector preferring in-process ONNX NLI when headroom allows, else lexical heuristic. */
    static Class<? extends Operation<Input, Result>> adaptive(Core core) {
        if (!SystemResources.isUnderLoad(1024)
            && ModelConfig.hasExistingPaths("nli.onnx.model", "nli.onnx.tokenizer")) {
            return OnnxNliJudge.class;
        }
        return LexicalEvidenceJudge.class;
    }
}
