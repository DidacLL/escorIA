package escoria.families;

import escoria.core.Family;

/** Evaluates whether a supplied premise supports or contradicts a hypothesis. */
public interface EvidenceJudge extends Family<EvidenceJudge.Input, EvidenceJudge.Result> {

    enum Verdict { SUPPORTED, CONTRADICTED, NEUTRAL, UNRESOLVED }

    record Input(String premise, String hypothesis) {}

    /** The optional score describes the selected method's result. It is not a shared confidence scale. */
    record Result(Verdict verdict, Double score, String explanation) {}
}
