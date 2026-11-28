package escoria.proof.callable.api;

@FunctionalInterface
public interface CheckedWork<O> {
    O run() throws Exception;
}
