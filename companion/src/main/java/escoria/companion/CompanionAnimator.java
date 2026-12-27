package escoria.companion;

import java.util.Objects;
import javafx.animation.AnimationTimer;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.ReadOnlyDoubleProperty;
import javafx.beans.property.SimpleDoubleProperty;

/**
 * Procedural animation driver for the Companion creature.
 *
 * <p>Manages four orthogonal layers cleanly:
 * <ul>
 *   <li>Ambient loop ({@link CompanionGesture#IDLE}, {@link CompanionGesture#ACTIVITY},
 *       {@link CompanionGesture#DISCONNECT}, {@link CompanionGesture#CORNER})</li>
 *   <li>One-shot physical or expressive gestures ({@code CLICK}, {@code DOUBLE_CLICK},
 *       {@code SUCCESS}, {@code FAILURE}, {@code SURPRISE}, etc.)</li>
 *   <li>Held interactive states ({@code PRESS}, {@code DRAG})</li>
 *   <li>Smooth damped reversible radial surfaces ({@code COMMUNICATE}, {@code PRESENT},
 *       {@code MENU}, {@code SEARCH}) using the study's exact damping curve</li>
 * </ul>
 */
public final class CompanionAnimator {
    private static final double MAX_DT_SECONDS = 0.08;
    private static final double RADIAL_DAMP_BASE = 0.91;
    private static final double HOLD_PEAK_PHASE = 0.5;
    private static final double SETTLE_EPSILON = 0.001;

    private final CompanionCreatureView view;
    private final Runnable onFrameUpdated;
    private final DoubleProperty surfaceProgress = new SimpleDoubleProperty(this, "surfaceProgress", 0.0);

    private CompanionGesture ambientGesture = CompanionGesture.IDLE;
    private double ambientPhase;

    private CompanionGesture activeSurface;
    private double surfaceTarget;
    private double briefAutoRetractRemaining = -1.0;

    private CompanionGesture heldGesture;
    private double heldPhase;
    private boolean holding;

    private CompanionGesture oneShotGesture;
    private double oneShotPhase;
    private double oneShotDuration;
    private Runnable onOneShotFinished;

    private AnimationTimer timer;
    private long lastTickNanos;
    private boolean running;

    public CompanionAnimator(CompanionCreatureView view) {
        this(view, () -> {});
    }

    public CompanionAnimator(CompanionCreatureView view, Runnable onFrameUpdated) {
        this.view = Objects.requireNonNull(view, "view");
        this.onFrameUpdated = Objects.requireNonNull(onFrameUpdated, "onFrameUpdated");
        applyCurrentPose();
    }

    public ReadOnlyDoubleProperty surfaceProgressProperty() {
        return surfaceProgress;
    }

    public double getSurfaceProgress() {
        return surfaceProgress.get();
    }

    public CompanionGesture getAmbientGesture() {
        return ambientGesture;
    }

    public CompanionGesture getActiveSurface() {
        return activeSurface;
    }

    public boolean isSurfaceTargetOpen() {
        return activeSurface != null && surfaceTarget >= 0.5;
    }

    public boolean isSurfaceOpen() {
        return activeSurface != null && surfaceProgress.get() >= 0.98;
    }

    public boolean isSurfaceRetracted() {
        return activeSurface == null && surfaceProgress.get() <= SETTLE_EPSILON;
    }

    /** Starts the continuous procedural animation loop. */
    public void start() {
        if (running) {
            return;
        }
        running = true;
        lastTickNanos = 0L;
        timer = new AnimationTimer() {
            @Override
            public void handle(long now) {
                if (!running) {
                    return;
                }
                if (lastTickNanos == 0L) {
                    lastTickNanos = now;
                    return;
                }
                double dt = Math.min(MAX_DT_SECONDS, Math.max(0.0, (now - lastTickNanos) / 1_000_000_000.0));
                lastTickNanos = now;
                step(dt);
            }
        };
        timer.start();
    }

    /** Stops the animation loop cleanly. */
    public void stop() {
        running = false;
        if (timer != null) {
            timer.stop();
            timer = null;
        }
    }

    /** Sets the underlying ambient loop (e.g. {@code IDLE}, {@code ACTIVITY}, {@code DISCONNECT}, {@code CORNER}). */
    public void setAmbientGesture(CompanionGesture gesture) {
        Objects.requireNonNull(gesture, "gesture");
        if (this.ambientGesture == gesture) {
            return;
        }
        this.ambientGesture = gesture;
        this.ambientPhase = 0.0;
        applyCurrentPose();
    }

    /** Plays a one-shot expressive or physical gesture once, then returns to the ambient state. */
    public void playOnce(CompanionGesture gesture) {
        playOnce(gesture, gesture.defaultDurationSeconds(), null);
    }

    /** Plays a one-shot gesture with a custom duration and optional completion callback. */
    public void playOnce(CompanionGesture gesture, double durationSeconds, Runnable onFinished) {
        Objects.requireNonNull(gesture, "gesture");
        if (gesture.isSurfaceGesture()) {
            openSurface(gesture);
            return;
        }
        this.oneShotGesture = gesture;
        this.oneShotPhase = 0.0;
        this.oneShotDuration = Math.max(0.15, durationSeconds);
        this.onOneShotFinished = onFinished;
        applyCurrentPose();
    }

    /** Begins a held interactive gesture ({@code PRESS} or {@code DRAG}). */
    public void beginHold(CompanionGesture gesture) {
        Objects.requireNonNull(gesture, "gesture");
        this.heldGesture = gesture;
        this.holding = true;
        if (this.heldPhase > HOLD_PEAK_PHASE) {
            this.heldPhase = 1.0 - this.heldPhase;
        }
        applyCurrentPose();
    }

