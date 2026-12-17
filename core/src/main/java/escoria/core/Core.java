package escoria.core;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class Core {
    private Set<Class<? extends Operation<?, ?>>> operations;
    private Map<UUID, Run> activeRuns;
    private Database database;
    private CoreServer server;

    public static void main(String[] args);
    public void start();
    public void stop();

    public <I, O> UUID run(Operation<I, O> operation, I input);
    public Run getRun(UUID id);
}
