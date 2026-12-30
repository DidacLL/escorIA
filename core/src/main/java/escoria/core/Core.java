package escoria.core;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.lang.reflect.TypeVariable;
import java.net.MalformedURLException;
import java.net.URI;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.TimeUnit;
import java.util.jar.Attributes;
import java.util.jar.JarFile;
import java.util.logging.FileHandler;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;

import escoria.protocol.ApplicationPaths;
import escoria.protocol.LocalProtocol;
import escoria.protocol.Notification;
import escoria.protocol.SystemResources;

import io.github.classgraph.ClassGraph;
import io.github.classgraph.ClassInfo;

/**
 * Resident backend process of escorIA.
 *
 * <p>Owns startup and shutdown lifecycle: initializes writable directories and file logging, opens
 * SQLite ({@link Database}), discovers available {@link Operation} subclasses and {@link Family}
 * interfaces once at startup, resumes interrupted resumable Runs, and starts the local
 * {@code AF_UNIX} IPC server ({@link CoreServer}).
 *
 * <p>Core runs independently of any frontend (Dashboard, Companion) and stays free of JSON or
 * transport concerns; JSON conversion belongs strictly to {@link CoreEndpoints} and {@link Database}.
 */
public class Core {

    /** Declared Core lifecycle event emitted once Triggers and IPC are ready on startup. */
    public static final String EVENT_CORE_STARTUP = "core.startup";
    /** Declared Core lifecycle event emitted when Core begins an orderly shutdown. */
    public static final String EVENT_CORE_SHUTDOWN = "core.shutdown";

    private static final Logger logger = Logger.getLogger(Core.class.getName());
    private static final String DISCOVERY_CACHE_HEADER = "ESCORIA_DISCOVERY_CACHE_V1";

    /** Discovered concrete Operation class and its concrete {@code <I, O>} classes. */
    public record OperationInfo(
        Class<? extends Operation<?, ?>> type,
        Class<?> inputType,
        Class<?> outputType
    ) {}

    /** Discovered Family interface and its concrete {@code <I, O>} classes. */
    public record FamilyInfo(
        Class<?> type,
        Class<?> inputType,
        Class<?> outputType
    ) {}

    /** Discovered concrete Trigger subclass, its configuration class and invocation constructor. */
    public record TriggerInfo(
        Class<? extends Trigger> type,
        Class<?> configType,
        Constructor<? extends Trigger> constructor
    ) {}

    /** Discovered catalog snapshot and whether the JAR discovery cache was used. */
    record DiscoveryResult(
        Map<String, OperationInfo> operations,
        Map<String, FamilyInfo> families,
        Map<String, TriggerInfo> triggerTypes,
        boolean usedCache
    ) {}

    private record ClasspathPartition(List<Path> jars, List<Path> directories) {}

    private record CachedJarClasses(
        List<String> operations,
        List<String> families,
        List<String> triggers
    ) {}

    private final Path root;
    private final Path socketPath;

    private volatile Map<String, OperationInfo> operations = Map.of();
    private volatile Map<String, FamilyInfo> families = Map.of();
    private volatile Map<String, TriggerInfo> triggerTypes = Map.of();
    private volatile boolean lastDiscoveryUsedCache;
    private final OwnerNotifications ownerNotifications = new OwnerNotifications();

    private URLClassLoader routineClassLoader;
    private FileHandler logHandler;
    private volatile RunExecutor executor;
    private volatile RoutineCompiler routineCompiler;
    private volatile RoutineAuthoring routineAuthoring;
    private volatile Database database;
    private volatile CoreServer server;
    private volatile SystemResourceProbe resourceProbe;
    private volatile TriggerRegistry triggerRegistry;
    private boolean startingOrRunning;
    private boolean ready;
    private volatile CountDownLatch stopped = new CountDownLatch(1);

    /** Creates a Core rooted at {@link ApplicationPaths#ROOT} using an {@code AF_UNIX} socket. */
    public Core() {
        this(ApplicationPaths.ROOT);
    }

    /** Creates a Core rooted at {@code root} using an {@code AF_UNIX} socket derived from {@code root}. */
    public Core(Path root) {
        this(root, LocalProtocol.socketPath(Objects.requireNonNull(root, "root")));
    }

    /** Creates a Core rooted at {@code root} binding an explicit {@code AF_UNIX} socket at {@code socketPath}. */
    public Core(Path root, Path socketPath) {
        this.root = Objects.requireNonNull(root, "root").toAbsolutePath().normalize();
        this.socketPath = Objects.requireNonNull(socketPath, "socketPath").toAbsolutePath().normalize();
    }

    /** Returns the normalized writable root directory for this Core instance. */
    public Path getRoot() {
        return root;
    }

    /** Returns the bound {@code AF_UNIX} socket path. */
    public Path getSocketPath() {
        return server != null ? server.getSocketPath() : socketPath;
    }

    public static void main(String[] args) throws IOException {
        var core = new Core();
        core.start();

        Runtime.getRuntime().addShutdownHook(
            new Thread(core::stop)
        );
    }

