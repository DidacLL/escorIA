package escoria.core;

import escoria.protocol.ApplicationPaths;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.HashSet;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/**
 * Safe, user-scoped Windows Explorer context menu registry manager using Java 25 Panama FFM
 * ({@code advapi32.dll}) under {@code HKEY_CURRENT_USER} (no administrator rights required).
 *
 * <p>Every entry is strictly namespaced under {@code escorIA_<uuid>} so enable, disable, delete,
 * and startup reconciliation only ever create or remove escorIA-owned keys.
 */
final class WindowsContextMenuRegistry implements ContextMenuRegistry {

    private static final Logger logger = Logger.getLogger(WindowsContextMenuRegistry.class.getName());

    static final String DEFAULT_BASE_PREFIX = "Software\\Classes";
    static final String KEY_PREFIX = "escorIA_";

    // Win32 defines predefined HKEYs as signed LONGs converted to pointer-sized values.
    private static final MemorySegment HKEY_CURRENT_USER = MemorySegment.ofAddress((long) 0x80000001);
    private static final int KEY_READ = 0x20019;
    private static final int KEY_WRITE = 0x20006;
    private static final int REG_SZ = 1;
    private static final int ERROR_SUCCESS = 0;
    private static final int ERROR_FILE_NOT_FOUND = 2;
    private static final int ERROR_PATH_NOT_FOUND = 3;
    private static final int ERROR_NO_MORE_ITEMS = 259;

    private final String basePrefix;
    private final Set<UUID> registeredIds = new HashSet<>();

    WindowsContextMenuRegistry() {
        this(DEFAULT_BASE_PREFIX);
    }

    WindowsContextMenuRegistry(String basePrefix) {
        this.basePrefix = Objects.requireNonNull(basePrefix, "basePrefix");
    }

    static boolean isSupported() {
        return System.getProperty("os.name", "").startsWith("Windows");
    }

    @Override
    public void register(
        UUID triggerId,
        String label,
        Target target,
        List<String> normalizedExtensions,
        Path coreRoot
    ) throws IOException {
        ensureSupported();
        Objects.requireNonNull(triggerId, "triggerId");
        Objects.requireNonNull(target, "target");
        Objects.requireNonNull(coreRoot, "coreRoot");
        if (label == null || label.isBlank() || label.indexOf(0) >= 0) {
            throw new IllegalArgumentException("Invalid Explorer menu label.");
        }
        if (DEFAULT_BASE_PREFIX.equals(basePrefix)
                && !coreRoot.toAbsolutePath().normalize().equals(ApplicationPaths.ROOT.toAbsolutePath().normalize())) {
            throw new IOException("Explorer context menus require the default application root.");
        }

        Path launcherExe = findLauncherExecutable(coreRoot);
        String iconValue = launcherExe != null ? launcherExe + ",0" : null;
        String appliesTo = buildAppliesTo(normalizedExtensions);

        try {
            // Remove all previous placements before publishing the replacement.
            removeEntries(triggerId);
            switch (target) {
                case FILES -> writeEntry(
                    filesShellBase(), triggerId, label, iconValue, appliesTo,
                    buildCommand(launcherExe, coreRoot, triggerId, "%1")
                );
                case DIRECTORIES -> writeEntry(
                    directoriesShellBase(), triggerId, label, iconValue, null,
                    buildCommand(launcherExe, coreRoot, triggerId, "%1")
                );
                case DIRECTORY_BACKGROUND -> writeEntry(
                    directoryBackgroundShellBase(), triggerId, label, iconValue, null,
                    buildCommand(launcherExe, coreRoot, triggerId, "%V")
                );
                case FILES_AND_DIRECTORIES -> {
                    writeEntry(
                        filesShellBase(), triggerId, label, iconValue, appliesTo,
                        buildCommand(launcherExe, coreRoot, triggerId, "%1")
                    );
                    writeEntry(
                        directoriesShellBase(), triggerId, label, iconValue, null,
                        buildCommand(launcherExe, coreRoot, triggerId, "%1")
                    );
                }
            }
            registeredIds.add(triggerId);
        } catch (IOException | RuntimeException failure) {
            try {
                removeEntries(triggerId);
            } catch (IOException | RuntimeException cleanupFailure) {
                failure.addSuppressed(cleanupFailure);
            }
            throw failure;
        }
    }

    @Override
    public void unregister(UUID triggerId) {
        if (!isSupported() || triggerId == null) {
            return;
        }
        try {
            removeEntries(triggerId);
        } catch (IOException failure) {
            throw new UncheckedIOException("Could not remove Explorer entries for Trigger " + triggerId, failure);
        }
    }

