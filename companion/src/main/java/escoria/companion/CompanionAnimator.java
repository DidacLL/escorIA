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
    private static final double GAZE_DAMP_BASE = 0.84;
    private static final double HOLD_PEAK_PHASE = 0.5;
    private static final double SETTLE_EPSILON = 0.001;
    private static final double POINTER_IDLE_HOLD_SECONDS = 3.5;
    private static final double POINTER_IDLE_FADE_SECONDS = 2.0;

    // Varied natural ambient glance offsets (dx, dy, roll) rotated gently into the screen interior.
    private static final double[][] AMBIENT_GLANCES = {
        { 0.19, 0.14, 0.0 },
        { 0.26, -0.05, -0.04 },
        { 0.08, -0.22, -0.05 },
        { -0.15, 0.06, 0.05 },
        { 0.22, 0.18, 0.02 },
        { 0.02, 0.14, 0.0 },
        { 0.24, -0.16, -0.06 },
        { -0.10, -0.14, 0.04 }
    };

    private final CompanionCreatureView view;
    private final Runnable onFrameUpdated;
    private Runnable onBeforeStep = () -> {};
    private final DoubleProperty surfaceProgress = new SimpleDoubleProperty(this, "surfaceProgress", 0.0);

    private CompanionGesture ambientGesture = CompanionGesture.IDLE;
    private double ambientPhase;

    // Live mouse-proximity and natural ambient gaze state
    private boolean pointerSeen;
    private double pointerScreenX;
    private double pointerScreenY;
    private double pointerAnchorX;
    private double pointerAnchorY;
    private double pointerBodyRadius = CompanionMorphology.BASE_RADIUS;
    private double pointerIdleSeconds = POINTER_IDLE_HOLD_SECONDS + POINTER_IDLE_FADE_SECONDS;
    private double pointerSpeed;

    private int ambientGlanceIndex;
    private double ambientGlanceRemaining = 3.2;

    private double liveEx = CompanionPose.NEUTRAL.ex();
    private double liveEy = CompanionPose.NEUTRAL.ey();
    private double livePx = CompanionPose.NEUTRAL.px();
    private double livePy = CompanionPose.NEUTRAL.py();
    private double liveExtraEsize;
    private double liveExtraRoll;
    private double liveExtraBob;
    private double livePointerInterest;
    private double liveGazeBlend = 1.0;
    private double dragRollTarget;
    private double liveDragRoll;
    private double liveDragLift;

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
                onBeforeStep.run();
                step(dt);
            }
        };
        timer.start();
    }

    /** Registers a lightweight hook invoked before each animation frame (e.g. pointer sampling). */
    public void setOnBeforeStep(Runnable onBeforeStep) {
        this.onBeforeStep = Objects.requireNonNull(onBeforeStep, "onBeforeStep");
    }

    /**
     * Feeds the current desktop pointer position (in JavaFX logical screen coordinates) relative to
     * the Companion's anchor center so the creature tracks nearby mouse movement smoothly.
     */
    public void updatePointer(
        double screenX,
        double screenY,
        double anchorX,
        double anchorY,
        double bodyRadius
    ) {
        if (!Double.isFinite(screenX) || !Double.isFinite(screenY)
            || !Double.isFinite(anchorX) || !Double.isFinite(anchorY)
            || !Double.isFinite(bodyRadius) || bodyRadius <= 0.0) {
            return;
        }
        if (pointerSeen) {
            double moved = Math.hypot(screenX - pointerScreenX, screenY - pointerScreenY);
            if (moved >= 1.5) {
                pointerIdleSeconds = 0.0;
                pointerSpeed = Math.min(4000.0, moved * 25.0);
            }
        } else {
            pointerSeen = true;
            pointerIdleSeconds = 0.0;
        }
        pointerScreenX = screenX;
        pointerScreenY = screenY;
        pointerAnchorX = anchorX;
        pointerAnchorY = anchorY;
        pointerBodyRadius = bodyRadius;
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

    /** Feeds horizontal drag delta (logical pixels) so dragging leans smoothly into actual motion. */
    public void updateDragDelta(double deltaX, double deltaY) {
        if (!Double.isFinite(deltaX) || !Double.isFinite(deltaY)) {
            return;
        }
        dragRollTarget = Math.max(-0.18, Math.min(0.18, deltaX * 0.012));
    }

    /** Begins a held interactive gesture ({@code PRESS} or {@code DRAG}). */
    public void beginHold(CompanionGesture gesture) {
        Objects.requireNonNull(gesture, "gesture");
        if (gesture == CompanionGesture.DRAG) {
            this.heldGesture = CompanionGesture.DRAG;
            this.holding = true;
            return;
        }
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
        this.dragRollTarget = 0.0;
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
        } else if (heldGesture == CompanionGesture.DRAG) {
            if (!holding && Math.abs(liveDragRoll) <= 0.002 && Math.abs(liveDragLift) <= 0.002) {
                heldGesture = null;
                heldPhase = 0.0;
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

        updateLiveGaze(dt);
        applyCurrentPose();
    }

    private void updateLiveGaze(double dt) {
        pointerIdleSeconds += dt;
        pointerSpeed *= Math.pow(0.85, dt * 60.0);

        ambientGlanceRemaining -= dt;
        if (ambientGlanceRemaining <= 0.0) {
            ambientGlanceIndex = (ambientGlanceIndex + 1) % AMBIENT_GLANCES.length;
            ambientGlanceRemaining = 2.6 + ((ambientGlanceIndex * 7) % 5) * 0.55;
        }

        UnfoldQuadrant q = view.getQuadrant();
        double[] glance = AMBIENT_GLANCES[ambientGlanceIndex];
        double targetEx = q.dirX() * glance[0];
        double targetEy = q.dirY() * glance[1];
        double targetPx = targetEx * 1.48;
        double targetPy = targetEy * 1.48;
        double targetExtraEsize = 0.0;
        double targetExtraRoll = q.dirX() * glance[2];
        double targetExtraBob = 0.0;
        double pointerInterest = 0.0;

        if (pointerSeen) {
            double dx = pointerScreenX - pointerAnchorX;
            double dy = pointerScreenY - pointerAnchorY;
            double dist = Math.hypot(dx, dy);
            double proximityRadius = Math.max(300.0, pointerBodyRadius * 8.0);
            double prox = CompanionPose.smooth(1.0 - dist / proximityRadius);

            double recency = 1.0;
            if (dist > pointerBodyRadius * 2.2 && pointerIdleSeconds > POINTER_IDLE_HOLD_SECONDS) {
                recency = 1.0 - CompanionPose.smooth(
                    (pointerIdleSeconds - POINTER_IDLE_HOLD_SECONDS) / POINTER_IDLE_FADE_SECONDS
                );
            }

            pointerInterest = prox * recency;
            if (pointerInterest > 0.01) {
                double dirLen = Math.max(dist, 1e-4);
                double ux = dx / dirLen;
                double uy = dy / dirLen;
                double radial = Math.min(1.0, dist / (pointerBodyRadius * 1.15));

                double pEx = ux * 0.27 * radial;
                double pEy = uy * 0.25 * radial;
                double pPx = ux * 0.41 * radial;
                double pPy = uy * 0.38 * radial;

                double closeFactor = CompanionPose.smooth(1.0 - dist / (pointerBodyRadius * 4.5));
                double speedBoost = Math.min(0.08, pointerSpeed / 3000.0) * prox;
                double pExtraEsize = 0.16 * closeFactor + speedBoost;
                double pExtraRoll = ux * 0.12 * closeFactor;
                double pExtraBob = -0.036 * closeFactor;

                targetEx = CompanionPose.mix(targetEx, pEx, pointerInterest);
                targetEy = CompanionPose.mix(targetEy, pEy, pointerInterest);
                targetPx = CompanionPose.mix(targetPx, pPx, pointerInterest);
                targetPy = CompanionPose.mix(targetPy, pPy, pointerInterest);
                targetExtraEsize = pExtraEsize * pointerInterest;
                targetExtraRoll = CompanionPose.mix(targetExtraRoll, pExtraRoll, pointerInterest);
                targetExtraBob = pExtraBob * pointerInterest;
            }
        }

        double damp = 1.0 - Math.pow(GAZE_DAMP_BASE, dt * 60.0);
        liveEx += (targetEx - liveEx) * damp;
        liveEy += (targetEy - liveEy) * damp;
        livePx += (targetPx - livePx) * damp;
        livePy += (targetPy - livePy) * damp;
        liveExtraEsize += (targetExtraEsize - liveExtraEsize) * damp;
        liveExtraRoll += (targetExtraRoll - liveExtraRoll) * damp;
        liveExtraBob += (targetExtraBob - liveExtraBob) * damp;
        livePointerInterest += (pointerInterest - livePointerInterest) * damp;

        // Smooth drag lift & velocity-proportional roll (no sudden pose jump on drag start/end).
        boolean draggingNow = heldGesture == CompanionGesture.DRAG && holding;
        double targetLift = draggingNow ? -0.055 : 0.0;
        liveDragLift += (targetLift - liveDragLift) * damp;
        liveDragRoll += (dragRollTarget - liveDragRoll) * damp;
        dragRollTarget *= Math.pow(0.82, dt * 60.0);

        double targetGazeBlend = gazeWeightFor(currentLogicalGesture());
        liveGazeBlend += (targetGazeBlend - liveGazeBlend) * damp;
    }

    private CompanionGesture currentLogicalGesture() {
        if (activeSurface != null) {
            return activeSurface;
        }
        if (heldGesture != null) {
            return heldGesture;
        }
        if (oneShotGesture != null) {
            return oneShotGesture;
        }
        return ambientGesture;
    }

    private void applyCurrentPose() {
        CompanionGesture gestureToRender;
        double phaseToRender;
        if (activeSurface != null) {
            gestureToRender = activeSurface;
            phaseToRender = surfaceProgress.get();
        } else if (heldGesture == CompanionGesture.DRAG) {
            // Keep living ambient base during drag and layer smooth lift/roll + live gaze on top.
            gestureToRender = ambientGesture;
            phaseToRender = ambientPhase;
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

        double blend = activeSurface != null
            ? gazeWeightFor(gestureToRender)
            : liveGazeBlend;
        if (blend > 0.005 || Math.abs(liveDragRoll) > 0.001 || Math.abs(liveDragLift) > 0.001) {
            pose = pose.blendGaze(
                liveEx,
                liveEy,
                livePx,
                livePy,
                liveExtraEsize,
                liveExtraRoll + liveDragRoll,
                liveExtraBob + liveDragLift,
                Math.max(0.0, blend)
            );
        }

        view.setPose(gestureToRender, pose);
        onFrameUpdated.run();
    }

    private double gazeWeightFor(CompanionGesture gesture) {
        return switch (gesture) {
            case IDLE, CORNER, HOVER, CLICK, DOUBLE_CLICK, DRAG -> 1.0;
            case ACTIVITY, WAIT, LISTENING -> livePointerInterest * 0.45;
            case MENU, SEARCH, PRESENT, COMMUNICATE -> livePointerInterest * 0.28;
            default -> 0.0;
        };
    }
}