    /** Initializes storage, discovery, Triggers, crash recovery and the local IPC server. */
    public synchronized void start() throws IOException {
        if (startingOrRunning) {
            throw new IllegalStateException("Core is already started");
        }
        if (stopped.getCount() == 0) {
            stopped = new CountDownLatch(1);
        }
        startingOrRunning = true;
        ready = false;
        database = null;
        executor = null;
        resourceProbe = null;
        routineCompiler = null;
        routineAuthoring = null;
        operations = Map.of();
        families = Map.of();
        triggerTypes = Map.of();
        try {
            // Bind the IPC endpoint first so a duplicate Core fails before opening SQLite or resuming Runs.
            server = new CoreServer(this, socketPath);
            server.bind();

            Path directory = root;
            Path configuration = directory.resolve("configuration");
            Path information = directory.resolve("information");
            Path classes = directory.resolve("classes");
            Path logs = directory.resolve("logs");

            Files.createDirectories(configuration);
            Files.createDirectories(information);
            Files.createDirectories(classes);
            Files.createDirectories(logs);

            // Append ordinary java.util.logging output to files the Dashboard can read directly.
            logHandler = new FileHandler(
                logs.resolve("core-%u.log").toString(),
                true
            );
            logHandler.setFormatter(new SimpleFormatter());
            Logger.getLogger("").addHandler(logHandler);

            database = new Database(directory.resolve("escoria.db"));
            database.open();
            resourceProbe = new SystemResourceProbe(directory);

            executor = new RunExecutor(this);
            routineCompiler = new RoutineCompiler(this, classes);
            routineAuthoring = new RoutineAuthoring(database, routineCompiler);

            discoverOperations(classes);

            ownerNotifications.open();
            declareEvent(EVENT_CORE_STARTUP, "Emitted automatically when escorIA Core finishes starting up.");
            declareEvent(EVENT_CORE_SHUTDOWN, "Emitted automatically when escorIA Core begins shutting down.");
            triggerRegistry = new TriggerRegistry(this);
            triggerRegistry.loadPersistedTriggers();
            resumeInterruptedRuns();

            server.start();
            ready = true;
            emitEvent(EVENT_CORE_STARTUP, null);
        } catch (IOException | RuntimeException | Error failure) {
            stop();
            throw failure;
        }
    }

    /** Stops frontend requests, deactivates Triggers, awaits active computation and drains database writes. */
    public synchronized void stop() {
        if (!startingOrRunning) {
            stopped.countDown();
            return;
        }
        startingOrRunning = false;
        try {
            if (server != null) {
                stopResource(server::stopAccepting);
            }

            List<UUID> shutdownRuns = List.of();
            if (ready && triggerRegistry != null) {
                shutdownRuns = emitShutdownEvent(triggerRegistry);
            }
            ready = false;

            if (executor != null) {
                executor.closeExternalAdmission();
            }
            if (triggerRegistry != null) {
                stopResource(triggerRegistry::close);
                triggerRegistry = null;
            }

            stopResource(ownerNotifications::close);
            if (server != null) {
                stopResource(server::drainConnections);
            }
            if (executor != null) {
                // A configured shutdown Routine can make ordinary nested calls and complete
                // within a bounded grace period, before remaining Runs are interrupted.
                executor.awaitRuns(shutdownRuns, Duration.ofSeconds(2));
                stopResource(executor::awaitCompletion);
            }
            if (resourceProbe != null) {
                stopResource(resourceProbe::close);
            }
            if (database != null) {
                stopResource(database::close);
            }
            if (logHandler != null) {
                Logger.getLogger("").removeHandler(logHandler);
                stopResource(logHandler::close);
                logHandler = null;
            }
            if (routineClassLoader != null) {
                stopResource(routineClassLoader);
                routineClassLoader = null;
            }
        } finally {
            // Hold the endpoint's ownership lock through database and runtime shutdown.
            if (server != null) {
                stopResource(server::stop);
            }
            stopped.countDown();
        }
    }

