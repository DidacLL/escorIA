package escoria.core;

import java.net.ServerSocket;

public class CoreServer {
    private final Core core;
    private ServerSocket socket;

    public void start();
    public void stop();
}