    private void removeEntries(UUID triggerId) throws IOException {
        String keyName = KEY_PREFIX + triggerId;
        IOException failure = null;
        for (String base : List.of(filesShellBase(), directoriesShellBase(), directoryBackgroundShellBase())) {
            try {
                deleteTree(base + "\\" + keyName);
            } catch (IOException error) {
                if (failure == null) {
                    failure = error;
                } else {
                    failure.addSuppressed(error);
                }
            }
        }
        if (failure != null) {
            throw failure;
        }
        registeredIds.remove(triggerId);
    }

    @Override
    public void reconcile() {
        if (!isSupported()) {
            return;
        }
        for (String base : List.of(filesShellBase(), directoriesShellBase(), directoryBackgroundShellBase())) {
            List<String> keys;
            try {
                keys = listSubkeys(base);
            } catch (IOException failure) {
                logger.log(Level.WARNING, "Could not enumerate Explorer context menu entries", failure);
                continue;
            }
            for (String subkey : keys) {
                if (!subkey.startsWith(KEY_PREFIX)) {
                    continue;
                }
                String rawId = subkey.substring(KEY_PREFIX.length());
                UUID id;
                try {
                    id = UUID.fromString(rawId);
                } catch (IllegalArgumentException ignored) {
                    continue;
                }
                if (!rawId.equalsIgnoreCase(id.toString()) || registeredIds.contains(id)) {
                    continue;
                }
                try {
                    deleteTree(base + "\\" + subkey);
                } catch (IOException failure) {
                    logger.log(Level.WARNING, "Could not remove orphaned Explorer context menu entry", failure);
                }
            }
        }
    }

    List<String> listSubkeys(String subKeyPath) throws IOException {
        if (!isSupported()) {
            return List.of();
        }
        var result = new ArrayList<String>();
        try (var arena = Arena.ofConfined()) {
            var hKeyOut = arena.allocate(ValueLayout.ADDRESS);
            int openRes = Native.regOpenKeyEx(HKEY_CURRENT_USER, allocUtf16(arena, subKeyPath), KEY_READ, hKeyOut);
            if (isMissing(openRes)) {
                return List.of();
            }
            if (openRes != ERROR_SUCCESS) {
                throw registryError("open", subKeyPath, openRes);
            }
            MemorySegment hKey = hKeyOut.get(ValueLayout.ADDRESS, 0);
            try {
                var nameBuf = arena.allocate(512L * Character.BYTES, Character.BYTES);
                var nameLen = arena.allocate(ValueLayout.JAVA_INT);
                int index = 0;
                while (true) {
                    nameLen.set(ValueLayout.JAVA_INT, 0, 512);
                    int enumRes = Native.regEnumKeyEx(hKey, index, nameBuf, nameLen);
                    if (enumRes == ERROR_NO_MORE_ITEMS) {
                        break;
                    }
                    if (enumRes != ERROR_SUCCESS) {
                        throw registryError("enumerate", subKeyPath, enumRes);
                    }
                    int len = nameLen.get(ValueLayout.JAVA_INT, 0);
                    result.add(readUtf16(nameBuf, len));
                    index++;
                }
            } finally {
                Native.regCloseKey(hKey);
            }
        }
        return List.copyOf(result);
    }

    private void writeEntry(
        String shellBase,
        UUID triggerId,
        String displayLabel,
        String iconValue,
        String appliesTo,
        String command
    ) throws IOException {
        String keyPath = shellBase + "\\" + KEY_PREFIX + triggerId;
        String cmdPath = keyPath + "\\command";
        try (var arena = Arena.ofConfined()) {
            MemorySegment hKey = createKey(arena, keyPath);
            try {
                setStringValue(arena, hKey, null, displayLabel);
                setStringValue(arena, hKey, "MUIVerb", displayLabel);
                if (iconValue != null && !iconValue.isBlank()) {
                    setStringValue(arena, hKey, "Icon", iconValue);
                }
                if (appliesTo != null && !appliesTo.isBlank()) {
                    setStringValue(arena, hKey, "AppliesTo", appliesTo);
                }
            } finally {
                Native.regCloseKey(hKey);
            }
            MemorySegment hCmd = createKey(arena, cmdPath);
            try {
                setStringValue(arena, hCmd, null, command);
            } finally {
                Native.regCloseKey(hCmd);
            }
        }
    }

    private MemorySegment createKey(Arena arena, String subKeyPath) throws IOException {
        var hKeyOut = arena.allocate(ValueLayout.ADDRESS);
        var dispositionOut = arena.allocate(ValueLayout.JAVA_INT);
        int res = Native.regCreateKeyEx(HKEY_CURRENT_USER, allocUtf16(arena, subKeyPath), KEY_WRITE, hKeyOut, dispositionOut);
        if (res != ERROR_SUCCESS) {
            throw new IOException("Could not create Windows registry key HKCU\\" + subKeyPath + " (error " + res + ")");
        }
        return hKeyOut.get(ValueLayout.ADDRESS, 0);
    }