    private List<UUID> emitShutdownEvent(TriggerRegistry registry) {
        var occurrence = new FutureTask<>(() -> registry.emitEvent(EVENT_CORE_SHUTDOWN, null));
        var dispatcher = new Thread(occurrence, "core-shutdown-event");
        dispatcher.setDaemon(true);
        dispatcher.start();
        try {
            return occurrence.get(2, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            occurrence.cancel(true);
            Thread.currentThread().interrupt();
        } catch (ExecutionException | TimeoutException failure) {
            occurrence.cancel(true);
            logger.log(Level.WARNING, "Cannot complete Core shutdown event dispatch", failure);
        }
        return List.of();
    }

    private void stopResource(AutoCloseable resource) {
        try {
            resource.close();
        } catch (Exception failure) {
            logger.log(Level.WARNING, "Core shutdown cleanup failed", failure);
        }
    }

    /** Blocks until the current Core lifecycle terminates, including shutdown after failed startup. */
    public void awaitStopped() throws InterruptedException {
        stopped.await();
    }

    /** Restarts only interrupted Runs that recorded a checkpoint; others remain historical rows. */
    private void resumeInterruptedRuns() {
        for (var saved : database.getInterruptedRunsWithCheckpoint()) {
            try {
                executor.resume(saved);
            } catch (RuntimeException failure) {
                logger.log(Level.WARNING, "Cannot resume Run " + saved.id(), failure);
            }
        }
    }

    /**
     * Scans the application classpath (shipped JARs + compiled Routines in {@code classes/}) once
     * at startup, without instantiating Operations. Classpath JAR discovery results are cached in
     * {@code java.io.tmpdir} keyed by SHA-256 of the sorted JAR metadata so unchanged JARs skip
     * ClassGraph scanning on subsequent startups. Non-JAR directories and {@code classes/} are
     * always scanned directly. Invalid candidates are logged and skipped so a broken class never
     * blocks Core startup.
     */
    private void discoverOperations(Path classes) {
        String classpath = System.getProperty("java.class.path", "");
        ClasspathPartition partition = partitionClasspath(classpath);

        Path classesDir = canonicalPath(classes);
        if (Files.isDirectory(classesDir) && !partition.directories().contains(classesDir)) {
            try {
                routineClassLoader = new URLClassLoader(
                    new URL[] { classesDir.toUri().toURL() },
                    Core.class.getClassLoader()
                );
            } catch (MalformedURLException failure) {
                logger.log(Level.WARNING, "Cannot load compiled Routines from " + classesDir, failure);
            }
        }

        ClassLoader loader = routineClassLoader != null
            ? routineClassLoader
            : Core.class.getClassLoader();
        Path cacheDir = Path.of(System.getProperty("java.io.tmpdir"));

        DiscoveryResult result = discoverFromPartition(
            partition, classesDir, loader, cacheDir, true
        );

        operations = result.operations();
        families = result.families();
        triggerTypes = result.triggerTypes();
        lastDiscoveryUsedCache = result.usedCache();
    }

    /** Package-private test hook for verifying JAR discovery caching on an explicit classpath. */
    static DiscoveryResult discoverFromClasspath(
        String classpath,
        Path classesDir,
        ClassLoader loader,
        Path cacheDir
    ) {
        ClasspathPartition partition = partitionClasspath(classpath);
        Path normalizedClasses = classesDir == null ? null : canonicalPath(classesDir);
        return discoverFromPartition(partition, normalizedClasses, loader, cacheDir, false);
    }

    boolean lastDiscoveryUsedCache() {
        return lastDiscoveryUsedCache;
    }

    private static DiscoveryResult discoverFromPartition(
        ClasspathPartition partition,
        Path classesDir,
        ClassLoader loader,
        Path cacheDir,
        boolean useDefaultClasspathOnFullScan
    ) {
        var dirEntriesToScan = new ArrayList<Path>(partition.directories());
        if (classesDir != null && Files.isDirectory(classesDir) && !dirEntriesToScan.contains(classesDir)) {
            dirEntriesToScan.add(classesDir);
        }

        Path cacheFile = null;
        if (!partition.jars().isEmpty() && cacheDir != null) {
            String fingerprint = computeJarFingerprint(partition.jars());
            if (fingerprint != null) {
                cacheFile = cacheDir.resolve("escoria-discovery-" + fingerprint + ".cache");
            }
        }

        if (cacheFile != null) {
            CachedJarClasses cached = readDiscoveryCache(cacheFile);
            if (cached != null) {
                var discoveredOperations = new HashMap<String, OperationInfo>();
                var discoveredFamilies = new HashMap<String, FamilyInfo>();
                var discoveredTriggers = new HashMap<String, TriggerInfo>();

                if (loadCachedJarClasses(cached, loader, discoveredOperations, discoveredFamilies, discoveredTriggers)) {
                    scanDirectories(dirEntriesToScan, loader, discoveredOperations, discoveredFamilies, discoveredTriggers);
                    return new DiscoveryResult(
                        Map.copyOf(discoveredOperations),
                        Map.copyOf(discoveredFamilies),
                        Map.copyOf(discoveredTriggers),
                        true
                    );
                }
            }
        }

        return fullScanAndCache(
            partition, dirEntriesToScan, loader, cacheFile, useDefaultClasspathOnFullScan
        );
    }

    private static boolean loadCachedJarClasses(
        CachedJarClasses cached,
        ClassLoader loader,
        Map<String, OperationInfo> discoveredOperations,
        Map<String, FamilyInfo> discoveredFamilies,
        Map<String, TriggerInfo> discoveredTriggers
    ) {
        try {
            for (String className : cached.operations()) {
                Class<?> raw = Class.forName(className, false, loader);
                if (!Operation.class.isAssignableFrom(raw)
                    || Modifier.isAbstract(raw.getModifiers())
                    || !Modifier.isPublic(raw.getModifiers())
                    || raw.isLocalClass()) {
                    return false;
                }
                @SuppressWarnings("unchecked")
                var opType = (Class<? extends Operation<?, ?>>) raw;
                opType.getConstructor(Core.class);
                discoveredOperations.put(opType.getName(), resolveOperation(opType));
            }

            for (String className : cached.families()) {
                Class<?> family = Class.forName(className, false, loader);
                if (!family.isInterface()
                    || !Modifier.isPublic(family.getModifiers())
                    || family == Family.class
                    || !Family.class.isAssignableFrom(family)) {
                    return false;
                }
                var info = resolveFamily(family);
                if (info == null) {
                    return false;
                }
                discoveredFamilies.put(family.getName(), info);
            }

            for (String className : cached.triggers()) {
                Class<?> raw = Class.forName(className, false, loader);
                if (!Trigger.class.isAssignableFrom(raw)
                    || Modifier.isAbstract(raw.getModifiers())
                    || !Modifier.isPublic(raw.getModifiers())
                    || raw.isLocalClass()) {
                    return false;
                }
                @SuppressWarnings("unchecked")
                var triggerType = (Class<? extends Trigger>) raw;
                discoveredTriggers.put(triggerType.getName(), resolveTrigger(triggerType));
            }
            return true;
        } catch (ClassNotFoundException | NoSuchMethodException | RuntimeException | LinkageError failure) {
            logger.log(Level.FINE, "Discovery cache invalid; falling back to full scan", failure);
            return false;
        }
    }

    private static void scanDirectories(
        List<Path> dirEntries,
        ClassLoader loader,
        Map<String, OperationInfo> discoveredOperations,
        Map<String, FamilyInfo> discoveredFamilies,
        Map<String, TriggerInfo> discoveredTriggers
    ) {
        if (dirEntries.isEmpty()) {
            return;
        }

        var graph = new ClassGraph()
            .enableClassInfo()
            .enableExternalClasses()
            .overrideClasspath(dirEntries.stream().map(Path::toFile).toList());

        try (var scan = graph.scan()) {
            for (var candidate : scan.getAllClasses()) {
                if (candidate.isExternalClass()) {
                    continue;
                }

                if (candidate.isInterface()) {
                    if (!candidate.isPublic() || !mightExtendFamily(candidate)) {
                        continue;
                    }
                    try {
                        Class<?> family = Class.forName(candidate.getName(), false, loader);
                        if (family != Family.class && Family.class.isAssignableFrom(family)) {
                            var info = resolveFamily(family);
                            if (info != null) {
                                discoveredFamilies.put(family.getName(), info);
                            }
                        }
                    } catch (ClassNotFoundException | RuntimeException | LinkageError failure) {
                        logger.log(Level.WARNING,
                            "Skipping unloadable or invalid Family: " + candidate.getName(), failure);
                    }
                    continue;
                }

                if (candidate.isAbstract()
                    || !candidate.isPublic()
                    || candidate.isAnonymousInnerClass()
                    || (candidate.isInnerClass() && !candidate.isStatic())) {
                    continue;
                }

                if (!mightExtendOperationOrTrigger(candidate)) {
                    continue;
                }

                try {
                    Class<?> clazz = Class.forName(candidate.getName(), false, loader);
                    if (Modifier.isAbstract(clazz.getModifiers()) || clazz.isLocalClass()) {
                        continue;
                    }
                    if (Operation.class.isAssignableFrom(clazz)) {
                        @SuppressWarnings("unchecked")
                        var opType = (Class<? extends Operation<?, ?>>) clazz;
                        try {
                            opType.getConstructor(Core.class);
                            discoveredOperations.put(opType.getName(), resolveOperation(opType));
                        } catch (NoSuchMethodException missing) {
                            logger.log(Level.WARNING,
                                "Skipping Operation without public (Core) constructor: " + candidate.getName());
                        }
                    } else if (Trigger.class.isAssignableFrom(clazz)) {
                        @SuppressWarnings("unchecked")
                        var triggerType = (Class<? extends Trigger>) clazz;
                        discoveredTriggers.put(triggerType.getName(), resolveTrigger(triggerType));
                    }
                } catch (ClassNotFoundException | RuntimeException | LinkageError failure) {
                    logger.log(Level.WARNING,
                        "Skipping unloadable or invalid class: " + candidate.getName(), failure);
                }
            }
        }
    }

    private static boolean mightExtendFamily(ClassInfo candidate) {
        if (candidate.implementsInterface(Family.class.getName())) {
            return true;
        }
        for (var iface : candidate.getInterfaces()) {
            if (iface.isExternalClass()) {
                return true;
            }
        }
        return false;
    }

    private static boolean mightExtendOperationOrTrigger(ClassInfo candidate) {
        if (candidate.extendsSuperclass(Operation.class.getName())
            || candidate.extendsSuperclass(Trigger.class.getName())) {
            return true;
        }
        for (var superClass : candidate.getSuperclasses()) {
            if (superClass.isExternalClass() && !isUnrelatedJdkSuperclass(superClass.getName())) {
                return true;
            }
        }
        return false;
    }

    private static boolean isUnrelatedJdkSuperclass(String name) {
        return "java.lang.Object".equals(name)
            || "java.lang.Record".equals(name)
            || "java.lang.Enum".equals(name)
            || "java.lang.Throwable".equals(name)
            || "java.lang.Exception".equals(name)
            || "java.lang.RuntimeException".equals(name);
    }

    private static DiscoveryResult fullScanAndCache(
        ClasspathPartition partition,
        List<Path> dirEntriesToScan,
        ClassLoader loader,
        Path cacheFile,
        boolean useDefaultClasspathOnFullScan
    ) {
        var discoveredOperations = new HashMap<String, OperationInfo>();
        var discoveredFamilies = new HashMap<String, FamilyInfo>();
        var discoveredTriggers = new HashMap<String, TriggerInfo>();

        var jarSet = new HashSet<Path>(partition.jars());
        var jarOperations = new TreeSet<String>();
        var jarFamilies = new TreeSet<String>();
        var jarTriggers = new TreeSet<String>();

        var graph = new ClassGraph().enableClassInfo();
        if (useDefaultClasspathOnFullScan) {
            if (loader != Core.class.getClassLoader()) {
                graph.addClassLoader(loader);
            }
        } else {
            var allEntries = new ArrayList<File>(partition.jars().size() + dirEntriesToScan.size());
            for (Path jar : partition.jars()) {
                allEntries.add(jar.toFile());
            }
            for (Path dir : dirEntriesToScan) {
                allEntries.add(dir.toFile());
            }
            graph.overrideClasspath(allEntries);
            graph.overrideClassLoaders(loader);
        }

        try (var scan = graph.scan()) {
            for (var candidate : scan.getSubclasses(Operation.class.getName())) {
                if (candidate.isAbstract()
                    || !candidate.isPublic()
                    || candidate.isAnonymousInnerClass()
                    || (candidate.isInnerClass() && !candidate.isStatic())) {
                    continue;
                }

                try {
                    @SuppressWarnings("unchecked")
                    var type = (Class<? extends Operation<?, ?>>) candidate.loadClass();
                    if (Modifier.isAbstract(type.getModifiers()) || type.isLocalClass()) {
                        continue;
                    }
                    // Class-based invocation and recovery require a public (Core) constructor.
                    type.getConstructor(Core.class);
                    discoveredOperations.put(type.getName(), resolveOperation(type));
                    if (isFromJar(candidate, jarSet)) {
                        jarOperations.add(type.getName());
                    }
                } catch (NoSuchMethodException missing) {
                    logger.log(Level.WARNING,
                        "Skipping Operation without public (Core) constructor: " + candidate.getName());
                } catch (RuntimeException | LinkageError failure) {
                    logger.log(Level.WARNING,
                        "Skipping unloadable or invalid Operation: " + candidate.getName(), failure);
                }
            }

            for (var candidate : scan.getClassesImplementing(Family.class.getName())) {
                if (!candidate.isInterface() || !candidate.isPublic()) {
                    continue;
                }

                try {
                    var family = candidate.loadClass();
                    var info = resolveFamily(family);
                    if (info != null) {
                        discoveredFamilies.put(family.getName(), info);
                        if (isFromJar(candidate, jarSet)) {
                            jarFamilies.add(family.getName());
                        }
                    }
                } catch (RuntimeException | LinkageError failure) {
                    logger.log(Level.WARNING,
                        "Skipping unloadable or invalid Family: " + candidate.getName(), failure);
                }
            }

            for (var candidate : scan.getSubclasses(Trigger.class.getName())) {
                if (candidate.isAbstract()
                    || !candidate.isPublic()
                    || candidate.isAnonymousInnerClass()
                    || (candidate.isInnerClass() && !candidate.isStatic())) {
                    continue;
                }

                try {
                    @SuppressWarnings("unchecked")
                    var type = (Class<? extends Trigger>) candidate.loadClass();
                    if (Modifier.isAbstract(type.getModifiers()) || type.isLocalClass()) {
                        continue;
                    }
                    discoveredTriggers.put(type.getName(), resolveTrigger(type));
                    if (isFromJar(candidate, jarSet)) {
                        jarTriggers.add(type.getName());
                    }
                } catch (RuntimeException | LinkageError failure) {
                    logger.log(
                        Level.WARNING,
                        "Skipping unloadable or invalid Trigger: " + candidate.getName(),
                        failure
                    );
                }
            }
        }

        if (cacheFile != null) {
            writeDiscoveryCache(cacheFile, new CachedJarClasses(
                List.copyOf(jarOperations),
                List.copyOf(jarFamilies),
                List.copyOf(jarTriggers)
            ));
        }

        return new DiscoveryResult(
            Map.copyOf(discoveredOperations),
            Map.copyOf(discoveredFamilies),
            Map.copyOf(discoveredTriggers),
            false
        );
    }

    private static boolean isFromJar(ClassInfo candidate, Set<Path> jarSet) {
        File element = candidate.getClasspathElementFile();
        return element != null && jarSet.contains(canonicalPath(element.toPath()));
    }

    private static Path canonicalPath(Path path) {
        try {
            return path.toRealPath();
        } catch (IOException ignored) {
            return path.toAbsolutePath().normalize();
        }
    }

    private static ClasspathPartition partitionClasspath(String classpath) {
        var queue = new ArrayDeque<Path>();
        for (String entry : classpath.split(java.util.regex.Pattern.quote(File.pathSeparator))) {
            if (entry.isBlank()) {
                continue;
            }
            try {
                queue.add(canonicalPath(Path.of(entry)));
            } catch (RuntimeException ignored) {
                // Ignore wildcard or malformed classpath entries.
            }
        }

        var seen = new LinkedHashSet<Path>();
        var jars = new ArrayList<Path>();
        var directories = new ArrayList<Path>();

        while (!queue.isEmpty()) {
            Path path = canonicalPath(queue.poll());
            if (!seen.add(path)) {
                continue;
            }
            if (Files.isDirectory(path)) {
                directories.add(path);
            } else if (Files.isRegularFile(path) && isArchiveFile(path)) {
                jars.add(path);
                expandManifestClassPath(path, queue);
            }
        }

        jars.sort(Comparator.comparing(Path::toString));
        return new ClasspathPartition(List.copyOf(jars), List.copyOf(directories));
    }

    private static boolean isArchiveFile(Path path) {
        String lower = path.getFileName().toString().toLowerCase(Locale.ROOT);
        return lower.endsWith(".jar") || lower.endsWith(".zip");
    }

    private static void expandManifestClassPath(Path jarPath, ArrayDeque<Path> queue) {
        try (var jar = new JarFile(jarPath.toFile())) {
            var manifest = jar.getManifest();
            if (manifest == null) {
                return;
            }
            String classPath = manifest.getMainAttributes().getValue(Attributes.Name.CLASS_PATH);
            if (classPath == null || classPath.isBlank()) {
                return;
            }
            Path baseDir = jarPath.getParent();
            for (String token : classPath.trim().split("\\s+")) {
                if (token.isEmpty()) {
                    continue;
                }
                try {
                    Path resolved;
                    if (token.startsWith("file:")) {
                        resolved = Path.of(URI.create(token));
                    } else if (baseDir != null) {
                        resolved = baseDir.resolve(token);
                    } else {
                        resolved = Path.of(token);
                    }
                    queue.add(resolved.toAbsolutePath().normalize());
                } catch (RuntimeException ignored) {
                    // Ignore malformed manifest Class-Path entries.
                }
            }
        } catch (IOException ignored) {
            // Unreadable or non-JAR archive; skip manifest expansion.
        }
    }

    static String computeJarFingerprint(List<Path> sortedJars) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (Path jar : sortedJars) {
                Path normalized = jar.toAbsolutePath().normalize();
                long size = Files.size(normalized);
                long lastModified = Files.getLastModifiedTime(normalized).toMillis();
                String entry = normalized + "\0" + size + "\0" + lastModified + "\n";
                digest.update(entry.getBytes(StandardCharsets.UTF_8));
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError("SHA-256 unavailable", impossible);
        } catch (IOException failure) {
            return null;
        }
    }