    /** Releases the current held gesture so it settles back smoothly to neutral. */
    public void endHold() {
        this.holding = false;
    }

    /** Unfolds the requested surface ({@code COMMUNICATE}, {@code PRESENT}, {@code MENU}, or {@code SEARCH}). */
    public void openSurface(CompanionGesture surfaceGesture) {
        openSurface(surfaceGesture, -1.0);
    }

    /** Unfolds a surface with an optional auto-retract delay in seconds (useful for {@code COMMUNICATE}). */
    public void openSurface(CompanionGesture surfaceGesture, double autoRetractSeconds) {
        Objects.requireNonNull(surfaceGesture, "surfaceGesture");
        if (!surfaceGesture.isSurfaceGesture()) {
            throw new IllegalArgumentException("Not a surface gesture: " + surfaceGesture);
        }
        this.oneShotGesture = null;
        this.onOneShotFinished = null;
        this.activeSurface = surfaceGesture;
        this.surfaceTarget = 1.0;
        this.briefAutoRetractRemaining = autoRetractSeconds;
        applyCurrentPose();
    }

    /** Smoothly retracts any open surface back into the closed creature. */
    public void retractSurface() {
        if (activeSurface == null) {
            return;
        }
        this.surfaceTarget = 0.0;
        this.briefAutoRetractRemaining = -1.0;
        applyCurrentPose();
    }

    /** Deterministic immediate hook for unit tests and state restoration. */
    public void setImmediate(CompanionGesture gesture, double phase) {
        Objects.requireNonNull(gesture, "gesture");
        double clamped = Math.max(0.0, Math.min(1.0, phase));
        this.oneShotGesture = null;
        this.onOneShotFinished = null;
        this.heldGesture = null;
        this.holding = false;
        this.briefAutoRetractRemaining = -1.0;

        if (gesture.isSurfaceGesture()) {
            if (clamped <= SETTLE_EPSILON) {
                this.activeSurface = null;
                this.surfaceTarget = 0.0;
                this.surfaceProgress.set(0.0);
            } else {
                this.activeSurface = gesture;
                this.surfaceTarget = clamped >= 0.5 ? 1.0 : 0.0;
                this.surfaceProgress.set(clamped);
            }
        } else {
            this.activeSurface = null;
            this.surfaceTarget = 0.0;
            this.surfaceProgress.set(0.0);
            this.ambientGesture = gesture;
            this.ambientPhase = clamped;
        }
        applyCurrentPose();
    }

    /** Advances all active animation state deterministically by {@code dt} seconds. */
    public void step(double dt) {
        if (!Double.isFinite(dt) || dt <= 0.0) {
            return;
        }

        if (activeSurface != null) {
            double current = surfaceProgress.get();
            double delta = surfaceTarget - current;
            if (Math.abs(delta) > SETTLE_EPSILON) {
                double factor = 1.0 - Math.pow(RADIAL_DAMP_BASE, dt * 60.0);
                double next = Math.max(0.0, Math.min(1.0, current + delta * factor));
                if (Math.abs(surfaceTarget - next) <= SETTLE_EPSILON) {
                    next = surfaceTarget;
                }
                surfaceProgress.set(next);
            } else {
                surfaceProgress.set(surfaceTarget);
            }

            if (surfaceTarget <= 0.0 && surfaceProgress.get() <= SETTLE_EPSILON) {
                activeSurface = null;
                surfaceProgress.set(0.0);
                briefAutoRetractRemaining = -1.0;
            } else if (surfaceTarget >= 1.0 && surfaceProgress.get() >= 0.99 && briefAutoRetractRemaining > 0.0) {
                briefAutoRetractRemaining -= dt;
                if (briefAutoRetractRemaining <= 0.0) {
                    retractSurface();
                }
            }
        } else if (heldGesture != null) {
            if (holding) {
                heldPhase = Math.min(HOLD_PEAK_PHASE, heldPhase + dt * 2.4);
            } else {
                heldPhase += dt * 2.6;
                if (heldPhase >= 1.0) {
                    heldGesture = null;
                    heldPhase = 0.0;
                }
            }
        } else if (oneShotGesture != null) {
            oneShotPhase += dt / oneShotDuration;
            if (oneShotPhase >= 1.0) {
                Runnable callback = onOneShotFinished;
                oneShotGesture = null;
                oneShotPhase = 0.0;
                onOneShotFinished = null;
                applyCurrentPose();
                if (callback != null) {
                    callback.run();
                }
                return;
            }
        } else {
            double duration = Math.max(0.5, ambientGesture.defaultDurationSeconds());
            if (ambientGesture.isLooping()) {
                ambientPhase = (ambientPhase + dt / duration) % 1.0;
            } else {
                ambientPhase = Math.min(1.0, ambientPhase + dt / duration);
            }
        }

        applyCurrentPose();
    }

    private void applyCurrentPose() {
        CompanionGesture gestureToRender;
        double phaseToRender;
        if (activeSurface != null) {
            gestureToRender = activeSurface;
            phaseToRender = surfaceProgress.get();
        } else if (heldGesture != null) {
            gestureToRender = heldGesture;
            phaseToRender = heldPhase;
        } else if (oneShotGesture != null) {
            gestureToRender = oneShotGesture;
            phaseToRender = oneShotPhase;
        } else {
            gestureToRender = ambientGesture;
            phaseToRender = ambientPhase;
        }

        CompanionPose pose = CompanionPose.evaluateForQuadrant(
            gestureToRender,
            phaseToRender,
            view.getQuadrant()
        );
        view.setPose(gestureToRender, pose);
        onFrameUpdated.run();
    }
}
