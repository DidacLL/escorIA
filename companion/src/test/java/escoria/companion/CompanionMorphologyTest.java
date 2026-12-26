package escoria.companion;

import escoria.companion.CompanionMorphology.PupilShape;
import javafx.scene.paint.Color;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CompanionMorphologyTest {

    private static final double EPS = 1e-6;

    @Test
    void defaultMorphologyMatchesConsolidatedSingleEyeProportions() {
        CompanionMorphology def = CompanionMorphology.DEFAULT;

        assertEquals(34.0 / 53.0, def.scleraRatio(), 1e-9);
        assertEquals(-14.0 / 53.0, def.scleraOffsetXRatio(), 1e-9);
        assertEquals(-11.0 / 53.0, def.scleraOffsetYRatio(), 1e-9);

        assertEquals(13.0 / 53.0, def.irisRatio(), 1e-9);
        assertEquals(-24.0 / 53.0, def.irisOffsetXRatio(), 1e-9);
        assertEquals(-20.0 / 53.0, def.irisOffsetYRatio(), 1e-9);

        assertEquals(PupilShape.CIRCLE, def.pupilShape());
        assertEquals(CompanionPalette.MINERAL, def.palette());

        double r = def.radius();
        assertEquals(r * (34.0 / 53.0), def.scleraRadius(), 1e-9);
        assertEquals(r * (13.0 / 53.0), def.irisRadius(), 1e-9);
        assertEquals(r * (-14.0 / 53.0), def.scleraRestOffsetX(), 1e-9);
        assertEquals(r * (-11.0 / 53.0), def.scleraRestOffsetY(), 1e-9);
        assertEquals(r * (-24.0 / 53.0), def.irisRestOffsetX(), 1e-9);
        assertEquals(r * (-20.0 / 53.0), def.irisRestOffsetY(), 1e-9);
    }

    @Test
    void paletteTokensAndPresetsResolveExactHexColors() {
        assertEquals(Color.web("#DDD8C4"), CompanionPalette.color(CompanionPalette.MINERAL_HEX));
        assertEquals(Color.web("#A7B7A7"), CompanionPalette.color(CompanionPalette.SAGE_HEX));
        assertEquals(Color.web("#B5C9CE"), CompanionPalette.color(CompanionPalette.MIST_HEX));
        assertEquals(Color.web("#D3A99A"), CompanionPalette.color(CompanionPalette.CLAY_HEX));
        assertEquals(Color.web("#CB795B"), CompanionPalette.color(CompanionPalette.TERRACOTTA_HEX));
        assertEquals(Color.web("#303736"), CompanionPalette.color(CompanionPalette.GRAPHITE_HEX));

        for (CompanionPalette palette : CompanionPalette.values()) {
            assertNotNull(palette.bodyColor());
            assertNotNull(palette.scleraColor());
            assertNotNull(palette.irisColor());
            assertNotNull(palette.surfaceFillColor());
            assertNotNull(palette.surfaceBorderColor());
            assertNotNull(palette.accentColor());
            assertNotNull(palette.textColor());
            assertEquals(1.0, palette.surfaceFillColor().getOpacity(), EPS);
            assertEquals(palette, CompanionPalette.fromName(palette.name().toLowerCase(), CompanionPalette.MINERAL));
        }

        assertEquals(CompanionPalette.MINERAL, CompanionPalette.fromName("unknown", CompanionPalette.MINERAL));
        assertEquals(CompanionPalette.SAGE, CompanionPalette.fromName(null, CompanionPalette.SAGE));
    }

    @Test
    void pupilShapesAndMorphologyValidationWorkCleanly() {
        for (PupilShape shape : PupilShape.values()) {
            assertFalse(shape.displayName().isBlank());
            assertEquals(shape, PupilShape.fromName(shape.name().toLowerCase(), PupilShape.CIRCLE));
        }
        assertEquals(PupilShape.CIRCLE, PupilShape.fromName("invalid", PupilShape.CIRCLE));

        assertThrows(IllegalArgumentException.class, () -> CompanionMorphology.DEFAULT.withRadius(0.0));
        assertThrows(IllegalArgumentException.class, () -> CompanionMorphology.DEFAULT.withRadius(Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> CompanionMorphology.DEFAULT.withUnfoldSize(-10.0, 200.0));
        assertThrows(NullPointerException.class, () -> CompanionMorphology.DEFAULT.withPalette(null));
        assertThrows(NullPointerException.class, () -> CompanionMorphology.DEFAULT.withPupilShape(null));
    }
}
