package escoria.core;

import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Safe, user-scoped Windows Explorer context menu registry manager using Java 25 Panama FFM
 * ({@code advapi32.dll}) under {@code HKEY_CURRENT_USER} (no administrator rights required).
 *
 * <p>Every entry is strictly namespaced under {@code escorIA_<uuid>} so enable, disable, delete,
 * and startup reconciliation only ever create or remove escorIA-owned keys.
 */
final class WindowsContextMenuRegistry implements ContextMenuRegistry {

    static final String DEFAULT_BASE_PREFIX = "Software\\Classes";
    static final String KEY_PREFIX = "escorIA_";

    private static final MemorySegment HKEY_CURRENT_USER = MemorySegment.ofAddress(0x80000001L);
    private static final int KEY_READ = 0x20019;
    private static final int KEY_WRITE = 0x20006;
    private static final int REG_SZ = 1;
    private static final int ERROR_SUCCESS = 0;
    private static final int ERROR_FILE_NOT_FOUND = 2;
    private static final int ERROR_NO_MORE_ITEMS = 259;

    private final String basePrefix;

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
        ContextMenuTrigger.Target target,
        List<String> normalizedExtensions,
        Path coreRoot
    ) throws IOException {
        ensureSupported();
        Objects.requireNonNull(triggerId, "triggerId");
        Objects.requireNonNull(target, "target");

        // Clean any prior target entries for this trigger before writing the new set.
        unregister(triggerId);

        String displayLabel = label.startsWith("escorIA") ? label : "escorIA: " + label;
        Path launcherExe = findLauncherExecutable(coreRoot);
        String iconValue = launcherExe != null ? launcherExe + ",0" : null;
        String appliesTo = buildAppliesTo(normalizedExtensions);

        try {
            switch (target) {
                case FILES -> writeEntry(
                    filesShellBase(), triggerId, displayLabel, iconValue, appliesTo,
                    buildCommand(launcherExe, triggerId, "%1")
                );
                case DIRECTORIES -> writeEntry(
                    directoriesShellBase(), triggerId, displayLabel, iconValue, null,
                    buildCommand(launcherExe, triggerId, "%1")
                );
                case DIRECTORY_BACKGROUND -> writeEntry(
                    directoryBackgroundShellBase(), triggerId, displayLabel, iconValue, null,
                    buildCommand(launcherExe, triggerId, "%V")
                );
                case FILES_AND_DIRECTORIES -> {
                    writeEntry(
                        filesShellBase(), triggerId, displayLabel, iconValue, appliesTo,
                        buildCommand(launcherExe, triggerId, "%1")
                    );
                    writeEntry(
                        directoriesShellBase(), triggerId, displayLabel, iconValue, null,
                        buildCommand(launcherExe, triggerId, "%1")
                    );
                }
            }
        } catch (IOException | RuntimeException failure) {
            unregister(triggerId);
            throw failure;
        }
    }

    @Override
    public void unregister(UUID triggerId) {
        if (!isSupported() || triggerId == null) {
            return;
        }
        String keyName = KEY_PREFIX + triggerId;
        deleteTreeQuietly(filesShellBase() + "\\" + keyName);
        deleteTreeQuietly(directoriesShellBase() + "\\" + keyName);
        deleteTreeQuietly(directoryBackgroundShellBase() + "\\" + keyName);
    }

    @Override
    public void reconcile(Set<UUID> activeIds) {
        if (!isSupported()) {
            return;
        }
        for (String base : List.of(filesShellBase(), directoriesShellBase(), directoryBackgroundShellBase())) {
            for (String subkey : listSubkeys(base)) {
                if (!subkey.startsWith(KEY_PREFIX)) {
                    continue;
                }
                String rawId = subkey.substring(KEY_PREFIX.length());
                try {
                    UUID id = UUID.fromString(rawId);
                    if (!activeIds.contains(id)) {
                        deleteTreeQuietly(base + "\\" + subkey);
                    }
                } catch (IllegalArgumentException ignored) {
                    // Leave unexpected non-UUID keys untouched.
                }
            }
        }
    }

    List<String> listSubkeys(String subKeyPath) {
        if (!isSupported()) {
            return List.of();
        }
        var result = new ArrayList<String>();
        try (var arena = Arena.ofConfined()) {
            var hKeyOut = arena.allocate(ValueLayout.ADDRESS);
            int openRes = Native.regOpenKeyEx(HKEY_CURRENT_USER, allocUtf16(arena, subKeyPath), KEY_READ, hKeyOut);
            if (openRes != ERROR_SUCCESS) {
                return List.of();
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
                        break;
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

    private void deleteTreeQuietly(String subKeyPath) {
        try (var arena = Arena.ofConfined()) {
            int res = Native.regDeleteTree(HKEY_CURRENT_USER, allocUtf16(arena, subKeyPath));
            if (res != ERROR_SUCCESS && res != ERROR_FILE_NOT_FOUND) {
                // Best-effort cleanup; avoid leaving partially failing teardown.
            }
        }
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
            String safe = ext.replace("\"", "");
            if (!safe.isEmpty()) {
                clauses.add("System.FileExtension:=\"" + safe + "\"");
            }
        }
        return clauses.isEmpty() ? null : String.join(" OR ", clauses);
    }

    static String buildCommand(Path launcherExe, UUID triggerId, String pathToken) {
        if (launcherExe != null) {
            return "\"" + launcherExe.toAbsolutePath() + "\" --fire-trigger " + triggerId + " \"" + pathToken + "\"";
        }
        Path javaw = Path.of(System.getProperty("java.home"), "bin", "javaw.exe");
        String javaBin = Files.isRegularFile(javaw)
            ? javaw.toAbsolutePath().toString()
            : Path.of(System.getProperty("java.home"), "bin", "java.exe").toAbsolutePath().toString();
        String cp = System.getProperty("java.class.path", "");
        return "\"" + javaBin + "\" -cp \"" + cp + "\" escoria.application.Launcher --fire-trigger "
            + triggerId + " \"" + pathToken + "\"";
    }

    private static Path findLauncherExecutable(Path coreRoot) {
        String appPath = System.getProperty("jpackage.app-path");
        if (appPath != null && !appPath.isBlank()) {
            Path dir = Path.of(appPath).toAbsolutePath().getParent();
            if (dir != null) {
                Path launcher = dir.resolve("escorIA.exe");
                if (Files.isRegularFile(launcher)) {
                    return launcher;
                }
            }
        }
        if (coreRoot != null) {
            Path launcher = coreRoot.resolve("escorIA.exe");
            if (Files.isRegularFile(launcher)) {
                return launcher;
            }
        }
        return null;
    }

    private static void ensureSupported() throws IOException {
        if (!isSupported()) {
            throw new IOException("ContextMenuTrigger is currently supported on Windows.");
        }
    }

    private static MemorySegment allocUtf16(Arena arena, String value) {
        char[] chars = value.toCharArray();
        MemorySegment segment = arena.allocate((long) (chars.length + 1) * Character.BYTES, Character.BYTES);
        MemorySegment.copy(chars, 0, segment, ValueLayout.JAVA_CHAR, 0, chars.length);
        segment.setAtIndex(ValueLayout.JAVA_CHAR, chars.length, (char) 0);
        return segment;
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
                int ignored = (int) REG_CLOSE_KEY.invokeExact(hKey);
            } catch (Throwable ignored) {}
        }
    }
}
