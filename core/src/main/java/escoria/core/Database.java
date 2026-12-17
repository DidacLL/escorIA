package escoria.core;

import java.nio.file.Path;
import java.sql.Connection;
import java.util.UUID;

public class Database {
    private Path path;
    private Connection connection;

    public void open();
    public void close();

    void recordRun(Run run);
    void recordIntermediateOutput(UUID id, int index, Object output);
    void finishRun(Run run);
    void saveCheckpoint(UUID id, int position, Object[] values);

    // Historical Run queries.
    // Interrupted Run and checkpoint retrieval.
}