    private void setStringValue(Arena arena, MemorySegment hKey, String name, String value) throws IOException {
        MemorySegment nameSeg = name == null ? MemorySegment.NULL : allocUtf16(arena, name);
        MemorySegment dataSeg = allocUtf16(arena, value);
        int byteLen = (value.length() + 1) * Character.BYTES;
        int res = Native.regSetValueEx(hKey, nameSeg, REG_SZ, dataSeg, byteLen);
        if (res != ERROR_SUCCESS) {
            throw new IOException("Could not write registry value '" + (name == null ? "(Default)" : name) + "' (error " + res + ")");
        }
    }

    private void deleteTree(String subKeyPath) throws IOException {
        try (var arena = Arena.ofConfined()) {
            var keyPath = allocUtf16(arena, subKeyPath);
            var handle = arena.allocate(ValueLayout.ADDRESS);
            int open = Native.regOpenKeyEx(HKEY_CURRENT_USER, keyPath, KEY_READ, handle);
            if (isMissing(open)) return;
            if (open != ERROR_SUCCESS) throw registryError("inspect", subKeyPath, open);
            Native.regCloseKey(handle.get(ValueLayout.ADDRESS, 0));
            int result = Native.regDeleteTree(HKEY_CURRENT_USER, keyPath);
            if (result != ERROR_SUCCESS && !isMissing(result)) {
                throw registryError("remove", subKeyPath, result);
            }
        }
    }

    private static boolean isMissing(int result) {
        return result == ERROR_FILE_NOT_FOUND || result == ERROR_PATH_NOT_FOUND;
    }

    private static IOException registryError(String action, String path, int result) {
        return new IOException("Could not " + action + " Windows registry key HKCU\\" + path + " (error " + result + ")");
    }

    String filesShellBase() {
        return basePrefix + "\\*\\shell";
    }

    String directoriesShellBase() {
        return basePrefix + "\\Directory\\shell";
    }

    String directoryBackgroundShellBase() {
        return basePrefix + "\\Directory\\Background\\shell";
    }

    static String buildAppliesTo(List<String> normalizedExtensions) {
        if (normalizedExtensions == null || normalizedExtensions.isEmpty()) {
            return null;
        }
        var clauses = new ArrayList<String>(normalizedExtensions.size());
        for (String ext : normalizedExtensions) {
            if (ext == null || ext.isBlank() || ext.chars().anyMatch(c -> c < 32 || "<>:\"/\\|?*".indexOf(c) >= 0)) {
                throw new IllegalArgumentException("Invalid Windows file extension: " + ext);
            }
            clauses.add("System.FileExtension:=\"" + ext + "\"");
        }
        return clauses.isEmpty() ? null : String.join(" OR ", clauses);
    }

    static String buildCommand(Path launcherExe, Path root, UUID triggerId, String pathToken) {
        Path normalizedRoot = root.toAbsolutePath().normalize();
        String rootArg = normalizedRoot.toString();
        if (rootArg.endsWith("\\")) {
            rootArg = rootArg + "\\";
        }
        String arguments = " " + ApplicationPaths.FIRE_TRIGGER_ARGUMENT + " " + triggerId + " \"" + pathToken + "\"";
        if (launcherExe != null) {
            return "\"" + launcherExe.toAbsolutePath() + "\" "
                + ApplicationPaths.ROOT_ARGUMENT + " \"" + rootArg + "\"" + arguments;
        }
        // Development command: Explorer may use an unrelated working directory.
        Path javaw = Path.of(System.getProperty("java.home"), "bin", "javaw.exe");
        String javaBin = Files.isRegularFile(javaw)
            ? javaw.toAbsolutePath().toString()
            : Path.of(System.getProperty("java.home"), "bin", "java.exe").toAbsolutePath().toString();
        String cp = String.join(File.pathSeparator,
            Arrays.stream(System.getProperty("java.class.path", "").split(Pattern.quote(File.pathSeparator), -1))
                .map(entry -> Path.of(entry).toAbsolutePath().normalize().toString())
                .toList());
        return "\"" + javaBin + "\" \"-Descoria.root=" + rootArg
            + "\" -cp \"" + cp + "\" escoria.application.Launcher" + arguments;
    }

    private static Path findLauncherExecutable(Path coreRoot) {
        Path launcher = ApplicationPaths.findExecutable(
            ApplicationPaths.launcherDirectory(), ApplicationPaths.APPLICATION_LAUNCHER);
        return launcher == null
            ? ApplicationPaths.findExecutable(coreRoot, ApplicationPaths.APPLICATION_LAUNCHER)
            : launcher;
    }

