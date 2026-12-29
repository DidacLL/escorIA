package escoria.protocol;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ApplicationPathsTest {

    @Test
    void resolvesOwnerDataRootSeparatelyFromInstalledBinariesWithExplicitOverrides() {
        assertEquals(
            Path.of("D:\\custom-root"),
            ApplicationPaths.resolveRoot("D:\\custom-root", "E:\\env-root", "C:\\app\\escorIA.exe",
                "Windows 11", "C:\\Users\\owner", "C:\\work", "C:\\Users\\owner\\AppData\\Roaming", null)
        );
        assertEquals(
            Path.of("E:\\env-root"),
            ApplicationPaths.resolveRoot(null, "E:\\env-root", "C:\\app\\escorIA.exe",
                "Windows 11", "C:\\Users\\owner", "C:\\work", "C:\\Users\\owner\\AppData\\Roaming", null)
        );
        assertEquals(
            Path.of("C:\\Users\\owner\\AppData\\Roaming", "escorIA"),
            ApplicationPaths.resolveRoot(null, null, "C:\\Users\\owner\\AppData\\Local\\escorIA\\escorIA.exe",
                "Windows 11", "C:\\Users\\owner", "C:\\work", "C:\\Users\\owner\\AppData\\Roaming", null)
        );
        assertEquals(
            Path.of("/home/owner", ".local", "share", "escorIA"),
            ApplicationPaths.resolveRoot(null, null, "/opt/escorIA/bin/escorIA",
                "Linux", "/home/owner", "/tmp", null, null)
        );
        assertEquals(
            Path.of("/Users/owner", "Library", "Application Support", "escorIA"),
            ApplicationPaths.resolveRoot(null, null, "/Applications/escorIA.app/Contents/MacOS/escorIA",
                "Mac OS X", "/Users/owner", "/tmp", null, null)
        );
        assertEquals(
            Path.of("C:\\work", ".escoria"),
            ApplicationPaths.resolveRoot(null, null, null,
                "Windows 11", "C:\\Users\\owner", "C:\\work", "C:\\Users\\owner\\AppData\\Roaming", null)
        );
    }
}
