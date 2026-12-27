package escoria.companion;

import java.util.Objects;

/**
 * Immutable procedural pose of the Companion evaluated at normalized phase {@code t ∈ [0, 1]}.
 * <p>
 * Coordinates {@code ex, ey, px, py, bob} are expressed in fractions of the outer body radius {@code R};
 * {@code esize, bodyX, bodyY} are scale factors; {@code cut, axis, roll} are radians;
 * {@code extension, info, opacity} are normalized in {@code [0, 1]}.
 */
public record CompanionPose(
    double ex,
    double ey,
    double px,
    double py,
    double esize,
    double cap,
    double top,
    double bottom,
    double slope,
    double roll,
    double cut,
    double axis,
    double extension,
    double info,
    double bob,
    double bodyX,
    double bodyY,
    double opacity
) {
    private static final double TAU = 2.0 * Math.PI;

    public static final CompanionPose NEUTRAL = new CompanionPose(
        -14.0 / 53.0,
        -11.0 / 53.0,
        -24.0 / 53.0,
        -20.0 / 53.0,
        1.0,
        0.0,
        -2.0,
        2.0,
        0.0,
        0.0,
        0.0,
        5.0 * Math.PI / 4.0,
        0.0,
        0.0,
        0.0,
        1.0,
        1.0,
        1.0
    );

    private static final CompanionPose POSE_ATTENTION =
        NEUTRAL.withEye(0.0, 0.0, 0.0, 0.0).withEsizeCap(1.55, 0.65);
    private static final CompanionPose POSE_SCEPTICAL = new CompanionPose(
        0.0, -0.18, 0.02, 0.27, 1.39, NEUTRAL.cap, -0.005, NEUTRAL.bottom, 0.19,
        NEUTRAL.roll, NEUTRAL.cut, NEUTRAL.axis, NEUTRAL.extension, NEUTRAL.info,
        NEUTRAL.bob, NEUTRAL.bodyX, NEUTRAL.bodyY, 1.0
    );
    private static final CompanionPose POSE_REST = new CompanionPose(
        0.0, -0.34, 0.0, 0.12, 1.42, NEUTRAL.cap, -0.34, NEUTRAL.bottom, NEUTRAL.slope,
        NEUTRAL.roll, NEUTRAL.cut, NEUTRAL.axis, NEUTRAL.extension, NEUTRAL.info,
        NEUTRAL.bob, NEUTRAL.bodyX, NEUTRAL.bodyY, 1.0
    );
    private static final CompanionPose POSE_BLINK = new CompanionPose(
        NEUTRAL.ex, NEUTRAL.ey, NEUTRAL.px, NEUTRAL.py, NEUTRAL.esize, NEUTRAL.cap,
        -0.207, -0.205, NEUTRAL.slope, NEUTRAL.roll, NEUTRAL.cut, NEUTRAL.axis,
        NEUTRAL.extension, NEUTRAL.info, NEUTRAL.bob, NEUTRAL.bodyX, NEUTRAL.bodyY, 1.0
    );
    private static final CompanionPose POSE_CONCERN = new CompanionPose(
        -0.04, -0.18, -0.02, 0.21, 1.28, NEUTRAL.cap, 0.015, NEUTRAL.bottom, 0.10,
        NEUTRAL.roll, NEUTRAL.cut, NEUTRAL.axis, NEUTRAL.extension, NEUTRAL.info,
        NEUTRAL.bob, NEUTRAL.bodyX, NEUTRAL.bodyY, 1.0
    );
    private static final CompanionPose POSE_LISTENING =
        NEUTRAL.withEye(-0.02, -0.06, -0.02, -0.06).withEsizeCap(1.38, 0.48);
    private static final CompanionPose POSE_CURIOUS = new CompanionPose(
        0.24, -0.25, 0.35, -0.38, 1.12, NEUTRAL.cap, -0.46, NEUTRAL.bottom, -0.16,
        -0.20, NEUTRAL.cut, NEUTRAL.axis, NEUTRAL.extension, NEUTRAL.info,
        NEUTRAL.bob, NEUTRAL.bodyX, NEUTRAL.bodyY, 1.0
    );
    private static final CompanionPose POSE_SURPRISE =
        NEUTRAL.withEye(0.0, 0.0, 0.0, 0.0).withEsizeCap(1.30, NEUTRAL.cap);
    private static final CompanionPose POSE_HOVER =
        NEUTRAL.withEye(0.22, -0.15, 0.34, -0.23);
    private static final CompanionPose POSE_PRESS = new CompanionPose(
        0.0, 0.0, 0.0, 0.0, NEUTRAL.esize, NEUTRAL.cap, NEUTRAL.top, NEUTRAL.bottom, NEUTRAL.slope,
        NEUTRAL.roll, NEUTRAL.cut, NEUTRAL.axis, NEUTRAL.extension, NEUTRAL.info,
        NEUTRAL.bob, 1.04, 0.94, 1.0
    );
    private static final CompanionPose POSE_DRAG = new CompanionPose(
        0.29, 0.22, 0.39, 0.33, NEUTRAL.esize, NEUTRAL.cap, NEUTRAL.top, NEUTRAL.bottom, NEUTRAL.slope,
        0.13, NEUTRAL.cut, NEUTRAL.axis, NEUTRAL.extension, NEUTRAL.info,
        NEUTRAL.bob, NEUTRAL.bodyX, NEUTRAL.bodyY, 1.0
    );
    private static final CompanionPose POSE_SUCCESS =
        NEUTRAL.withEye(0.04, -0.20, 0.10, -0.29);
    private static final CompanionPose POSE_FAILURE = new CompanionPose(
        0.0, -0.18, 0.02, 0.27, 1.39, NEUTRAL.cap, -0.005, NEUTRAL.bottom, -0.21,
        NEUTRAL.roll, NEUTRAL.cut, NEUTRAL.axis, NEUTRAL.extension, NEUTRAL.info,
        NEUTRAL.bob, NEUTRAL.bodyX, NEUTRAL.bodyY, 1.0
    );
    private static final CompanionPose POSE_SLEEP = POSE_REST;
    private static final CompanionPose POSE_COMMUNICATE = new CompanionPose(
        0.04, 0.10, -0.04, 0.08, NEUTRAL.esize, NEUTRAL.cap, NEUTRAL.top, NEUTRAL.bottom, NEUTRAL.slope,
        NEUTRAL.roll, 0.0, Math.PI, 1.0, 1.0, NEUTRAL.bob, NEUTRAL.bodyX, NEUTRAL.bodyY, 1.0
    );
    private static final CompanionPose POSE_PRESENT = new CompanionPose(
        8.0 / 38.0, 8.0 / 38.0, 7.0 / 38.0, 8.0 / 38.0,
        NEUTRAL.esize, NEUTRAL.cap, NEUTRAL.top, NEUTRAL.bottom, NEUTRAL.slope,
        NEUTRAL.roll, Math.PI / 4.0, Math.PI * 1.25, 1.0, 1.0,
        NEUTRAL.bob, NEUTRAL.bodyX, NEUTRAL.bodyY, 1.0
    );

    /** Smoothstep easing {@code c*c*(3 - 2*c)} with {@code t} clamped to {@code [0, 1]}. */
    public static double smooth(double t) {
        double c = clamp01(t);
        return c * c * (3.0 - 2.0 * c);
    }

    /** Linear interpolation {@code a + (b - a) * t}. */
    public static double mix(double a, double b, double t) {
        return a + (b - a) * t;
    }

    /** Evaluates {@code gesture} at normalized phase {@code t ∈ [0, 1]} in the reference {@link UnfoldQuadrant#UP_LEFT} frame. */
    public static CompanionPose evaluate(CompanionGesture gesture, double t) {
        return evaluateForQuadrant(gesture, t, UnfoldQuadrant.UP_LEFT);
    }

    /**
     * Evaluates {@code gesture} at normalized phase {@code t ∈ [0, 1]} adapted for {@code quadrant}.
     * Preserves {@link UnfoldQuadrant#UP_LEFT} ({@code 5*PI/4}) as the exact reference frame.
     */
    public static CompanionPose evaluateForQuadrant(
        CompanionGesture gesture,
        double t,
        UnfoldQuadrant quadrant
    ) {
        Objects.requireNonNull(gesture, "gesture");
        Objects.requireNonNull(quadrant, "quadrant");
        double phase = clamp01(t);
        double hold = smooth(phase / 0.26) * (1.0 - smooth((phase - 0.72) / 0.28));

        return switch (gesture) {
            case NEUTRAL -> NEUTRAL;
            case SURPRISE -> {
                double d = smooth(phase / 0.14) * (1.0 - smooth((phase - 0.36) / 0.64));
                yield interpolate(POSE_SURPRISE, d).withBodyMotion(-0.035 * d, NEUTRAL.bodyX, NEUTRAL.bodyY);
            }
            case LISTENING -> {
                double d = smooth(phase / 0.27) * (1.0 - smooth((phase - 0.82) / 0.18));
                CompanionPose base = interpolate(POSE_LISTENING, d);
                double pxJitter = 0.025 * Math.sin(TAU * phase) * Math.sin(Math.PI * phase);
                yield base.withEye(base.ex, base.ey, base.px + pxJitter, base.py);
            }
            case IDLE -> {
                double wave = Math.sin(TAU * phase);
                double blink = smooth((phase - 0.75) / 0.045) * (1.0 - smooth((phase - 0.815) / 0.065));
                yield new CompanionPose(
                    NEUTRAL.ex + 0.012 * wave,
                    NEUTRAL.ey + 0.008 * wave,
                    NEUTRAL.px,
                    NEUTRAL.py,
                    NEUTRAL.esize,
                    NEUTRAL.cap,
                    mix(NEUTRAL.top, POSE_BLINK.top, blink),
                    mix(NEUTRAL.bottom, POSE_BLINK.bottom, blink),
                    NEUTRAL.slope,
                    NEUTRAL.roll,
                    NEUTRAL.cut,
                    NEUTRAL.axis,
                    NEUTRAL.extension,
                    NEUTRAL.info,
                    0.018 * wave,
                    NEUTRAL.bodyX,
                    NEUTRAL.bodyY,
                    1.0
                );
            }
            case WAKE -> {
                CompanionPose base = interpolate(POSE_SLEEP, 1.0 - smooth(phase / 0.55));
                double bob = -0.12 * Math.sin(Math.PI * smooth(phase / 0.76));
                double bodyX = 1.0 + 0.025 * Math.sin(TAU * phase);
                double bodyY = 1.0 - 0.03 * Math.sin(TAU * phase);
                double opacity = smooth(phase / 0.18);
                yield base.withBodyMotion(bob, bodyX, bodyY).withOpacity(opacity);
            }
            case SHUTDOWN -> {
                CompanionPose base = interpolate(POSE_SLEEP, smooth(phase / 0.65));
                double bob = 0.05 * smooth(phase);
                double opacity = 1.0 - smooth((phase - 0.7) / 0.3);
                yield base.withBodyMotion(bob, base.bodyX, base.bodyY).withOpacity(opacity);
            }
            case AFFIRM -> {
                double wave = Math.sin(TAU * phase) * Math.sin(Math.PI * phase);
                double sinPi = Math.sin(Math.PI * phase);
                double env = sinPi * sinPi;
                yield NEUTRAL.withEye(
                    mix(NEUTRAL.ex, -0.13, env),
                    mix(NEUTRAL.ey, -0.08, env) + 0.14 * wave,
                    mix(NEUTRAL.px, -0.20, env),
                    mix(NEUTRAL.py, -0.14, env) + 0.20 * wave
                );
            }
            case TURN, NEGATE -> {
                double freq = gesture == CompanionGesture.NEGATE ? 2.0 : 1.0;
                double wave = Math.sin(TAU * freq * phase) * Math.sin(Math.PI * phase);
                double sinPi = Math.sin(Math.PI * phase);
                double env = sinPi * sinPi;
                yield NEUTRAL.withEye(
                    mix(NEUTRAL.ex, 0.0, env) + 0.24 * wave,
                    mix(NEUTRAL.ey, -0.12, env),
                    mix(NEUTRAL.px, 0.0, env) + 0.34 * wave,
                    mix(NEUTRAL.py, -0.19, env)
                );
            }
            case BLINK -> interpolate(POSE_BLINK, smooth(phase / 0.36) * (1.0 - smooth((phase - 0.51) / 0.49)));
            case ACTIVITY -> {
                double a = smooth(phase / 0.19) * (1.0 - smooth((phase - 0.79) / 0.21));
                double scan = smooth((phase - 0.23) / 0.17) - smooth((phase - 0.61) / 0.17);
                yield NEUTRAL.withEye(
                    mix(NEUTRAL.ex, -0.12, a) + 0.27 * scan,
                    mix(NEUTRAL.ey, -0.23, a) + 0.05 * scan,
                    mix(NEUTRAL.px, -0.20, a) + 0.39 * scan,
                    mix(NEUTRAL.py, -0.33, a) + 0.09 * scan
                );
            }
            case CLICK -> evaluateClickImpulse(impulse(phase / 0.48));
            case DOUBLE_CLICK -> evaluateClickImpulse(Math.max(impulse(phase / 0.32), impulse((phase - 0.35) / 0.32)));
            case PRESS -> interpolate(POSE_PRESS, hold).withBodyMotion(0.04 * hold, mix(NEUTRAL.bodyX, POSE_PRESS.bodyX, hold), mix(NEUTRAL.bodyY, POSE_PRESS.bodyY, hold));
            case DRAG -> interpolate(POSE_DRAG, hold).withBodyMotion(-0.06 * hold, NEUTRAL.bodyX, NEUTRAL.bodyY);
            case SUCCESS -> {
                CompanionPose base = interpolate(POSE_SUCCESS, hold);
                double lift = Math.sin(Math.PI * phase) * hold;
                yield base.withBodyMotion(-0.07 * lift, 1.0 - 0.012 * lift, 1.0 + 0.025 * lift);
            }
            case COMMUNICATE -> {
                double d = smooth(phase / 0.48);
                CompanionPose target = quadrant.dirX() < 0
                    ? POSE_COMMUNICATE
                    : POSE_COMMUNICATE.withEye(-POSE_COMMUNICATE.ex, POSE_COMMUNICATE.ey, -POSE_COMMUNICATE.px, POSE_COMMUNICATE.py);
                CompanionPose base = interpolate(target, d);
                double commAxis = quadrant.dirX() < 0 ? Math.PI : 0.0;
                yield base.withSurface(
                    0.0,
                    commAxis,
                    smooth((phase - 0.18) / 0.57),
                    smooth((phase - 0.82) / 0.18)
                );
            }
            case PRESENT, MENU, SEARCH -> {
                double d = smooth(phase / 0.48);
                CompanionPose target = POSE_PRESENT.withEye(
                    -quadrant.dirX() * (8.0 / 38.0),
                    -quadrant.dirY() * (8.0 / 38.0),
                    -quadrant.dirX() * (7.0 / 38.0),
                    -quadrant.dirY() * (8.0 / 38.0)
                );
                CompanionPose base = interpolate(target, d);
                yield base.withSurface(
                    d * (Math.PI / 4.0),
                    quadrant.theta0Rad(),
                    smooth((phase - 0.18) / 0.57),
                    smooth((phase - 0.82) / 0.18)
                );
            }
            case CORNER -> {
                double d = smooth(phase);
                yield NEUTRAL.withEye(
                    NEUTRAL.ex + quadrant.dirX() * 0.02 * d,
                    NEUTRAL.ey + quadrant.dirY() * 0.02 * d,
                    NEUTRAL.px + quadrant.dirX() * 0.02 * d,
                    NEUTRAL.py + quadrant.dirY() * 0.02 * d
                );
            }
            case ATTENTION, WAIT -> interpolate(POSE_ATTENTION, hold);
            case SCEPTICAL -> interpolate(POSE_SCEPTICAL, hold);
            case REST, SLEEP, DISCONNECT -> interpolate(POSE_REST, hold);
            case CONCERN -> interpolate(POSE_CONCERN, hold);
            case CURIOUS -> interpolate(POSE_CURIOUS, hold);
            case HOVER -> interpolate(POSE_HOVER, hold);
            case FAILURE -> interpolate(POSE_FAILURE, hold);
        };
    }

    private static CompanionPose evaluateClickImpulse(double v) {
        return NEUTRAL.withBodyMotion(-0.045 * v, 1.0 + 0.022 * v, 1.0 - 0.035 * v);
    }

    private static CompanionPose interpolate(CompanionPose target, double t) {
        return new CompanionPose(
            mix(NEUTRAL.ex, target.ex, t),
            mix(NEUTRAL.ey, target.ey, t),
            mix(NEUTRAL.px, target.px, t),
            mix(NEUTRAL.py, target.py, t),
            mix(NEUTRAL.esize, target.esize, t),
            mix(NEUTRAL.cap, target.cap, t),
            mix(NEUTRAL.top, target.top, t),
            mix(NEUTRAL.bottom, target.bottom, t),
            mix(NEUTRAL.slope, target.slope, t),
            mix(NEUTRAL.roll, target.roll, t),
            mix(NEUTRAL.cut, target.cut, t),
            mix(NEUTRAL.axis, target.axis, t),
            mix(NEUTRAL.extension, target.extension, t),
            mix(NEUTRAL.info, target.info, t),
            mix(NEUTRAL.bob, target.bob, t),
            mix(NEUTRAL.bodyX, target.bodyX, t),
            mix(NEUTRAL.bodyY, target.bodyY, t),
            1.0
        );
    }

    private static double impulse(double t) {
        return Math.sin(Math.PI * clamp01(t));
    }

    private static double clamp01(double value) {
        if (!Double.isFinite(value)) {
            return 0.0;
        }
        return Math.max(0.0, Math.min(1.0, value));
    }

    private CompanionPose withEye(double ex, double ey, double px, double py) {
        return new CompanionPose(
            ex, ey, px, py, esize, cap, top, bottom, slope, roll,
            cut, axis, extension, info, bob, bodyX, bodyY, opacity
        );
    }

    private CompanionPose withEsizeCap(double esize, double cap) {
        return new CompanionPose(
            ex, ey, px, py, esize, cap, top, bottom, slope, roll,
            cut, axis, extension, info, bob, bodyX, bodyY, opacity
        );
    }

    private CompanionPose withBodyMotion(double bob, double bodyX, double bodyY) {
        return new CompanionPose(
            ex, ey, px, py, esize, cap, top, bottom, slope, roll,
            cut, axis, extension, info, bob, bodyX, bodyY, opacity
        );
    }

    private CompanionPose withSurface(double cut, double axis, double extension, double info) {
        return new CompanionPose(
            ex, ey, px, py, esize, cap, top, bottom, slope, roll,
            cut, axis, extension, info, bob, bodyX, bodyY, opacity
        );
    }

    private CompanionPose withOpacity(double opacity) {
        return new CompanionPose(
            ex, ey, px, py, esize, cap, top, bottom, slope, roll,
            cut, axis, extension, info, bob, bodyX, bodyY, clamp01(opacity)
        );
    }

    /**
     * Blends a live gaze target (from mouse proximity or ambient glances) into this evaluated pose
     * without altering surface aperture, eyelids, or body deformation.
     */
    public CompanionPose blendGaze(
        double targetEx,
        double targetEy,
        double targetPx,
        double targetPy,
        double extraEsize,
        double extraRoll,
        double extraBob,
        double weight
    ) {
        double w = clamp01(weight);
        if (w <= 1e-6) {
            return this;
        }
        return new CompanionPose(
            mix(ex, targetEx, w),
            mix(ey, targetEy, w),
            mix(px, targetPx, w),
            mix(py, targetPy, w),
            esize + extraEsize * w,
            cap,
            top,
            bottom,
            slope,
            roll + extraRoll * w,
            cut,
            axis,
            extension,
            info,
            bob + extraBob * w,
            bodyX,
            bodyY,
            opacity
        );
    }
}
