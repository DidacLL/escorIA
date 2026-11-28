package escoria.proof.callable.api;

public interface OperationCall<I, O> {
    O call(I input) throws Exception;
}
