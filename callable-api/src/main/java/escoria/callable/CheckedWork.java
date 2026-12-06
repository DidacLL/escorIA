package escoria.callable;

@FunctionalInterface
public interface CheckedWork<O> {
    O run() throws Exception;
}
