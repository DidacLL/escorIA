package escoria.companion;

import java.util.Objects;
import javafx.geometry.Rectangle2D;

/**
 * Unfolding direction quadrant in Y-down JavaFX screen coordinates.
 * <p>
 * {@link #theta0Rad()} is the bisector angle (in Y-down Canvas/screen radians where
 * {@code 0} is {@code +X} right and {@code +PI/2} is {@code +Y} down) toward which the
 * Companion opens its 90-degree radial mouth.
 */
public enum UnfoldQuadrant {
    UP_LEFT(1.25 * Math.PI, -1, -1, true),
    UP_RIGHT(1.75 * Math.PI, 1, -1, false),
    DOWN_LEFT(0.75 * Math.PI, -1, 1, false),
    DOWN_RIGHT(0.25 * Math.PI, 1, 1, true);

    private final double theta0Rad;
    private final int dirX;
    private final int dirY;
    private final boolean horizontalAngleFirst;

    UnfoldQuadrant(double theta0Rad, int dirX, int dirY, boolean horizontalAngleFirst) {
        this.theta0Rad = theta0Rad;
        this.dirX = dirX;
        this.dirY = dirY;
        this.horizontalAngleFirst = horizontalAngleFirst;
    }

    /** Bisector angle in Y-down radians. */
    public double theta0Rad() {
        return theta0Rad;
    }

    /** Horizontal unfold sign: {@code -1} for left, {@code +1} for right. */
    public int dirX() {
        return dirX;
    }

    /** Vertical unfold sign: {@code -1} for up, {@code +1} for down. */
    public int dirY() {
        return dirY;
    }

    /**
     * Whether {@code a1 = theta0 - halfAngle} converges to the horizontal axis
     * (true for {@link #UP_LEFT} and {@link #DOWN_RIGHT}) or the vertical axis
     * (false for {@link #UP_RIGHT} and {@link #DOWN_LEFT}).
     */
    public boolean isHorizontalAngleFirst() {
        return horizontalAngleFirst;
    }

    /** Selects the quadrant that unfolds toward the interior of the given screen bounds. */
    public static UnfoldQuadrant forScreenPoint(double anchorX, double anchorY, Rectangle2D visualBounds) {
        Objects.requireNonNull(visualBounds, "visualBounds");
        return forScreenPoint(
            anchorX,
            anchorY,
            visualBounds.getMinX(),
            visualBounds.getMinY(),
            visualBounds.getWidth(),
            visualBounds.getHeight()
        );
    }

    /** Selects the quadrant that unfolds toward the interior of the specified bounds. */
    public static UnfoldQuadrant forScreenPoint(
        double anchorX,
        double anchorY,
        double minX,
        double minY,
        double width,
        double height
    ) {
        boolean openLeft = anchorX >= minX + width * 0.5;
        boolean openUp = anchorY >= minY + height * 0.5;
        if (openUp) {
            return openLeft ? UP_LEFT : UP_RIGHT;
        }
        return openLeft ? DOWN_LEFT : DOWN_RIGHT;
    }
}
