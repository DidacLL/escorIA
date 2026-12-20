package escoria.families;

import escoria.core.Family;

/** Evaluates the relationship between a premise and a hypothesis. */
public interface EvidenceJudge extends Family<EvidenceJudge.Input, EvidenceJudge.Result> {

    enum Verdict { SUPPORTED, CONTRADICTED, NEUTRAL, UNRESOLVED }

    record Input(String premise, String hypothesis) {}

    /** Score reported by the selected method. Unresolved evaluations carry no score. */
    record Result(Verdict verdict, Double score, String explanation) {}
}
