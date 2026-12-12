package org.escoria.core;

import java.nio.file.*;
import java.util.logging.*;

public final class Main {
    public static void main(String[] args) throws Exception {
        Path home=Path.of(args.length>0 ? args[0] : "escoria-data").toAbsolutePath();
        int port=args.length>1 ? Integer.parseInt(args[1]) : 47831;
        Files.createDirectories(home);
        var log=new FileHandler(home.resolve("core.log").toString(),true); log.setFormatter(new SimpleFormatter());
        Logger.getLogger("").addHandler(log);
        Core core=new Core();
        for (var operation : Operations.create()) core.register(operation);
        for (var routine : RoutineLoader.load(home)) core.register(routine);
        CoreServer server=new CoreServer(core,port);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> { try { server.close(); core.close(); } catch(Exception e) { e.printStackTrace(); } }));
        System.out.println("Core listening on loopback port " + server.port() + "; data: " + home);
        server.serve();
    }
}
