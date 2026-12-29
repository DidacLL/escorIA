package escoria.companion;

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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CompanionSettingsTest {

    @TempDir
    Path tempDir;

    @Test
    void roundTripSavesAndLoadsAllFieldsForCustomAndAutoShadow() throws IOException {
        Path file = tempDir.resolve("companion.properties");

        var customMorph = new CompanionMorphology(
            CompanionShape.HEX,
            CompanionShape.DIAMOND,
            CompanionShape.SQUARE,
            "#A7B7A7",
            "#151918",
            "#CB795B",
            1.35,
            0.72,
            0.31,
            -0.14,
            0.19,
            false,
            "#1B2620",
            "#EDF2ED"
        );
        var settings = new CompanionSettings(false, 0.78, customMorph, 1240.5, 680.25);

        CompanionSettings.save(file, settings);
        CompanionSettings loaded = CompanionSettings.load(file);

        assertFalse(loaded.alwaysOnTop());
        assertEquals(0.78, loaded.opacity(), 1e-9);
        assertEquals(1240.5, loaded.anchorX(), 1e-9);
        assertEquals(680.25, loaded.anchorY(), 1e-9);
        assertEquals(customMorph, loaded.morphology());

        // Switching back to automatic shadow and clearing anchor removes custom shadow & anchor keys
        CompanionSettings autoSettings = loaded
            .withMorphology(loaded.morphology().withAutomaticShadow(true))
            .withoutAnchor();
        CompanionSettings.save(file, autoSettings);

        CompanionSettings reloadedAuto = CompanionSettings.load(file);
        assertTrue(reloadedAuto.morphology().automaticShadow());
        assertNull(reloadedAuto.morphology().customShadowDarkHex());
        assertNull(reloadedAuto.morphology().customShadowLightHex());
        assertFalse(reloadedAuto.hasAnchor());
        assertNull(reloadedAuto.anchorX());
        assertNull(reloadedAuto.anchorY());
    }

    @Test
    void savePreservesUnrelatedKeysInExistingPropertiesFile() throws IOException {
        Path file = tempDir.resolve("companion.properties");
        Files.writeString(
            file,
            """
            # Existing custom owner settings
            custom.unrelated.key = keep-me
            another.plugin.flag = 42
            """,
            StandardCharsets.UTF_8
        );

        CompanionSettings.save(file, CompanionSettings.DEFAULT.withOpacity(0.85));

        var raw = new Properties();
        try (var reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            raw.load(reader);
        }
        assertEquals("keep-me", raw.getProperty("custom.unrelated.key"));
        assertEquals("42", raw.getProperty("another.plugin.flag"));
        assertEquals("0.85", raw.getProperty(CompanionSettings.KEY_OPACITY));
    }

    @Test
    void positionChangePreservesOtherFrontendEditsAndContinuedOwnerValues() throws IOException {
        Path file = tempDir.resolve("companion.properties");
        String note = "custom.note=first" + '\\' + "\n  second\n";
        Files.writeString(file, "opacity=0.55\n" + note);
        var baseline = CompanionSettings.DEFAULT;
        CompanionSettings.saveChanges(file, baseline, baseline.withAnchor(124.0, 680.0));
        CompanionSettings loaded = CompanionSettings.load(file);
        assertEquals(0.55, loaded.opacity(), 1e-9);
        assertEquals(124.0, loaded.anchorX(), 1e-9);
        assertTrue(Files.readString(file).contains(note));
        var raw = new Properties();
        try (var reader = Files.newBufferedReader(file)) {
            raw.load(reader);
        }
        assertEquals("firstsecond", raw.getProperty("custom.note"));
    }

    @Test
    void malformedSettingsArePreservedWhenSaveCannotLoadThem() throws IOException {
        Path file = tempDir.resolve("companion.properties");
        String original = "broken=" + '\\' + "uZZZZ\ncustom.value=keep\n";
        Files.writeString(file, original, StandardCharsets.UTF_8);
        assertThrows(IOException.class, () -> CompanionSettings.save(file, CompanionSettings.DEFAULT));
        assertEquals(original, Files.readString(file, StandardCharsets.UTF_8));
    }

    @Test
    void loadHandlesMissingFileOutOfRangeValuesAndLegacyPupilShapeFallback() throws IOException {
        Path missing = tempDir.resolve("does-not-exist.properties");
        assertEquals(CompanionSettings.DEFAULT, CompanionSettings.load(missing));

        var props = new Properties();
        props.setProperty(CompanionSettings.KEY_ALWAYS_ON_TOP, "not-a-bool");
        props.setProperty(CompanionSettings.KEY_OPACITY, "0.05");
        props.setProperty(CompanionSettings.KEY_BODY_SCALE, "99.0");
        props.setProperty(CompanionSettings.KEY_EYE_SCALE, "NaN");
        props.setProperty(CompanionSettings.KEY_PUPIL_SCALE, "-3.0");
        props.setProperty(CompanionSettings.KEY_SHADOW_OFFSET_X, "2.5");
        props.setProperty(CompanionSettings.KEY_SHADOW_OFFSET_Y, "-2.5");
        props.setProperty(CompanionSettings.KEY_BODY_COLOR, "bad-hex");
        props.setProperty("pupilShape", "HEXAGON");
        props.setProperty(CompanionSettings.KEY_ANCHOR_X, "300.0");
        // Missing anchorY -> partial anchor discarded

        CompanionSettings parsed = CompanionSettings.fromProperties(props);
        assertEquals(CompanionSettings.DEFAULT_ALWAYS_ON_TOP, parsed.alwaysOnTop());
        assertEquals(CompanionSettings.MIN_OPACITY, parsed.opacity(), 1e-9);
        assertEquals(CompanionMorphology.MAX_BODY_SCALE, parsed.morphology().bodyScale(), 1e-9);
        assertEquals(CompanionMorphology.DEFAULT_EYE_SCALE, parsed.morphology().eyeScale(), 1e-9);
        assertEquals(CompanionMorphology.MIN_PUPIL_SCALE, parsed.morphology().pupilScale(), 1e-9);
        assertEquals(CompanionMorphology.MAX_SHADOW_OFFSET, parsed.morphology().shadowOffsetX(), 1e-9);
        assertEquals(CompanionMorphology.MIN_SHADOW_OFFSET, parsed.morphology().shadowOffsetY(), 1e-9);
        assertEquals(CompanionColors.DEFAULT_BODY_HEX, parsed.morphology().bodyColorHex());
        assertEquals(CompanionShape.HEX, parsed.morphology().pupilShape());
        assertFalse(parsed.hasAnchor());
        assertNull(parsed.anchorX());
        assertNull(parsed.anchorY());
    }
}