    private static void ensureSupported() throws IOException {
        if (!isSupported()) {
            throw new IOException("ContextMenuTrigger is currently supported on Windows.");
        }
    }

    private static MemorySegment allocUtf16(Arena arena, String value) {
        return arena.allocateFrom(value, StandardCharsets.UTF_16LE);
    }

    private static String readUtf16(MemorySegment buffer, int length) {
        char[] chars = new char[length];
        MemorySegment.copy(buffer, ValueLayout.JAVA_CHAR, 0, chars, 0, length);
        return new String(chars);
    }

    private static final class Native {
        private static final Linker LINKER = Linker.nativeLinker();
        private static final SymbolLookup ADVAPI32 = SymbolLookup.libraryLookup("advapi32.dll", Arena.global());

        private static final MethodHandle REG_CREATE_KEY_EX_W = downcall("RegCreateKeyExW",
            FunctionDescriptor.of(
                ValueLayout.JAVA_INT,
                ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.ADDRESS,
                ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS
            ));
        private static final MethodHandle REG_OPEN_KEY_EX_W = downcall("RegOpenKeyExW",
            FunctionDescriptor.of(
                ValueLayout.JAVA_INT,
                ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.ADDRESS
            ));
        private static final MethodHandle REG_SET_VALUE_EX_W = downcall("RegSetValueExW",
            FunctionDescriptor.of(
                ValueLayout.JAVA_INT,
                ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT,
                ValueLayout.ADDRESS, ValueLayout.JAVA_INT
            ));
        private static final MethodHandle REG_DELETE_TREE_W = downcall("RegDeleteTreeW",
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        private static final MethodHandle REG_ENUM_KEY_EX_W = downcall("RegEnumKeyExW",
            FunctionDescriptor.of(
                ValueLayout.JAVA_INT,
                ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS,
                ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS
            ));
        private static final MethodHandle REG_CLOSE_KEY = downcall("RegCloseKey",
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS));

        private static MethodHandle downcall(String name, FunctionDescriptor desc) {
            return LINKER.downcallHandle(ADVAPI32.find(name).orElseThrow(), desc);
        }

        private static int regCreateKeyEx(
            MemorySegment root, MemorySegment subKey, int sam, MemorySegment hKeyOut, MemorySegment dispOut
        ) {
            try {
                return (int) REG_CREATE_KEY_EX_W.invokeExact(
                    root, subKey, 0, MemorySegment.NULL, 0, sam, MemorySegment.NULL, hKeyOut, dispOut
                );
            } catch (Throwable failure) {
                throw new IllegalStateException("RegCreateKeyExW failed", failure);
            }
        }

        private static int regOpenKeyEx(MemorySegment root, MemorySegment subKey, int sam, MemorySegment hKeyOut) {
            try {
                return (int) REG_OPEN_KEY_EX_W.invokeExact(root, subKey, 0, sam, hKeyOut);
            } catch (Throwable failure) {
                throw new IllegalStateException("RegOpenKeyExW failed", failure);
            }
        }

        private static int regSetValueEx(
            MemorySegment hKey, MemorySegment name, int type, MemorySegment data, int cbData
        ) {
            try {
                return (int) REG_SET_VALUE_EX_W.invokeExact(hKey, name, 0, type, data, cbData);
            } catch (Throwable failure) {
                throw new IllegalStateException("RegSetValueExW failed", failure);
            }
        }

        private static int regDeleteTree(MemorySegment root, MemorySegment subKey) {
            try {
                return (int) REG_DELETE_TREE_W.invokeExact(root, subKey);
            } catch (Throwable failure) {
                throw new IllegalStateException("RegDeleteTreeW failed", failure);
            }
        }

        private static int regEnumKeyEx(
            MemorySegment hKey, int index, MemorySegment nameBuf, MemorySegment nameLen
        ) {
            try {
                return (int) REG_ENUM_KEY_EX_W.invokeExact(
                    hKey, index, nameBuf, nameLen,
                    MemorySegment.NULL, MemorySegment.NULL, MemorySegment.NULL, MemorySegment.NULL
                );
            } catch (Throwable failure) {
                throw new IllegalStateException("RegEnumKeyExW failed", failure);
            }
        }

        private static void regCloseKey(MemorySegment hKey) {
            try {
                int result = (int) REG_CLOSE_KEY.invokeExact(hKey);
                if (result != ERROR_SUCCESS) {
                    logger.warning("Could not close Windows registry key handle (error " + result + ").");
                }
            } catch (Throwable failure) {
                logger.log(Level.WARNING, "Could not close Windows registry key handle", failure);
            }
        }
    }
}
