package escoria.protocol;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ApplicationPathsTest {

    @Test
    void resolvesOwnerDataRootSeparatelyFromInstalledBinariesWithExplicitOverrides() {
        assertEquals(
            Path.of("D:\\custom-root").toAbsolutePath().normalize(),
            ApplicationPaths.resolveRoot(new ApplicationPaths.Environment(
                "D:\\custom-root", "E:\\env-root", "C:\\app\\escorIA.exe",
                "Windows 11", "C:\\Users\\owner", "C:\\work", "C:\\Users\\owner\\AppData\\Local", null
            ))
        );
        assertEquals(
            Path.of("E:\\env-root").toAbsolutePath().normalize(),
            ApplicationPaths.resolveRoot(new ApplicationPaths.Environment(
                null, "E:\\env-root", "C:\\app\\escorIA.exe",
                "Windows 11", "C:\\Users\\owner", "C:\\work", "C:\\Users\\owner\\AppData\\Local", null
            ))
        );
        assertEquals(
            Path.of("C:\\Users\\owner\\AppData\\Roaming", "escorIA").toAbsolutePath().normalize(),
            ApplicationPaths.resolveRoot(new ApplicationPaths.Environment(
                null, null, "C:\\Users\\owner\\AppData\\Local\\escorIA\\escorIA.exe",
                "Windows 11", "C:\\Users\\owner", "C:\\work", "C:\\Users\\owner\\AppData\\Roaming", null
            ))
        );
        assertEquals(
            Path.of("/home/owner", ".local", "share", "escorIA").toAbsolutePath().normalize(),
            ApplicationPaths.resolveRoot(new ApplicationPaths.Environment(
                null, null, "/opt/escorIA/bin/escorIA",
                "Linux", "/home/owner", "/tmp", null, null
            ))
        );
        assertEquals(
            Path.of("/var/xdg", "escorIA").toAbsolutePath().normalize(),
            ApplicationPaths.resolveRoot(new ApplicationPaths.Environment(
                null, null, "/opt/escorIA/bin/escorIA",
                "Linux", "/home/owner", "/tmp", null, "/var/xdg"
            ))
        );
        assertEquals(
            Path.of("/Users/owner", "Library", "Application Support", "escorIA").toAbsolutePath().normalize(),
            ApplicationPaths.resolveRoot(new ApplicationPaths.Environment(
                null, null, "/Applications/escorIA.app/Contents/MacOS/escorIA",
                "Mac OS X", "/Users/owner", "/tmp", null, null
            ))
        );
        assertEquals(
            Path.of("C:\\work", ".escoria").toAbsolutePath().normalize(),
            ApplicationPaths.resolveRoot(new ApplicationPaths.Environment(
                null, null, null,
                "Windows 11", "C:\\Users\\owner", "C:\\work", "C:\\Users\\owner\\AppData\\Local", null
            ))
        );
        assertEquals(
            Path.of("relative-root").toAbsolutePath().normalize(),
            ApplicationPaths.resolveRoot(new ApplicationPaths.Environment(
                "relative-root", null, null,
                "Windows 11", "C:\\Users\\owner", "C:\\work", "C:\\Users\\owner\\AppData\\Local", null
            ))
        );
    }

    @Test
    void resolvesInstalledDocumentationAcrossWindowsLinuxAndMacLayouts(@TempDir Path temp) throws IOException {
        Path winRoot = Files.createDirectories(temp.resolve("win-install"));
        Path winDocs = Files.createDirectories(winRoot.resolve("documentation"));
        assertEquals(winDocs, ApplicationPaths.resolveDocumentationDirectory(winRoot));

        Path linuxBin = Files.createDirectories(temp.resolve("linux-install/bin"));
        Path linuxDocs = Files.createDirectories(temp.resolve("linux-install/lib/documentation"));
        assertEquals(linuxDocs, ApplicationPaths.resolveDocumentationDirectory(linuxBin));

        Path macBin = Files.createDirectories(temp.resolve("escorIA.app/Contents/MacOS"));
        Path macDocs = Files.createDirectories(temp.resolve("escorIA.app/Contents/documentation"));
        assertEquals(macDocs, ApplicationPaths.resolveDocumentationDirectory(macBin));
    }
}
