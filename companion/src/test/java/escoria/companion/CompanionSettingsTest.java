package escoria.companion;

import escoria.companion.CompanionMorphology.PupilShape;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CompanionSettingsTest {

    @Test
    void missingSettingsFileReturnsDefaults(@TempDir Path tempDir) throws IOException {
        Path missing = tempDir.resolve("nested").resolve("companion.properties");
        CompanionSettings loaded = CompanionSettings.load(missing);
        assertEquals(CompanionSettings.DEFAULT, loaded);
        assertFalse(loaded.hasAnchor());
    }

    @Test
    void roundTripSavePreservesUnrelatedKeysVerbatimWhileUpdatingCompanionKeys(@TempDir Path tempDir)
        throws IOException {
        Path settingsPath = tempDir.resolve("companion.properties");

        var initial = new Properties();
        initial.setProperty("custom.note", "keep");
        initial.setProperty("routine.trigger", "abc");
        initial.setProperty("alwaysOnTop", "false");
        initial.setProperty("opacity", "0.85");
        try (var writer = Files.newBufferedWriter(settingsPath, StandardCharsets.UTF_8)) {
            initial.store(writer, "Existing properties");
        }

        CompanionSettings loaded = CompanionSettings.load(settingsPath);
        assertFalse(loaded.alwaysOnTop());
        assertEquals(0.85, loaded.opacity(), 1e-6);

        CompanionSettings updated = new CompanionSettings(
            true,
            0.65,
            SurfaceMode.FRAMING,
            CompanionPalette.MIST,
            PupilShape.DIAMOND,
            1420.5,
            880.25
        );
        CompanionSettings.save(settingsPath, updated);

        var rawAfter = new Properties();
        try (var reader = Files.newBufferedReader(settingsPath, StandardCharsets.UTF_8)) {
            rawAfter.load(reader);
        }
        assertEquals("keep", rawAfter.getProperty("custom.note"));
        assertEquals("abc", rawAfter.getProperty("routine.trigger"));
        assertEquals("true", rawAfter.getProperty(CompanionSettings.KEY_ALWAYS_ON_TOP));
        assertEquals("0.65", rawAfter.getProperty(CompanionSettings.KEY_OPACITY));
        assertEquals("FRAMING", rawAfter.getProperty(CompanionSettings.KEY_SURFACE_MODE));
        assertEquals("MIST", rawAfter.getProperty(CompanionSettings.KEY_PALETTE));
        assertEquals("DIAMOND", rawAfter.getProperty(CompanionSettings.KEY_PUPIL_SHAPE));
        assertEquals("1420.5", rawAfter.getProperty(CompanionSettings.KEY_ANCHOR_X));
        assertEquals("880.25", rawAfter.getProperty(CompanionSettings.KEY_ANCHOR_Y));

        CompanionSettings reloaded = CompanionSettings.load(settingsPath);
        assertEquals(updated, reloaded);
        assertTrue(reloaded.hasAnchor());

        // Saving without anchor removes anchor keys while still preserving unrelated keys
        CompanionSettings.save(settingsPath, updated.withoutAnchor());
        var rawWithoutAnchor = new Properties();
        try (var reader = Files.newBufferedReader(settingsPath, StandardCharsets.UTF_8)) {
            rawWithoutAnchor.load(reader);
        }
        assertEquals("keep", rawWithoutAnchor.getProperty("custom.note"));
        assertEquals("abc", rawWithoutAnchor.getProperty("routine.trigger"));
        assertNull(rawWithoutAnchor.getProperty(CompanionSettings.KEY_ANCHOR_X));
        assertNull(rawWithoutAnchor.getProperty(CompanionSettings.KEY_ANCHOR_Y));
    }

    @Test
    void clampsAndValidatesOutOfRangeOrInvalidOpacityAndMalformedProperties(@TempDir Path tempDir)
        throws IOException {
        Path tooLowPath = tempDir.resolve("low.properties");
        Files.writeString(tooLowPath, "opacity=0.05\n", StandardCharsets.UTF_8);
        assertEquals(CompanionSettings.MIN_OPACITY, CompanionSettings.load(tooLowPath).opacity(), 1e-6);

        Path tooHighPath = tempDir.resolve("high.properties");
        Files.writeString(tooHighPath, "opacity=2.5\n", StandardCharsets.UTF_8);
        assertEquals(CompanionSettings.MAX_OPACITY, CompanionSettings.load(tooHighPath).opacity(), 1e-6);

        Path nonNumericPath = tempDir.resolve("bad.properties");
        Files.writeString(nonNumericPath, "opacity=not-a-number\n", StandardCharsets.UTF_8);
        assertEquals(CompanionSettings.DEFAULT_OPACITY, CompanionSettings.load(nonNumericPath).opacity(), 1e-6);

        Path nanPath = tempDir.resolve("nan.properties");
        Files.writeString(nanPath, "opacity=NaN\nalwaysOnTop=maybe\nsurfaceMode=BOGUS\nanchorX=10\n",
            StandardCharsets.UTF_8);
        CompanionSettings nanLoaded = CompanionSettings.load(nanPath);
        assertEquals(CompanionSettings.DEFAULT_OPACITY, nanLoaded.opacity(), 1e-6);
        assertEquals(CompanionSettings.DEFAULT_ALWAYS_ON_TOP, nanLoaded.alwaysOnTop());
        assertEquals(CompanionSettings.DEFAULT_SURFACE_MODE, nanLoaded.surfaceMode());
        assertFalse(nanLoaded.hasAnchor(), "Partial anchorX without anchorY must be ignored");
    }

    @Test
    void atomicSaveReplacesExistingFileWithoutLeavingTempFilesAndRecoversFromMalformedEscapes(@TempDir Path tempDir)
        throws IOException {
        Path settingsPath = tempDir.resolve("companion.properties");
        CompanionSettings first = CompanionSettings.DEFAULT.withOpacity(0.8).withPalette(CompanionPalette.SAGE);
        CompanionSettings.save(settingsPath, first);

        CompanionSettings second = first.withOpacity(0.55).withSurfaceMode(SurfaceMode.STRIP);
        CompanionSettings.save(settingsPath, second);

        assertEquals(second, CompanionSettings.load(settingsPath));
        try (var entries = Files.list(tempDir)) {
            var files = entries.toList();
            assertEquals(1, files.size(), "Atomic save must not leave sibling temp files behind");
            assertEquals(settingsPath, files.getFirst());
        }

        // Malformed unicode escape sequence triggers IllegalArgumentException in Properties.load
        Files.writeString(settingsPath, "opacity=\\uZZZZ\n", StandardCharsets.UTF_8);
        CompanionSettings recovered = CompanionSettings.DEFAULT.withPalette(CompanionPalette.CLAY);
        CompanionSettings.save(settingsPath, recovered);
        assertEquals(recovered, CompanionSettings.load(settingsPath));
    }
}