    private static CachedJarClasses readDiscoveryCache(Path cacheFile) {
        if (!Files.isRegularFile(cacheFile)) {
            return null;
        }
        try {
            List<String> lines = Files.readAllLines(cacheFile, StandardCharsets.UTF_8);
            if (lines.isEmpty() || !DISCOVERY_CACHE_HEADER.equals(lines.getFirst())) {
                return null;
            }
            var ops = new ArrayList<String>();
            var fams = new ArrayList<String>();
            var trigs = new ArrayList<String>();
            for (int i = 1; i < lines.size(); i++) {
                String line = lines.get(i);
                if (line.isBlank()) {
                    continue;
                }
                if (line.startsWith("O:")) {
                    ops.add(line.substring(2));
                } else if (line.startsWith("F:")) {
                    fams.add(line.substring(2));
                } else if (line.startsWith("T:")) {
                    trigs.add(line.substring(2));
                } else {
                    return null;
                }
            }
            return new CachedJarClasses(List.copyOf(ops), List.copyOf(fams), List.copyOf(trigs));
        } catch (IOException failure) {
            return null;
        }
    }

    private static void writeDiscoveryCache(Path cacheFile, CachedJarClasses cached) {
        Path parent = cacheFile.getParent();
        if (parent == null) {
            return;
        }
        Path tmp = null;
        try {
            Files.createDirectories(parent);
            var lines = new ArrayList<String>(
                1 + cached.operations().size() + cached.families().size() + cached.triggers().size()
            );
            lines.add(DISCOVERY_CACHE_HEADER);
            for (String op : cached.operations()) {
                lines.add("O:" + op);
            }
            for (String fam : cached.families()) {
                lines.add("F:" + fam);
            }
            for (String trig : cached.triggers()) {
                lines.add("T:" + trig);
            }
            tmp = Files.createTempFile(parent, "escoria-discovery-", ".tmp");
            Files.write(tmp, lines, StandardCharsets.UTF_8);
            Files.move(tmp, cacheFile, StandardCopyOption.REPLACE_EXISTING);
            tmp = null;
        } catch (IOException failure) {
            logger.log(Level.FINE, "Unable to write discovery cache " + cacheFile, failure);
        } finally {
            if (tmp != null) {
                try {
                    Files.deleteIfExists(tmp);
                } catch (IOException ignored) {
                    // Best-effort cleanup.
                }
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static TriggerInfo resolveTrigger(Class<? extends Trigger> type) {
        Constructor<? extends Trigger> matched = null;
        Class<?> matchedConfigType = null;

        for (Constructor<?> rawCtor : type.getConstructors()) {
            Class<?>[] params = rawCtor.getParameterTypes();
            if (params.length != 6 && params.length != 7) {
                continue;
            }
            if (params[0] != Core.class
                || params[1] != UUID.class
                || params[2] != String.class
                || params[3] != Class.class
                || params[4] != Object.class
                || params[5] != boolean.class) {
                continue;
            }

            Class<?> configType;
            if (params.length == 6) {
                configType = Void.class;
            } else {
                Type genericConfig = rawCtor.getGenericParameterTypes()[6];
                if (!(genericConfig instanceof Class<?> concreteConfig)) {
                    continue;
                }
                configType = concreteConfig;
            }

            if (matched != null) {
                throw new IllegalStateException("Ambiguous Trigger constructors on " + type.getName());
            }
            matched = (Constructor<? extends Trigger>) rawCtor;
            matchedConfigType = configType;
        }

        if (matched == null) {
            throw new IllegalStateException(
                "Trigger subclass must declare a public (Core, UUID, String, Class, Object, boolean[, Config]) constructor: "
                    + type.getName()
            );
        }
        return new TriggerInfo(type, matchedConfigType, matched);
    }

    /**
     * Extracts the concrete {@code (I, O)} classes of an Operation by walking its superclass chain
     * to {@code Operation<I, O>} and propagating {@link TypeVariable} bindings across intermediate
     * abstract classes (including {@link Routine}, {@link ResumableRoutine}, and domain bases).
     *
     * <p>Rejects parameterized top-level types (e.g. {@code List<String>}); Operations use simple
     * types, arrays, {@code Void}, or plain {@code record}s so discovery, JSON conversion and
     * Routine source generation stay on plain {@code Class<?>}.
     */
    private static OperationInfo resolveOperation(Class<? extends Operation<?, ?>> type) {
        Type[] args = resolveTypeArguments(type, Operation.class, Map.of());
        if (args != null && args[0] instanceof Class<?> in && args[1] instanceof Class<?> out) {
            return new OperationInfo(type, in, out);
        }

        throw new IllegalStateException(
            "Operation input and output types must be concrete classes: " + type.getName()
        );
    }

    /**
     * Extracts the concrete {@code (I, O)} classes from a Family interface (or sub-interface)
     * extending {@code Family<I, O>}. Returns {@code null} if {@code family} does not extend
     * {@code Family}.
     */
    private static FamilyInfo resolveFamily(Class<?> family) {
        Type[] args = resolveTypeArguments(family, Family.class, Map.of());
        if (args == null) {
            return null;
        }
        if (args[0] instanceof Class<?> in && args[1] instanceof Class<?> out) {
            return new FamilyInfo(family, in, out);
        }
        throw new IllegalStateException(
            "Family input and output types must be concrete classes: " + family.getName()
        );
    }

    /** Walks superclasses and interfaces propagating TypeVariable bindings until {@code target}. */
    private static Type[] resolveTypeArguments(
        Class<?> current,
        Class<?> target,
        Map<TypeVariable<?>, Type> bindings
    ) {
        Type superType = current.getGenericSuperclass();
        if (superType != null) {
            Type[] resolved = followGenericType(superType, target, bindings);
            if (resolved != null) {
                return resolved;
            }
        }
        for (Type iface : current.getGenericInterfaces()) {
            Type[] resolved = followGenericType(iface, target, bindings);
            if (resolved != null) {
                return resolved;
            }
        }
        return null;
    }

    private static Type[] followGenericType(
        Type genericType,
        Class<?> target,
        Map<TypeVariable<?>, Type> bindings
    ) {
        if (genericType instanceof ParameterizedType pt && pt.getRawType() instanceof Class<?> raw) {
            Type[] actual = pt.getActualTypeArguments();
            Type[] substituted = new Type[actual.length];
            for (int i = 0; i < actual.length; i++) {
                substituted[i] = actual[i] instanceof TypeVariable<?> tv
                    ? bindings.getOrDefault(tv, tv)
                    : actual[i];
            }
            if (raw == target) {
                return substituted;
            }
            TypeVariable<?>[] params = raw.getTypeParameters();
            var next = new HashMap<TypeVariable<?>, Type>();
            for (int i = 0; i < params.length && i < substituted.length; i++) {
                next.put(params[i], substituted[i]);
            }
            return resolveTypeArguments(raw, target, next);
        }
        if (genericType instanceof Class<?> raw && raw != Object.class) {
            return resolveTypeArguments(raw, target, Map.of());
        }
        return null;
    }

    /** Reads the host's available resources without changing any settings. */
    public SystemResources getSystemResources() {
        return resourceProbe.read();
    }

    /** Discovered Family interfaces keyed by fully qualified name. */
    public Map<String, FamilyInfo> getFamilies() {
        return families;
    }

    /** Discovered concrete Operation classes keyed by fully qualified name. */
    public Map<String, OperationInfo> getOperations() {
        return operations;
    }

    /** Discovered concrete Trigger classes keyed by fully qualified name. */
    public Map<String, TriggerInfo> getTriggerTypes() {
        return triggerTypes;
    }

    /** Returns all configured Triggers currently registered in this Core. */
    public List<Trigger> getTriggers() {
        return requireTriggerRegistry().list();
    }

    /** Returns the configured Trigger with {@code id}, or {@code null} if not found. */
    public Trigger getTrigger(UUID id) {
        return requireTriggerRegistry().get(id);
    }

    /**
     * Creates, persists and optionally enables a new Trigger bound to an Operation.
     *
     * @param triggerClass   fully qualified class name of a discovered {@link Trigger} subclass
     * @param name           owner-facing Trigger name
     * @param operationClass fully qualified class name of a discovered {@link Operation}
     * @param input          optional configured Operation input, or {@code null}
     * @param config         Trigger-specific configuration object, or {@code null} for {@code Void}
     * @param enabled        whether to activate the Trigger immediately
     * @return the created Trigger instance
     */
    public Trigger createTrigger(
        String triggerClass,
        String name,
        String operationClass,
        Object input,
        Object config,
        boolean enabled
    ) {
        return requireTriggerRegistry().create(triggerClass, name, operationClass, input, config, enabled);
    }

    /**
     * Updates an existing Trigger's name, bound Operation, input, configuration and enabled state.
     * Its {@link Trigger} subclass remains immutable.
     */
    public Trigger updateTrigger(
        UUID id,
        String name,
        String operationClass,
        Object input,
        Object config,
        boolean enabled
    ) {
        return requireTriggerRegistry().update(id, name, operationClass, input, config, enabled);
    }

    /** Enables or disables a persisted Trigger live. Returns null when disabling an unavailable binding. */
    public Trigger setTriggerEnabled(UUID id, boolean enabled) {
        return requireTriggerRegistry().setEnabled(id, enabled);
    }

    /** Deletes a Trigger from Core and SQLite, deactivating any active listener for it. */
    public void deleteTrigger(UUID id) {
        requireTriggerRegistry().delete(id);
    }

    /** Declares or updates a named event in SQLite for discovery and {@link EventTrigger} binding. */
    public void declareEvent(String name, String description) {
        if (database == null) {
            throw new IllegalStateException("Core is not started");
        }
        database.declareEvent(name, description);
    }

    /** Returns all declared named events ordered by name. */
    public List<DeclaredEvent> getDeclaredEvents() {
        if (database == null) {
            throw new IllegalStateException("Core is not started");
        }
        return database.getDeclaredEvents();
    }

    /**
     * Emits a named event to all enabled {@link EventTrigger}s registered for {@code eventName}.
     *
     * @param eventName name of the event being emitted
     * @param eventData optional event payload (may be {@code null})
     * @return UUIDs of any Runs started by matching Triggers
     */
    public List<UUID> emitEvent(String eventName, Object eventData) {
        return requireTriggerRegistry().emitEvent(eventName, eventData);
    }

    List<UUID> emitEventPayload(String eventName, EventPayload payload) {
        return requireTriggerRegistry().emitEvent(eventName, payload);
    }

    /** Activates a specific enabled Trigger by ID with optional event data, returning its Run UUID or null. */
    public UUID fireTrigger(UUID id, Object eventData) {
        return requireTriggerRegistry().fireTrigger(id, eventData);
    }

    UUID fireTriggerPayload(UUID id, EventPayload payload) {
        return requireTriggerRegistry().fireTrigger(id, payload);
    }

    boolean isDefaultRoot() {
        try {
            return root.toAbsolutePath().normalize().equals(ApplicationPaths.ROOT.toAbsolutePath().normalize());
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    private TriggerRegistry requireTriggerRegistry() {
        TriggerRegistry registry = triggerRegistry;
        if (registry == null) {
            throw new IllegalStateException("Core is not started");
        }
        return registry;
    }

    TriggerRegistry getTriggerRegistry() {
        return requireTriggerRegistry();
    }

    DirectoryWatcher getDirectoryWatcher() {
        return requireTriggerRegistry().getDirectoryWatcher();
    }

    escoria.toolkit.DesktopEvents getDesktopTriggerMonitor() {
        return requireTriggerRegistry().getDesktopTriggerMonitor();
    }

    ContextMenuRegistry getContextMenuRegistry() {
        return requireTriggerRegistry().getContextMenuRegistry();
    }

    /** Starts {@code operation} on a new platform thread and returns its {@link Run} immediately. */
    public <I, O> Run run(Operation<I, O> operation, I input) {
        return executor.run(operation, input);
    }

    /** Constructs a fresh instance of {@code type} and starts it, returning its {@link Run} immediately. */
    public <I, O> Run run(Class<? extends Operation<I, O>> type, I input) {
        return executor.run(type, input);
    }

    /** Returns the active (or not-yet-persisted) in-memory {@link Run} for {@code id}, or {@code null} once persisted or from an earlier session. */
    public Run getRun(UUID id) {
        return executor.getRun(id);
    }

    /**
     * Requests interruption of a single active Run in this session without affecting unrelated Runs.
     *
     * @param id UUID of the Run to stop
     * @return {@code true} if the Run was active and interruption was signaled, {@code false} otherwise
     */
    public boolean stopRun(UUID id) {
        return executor != null && id != null && executor.stop(id);
    }

    /**
     * Queues a one-way notification for any connected UI (Dashboard, Companion) and returns
     * its identifier immediately (or {@code null} if Core is not accepting notifications).
     * Automatically attributes the enclosing Run UUID when called inside a Run.
     */
    public UUID notifyOwner(String message) {
        return ownerNotifications.post(currentRunId(), message);
    }

    /**
     * Updates the message of a pending notification previously published via {@link #notifyOwner(String)}.
     *
     * @param id      notification identifier returned by {@link #notifyOwner(String)}
     * @param message replacement message text
     * @return {@code true} if the notification was still pending and updated, {@code false} otherwise
     */
    public boolean updateNotification(UUID id, String message) {
        return ownerNotifications.update(id, message);
    }

    /**
     * Withdraws a pending notification previously published via {@link #notifyOwner(String)}.
     *
     * @param id notification identifier returned by {@link #notifyOwner(String)}
     * @return {@code true} if the notification was still pending and removed, {@code false} otherwise
     */
    public boolean dismissNotification(UUID id) {
        return ownerNotifications.dismiss(id);
    }

    /**
     * Queues a question for any connected UI and blocks only the calling thread until the owner
     * replies (other Runs continue concurrently). Survives frontend disconnect/reconnect.
     * Shutdown cancels pending questions and prevents new ones from waiting.
     */
    public String askOwner(String message) {
        return ownerNotifications.ask(currentRunId(), message);
    }

    List<Notification> getNotifications() {
        return ownerNotifications.list();
    }

    void respondNotification(UUID id, String answer) {
        ownerNotifications.respond(id, answer);
    }

    private UUID currentRunId() {
        return executor == null ? null : executor.currentRunId();
    }

    RunExecutor getRunExecutor() {
        return executor;
    }

    RoutineAuthoring getRoutineAuthoring() {
        return routineAuthoring;
    }

    public RoutineCompiler getRoutineCompiler() {
        return routineCompiler;
    }

    public Database getDatabase() {
        return database;
    }
}
