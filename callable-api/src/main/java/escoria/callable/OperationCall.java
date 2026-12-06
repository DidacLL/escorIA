package escoria.callable;

public interface OperationCall<I, O> {
    O call(I input) throws Exception;
}
