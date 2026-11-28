package escoria.proof.callable.builtins;

/**
 * Separate constructor dependency delivered ONLY to the built-in owner-input Operation,
 * kept outside RuntimeBindings as specified in CALLABLES-TECHNICAL.md.
 */
@FunctionalInterface
public interface OwnerPromptBridge {
    <A> A requestOwner(String prompt, Class<A> answerType) throws Exception;
}
