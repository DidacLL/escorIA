package escoria.companion;

import java.util.Objects;
import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.ReadOnlyDoubleProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.util.Duration;

/**
 * Reversible JavaFX transition driver for the Companion's radial unfolding
 * ({@code 0.0} retracted <-> {@code 1.0} unfolded) without continuous idle loops.
 */
public final class CompanionAnimator {
    public static final Duration DEFAULT_UNFOLD_DURATION = Duration.millis(420);

    private final Duration unfoldDuration;
    private final DoubleProperty progress = new SimpleDoubleProperty(this, "progress", 0.0);

    private boolean targetUnfolded = false;
    private Timeline unfoldTimeline;

    public CompanionAnimator() {
        this(DEFAULT_UNFOLD_DURATION);
    }

    public CompanionAnimator(CompanionCreatureView view) {
        this();
        Objects.requireNonNull(view, "view").bind(this);
    }

    public CompanionAnimator(Duration unfoldDuration) {
        this.unfoldDuration = requirePositiveDuration(unfoldDuration, "unfoldDuration");
    }

    public ReadOnlyDoubleProperty progressProperty() {
        return progress;
    }

    public double getProgress() {
        return progress.get();
    }

    public boolean isUnfolded() {
        return progress.get() >= 1.0 - 1e-6;
    }

    public boolean isRetracted() {
        return progress.get() <= 1e-6;
    }

    public boolean isTargetUnfolded() {
        return targetUnfolded;
    }

    /** Smoothly unfolds to {@code 1.0} from the current intermediate progress. */
    public void unfold() {
        animateProgress(true);
    }

    /** Smoothly retracts to {@code 0.0} from the current intermediate progress. */
    public void retract() {
        animateProgress(false);
    }

    /** Reverses the current unfolding target smoothly from whatever progress is active. */
    public void toggle() {
        if (targetUnfolded) {
            retract();
        } else {
            unfold();
        }
    }

    /** Deterministic immediate hook for tests and state restoration. */
    public void setProgressImmediate(double progress) {
        stopUnfoldTimeline();
        double clamped = UnfoldGeometry.clamp01(progress);
        this.targetUnfolded = clamped >= 0.5;
        this.progress.set(clamped);
    }

    /** Stops any active transition timeline cleanly. */
    public void stop() {
        stopUnfoldTimeline();
    }

    private void animateProgress(boolean unfold) {
        this.targetUnfolded = unfold;
        double target = unfold ? 1.0 : 0.0;
        double current = UnfoldGeometry.clamp01(progress.get());
        stopUnfoldTimeline();

        double delta = Math.abs(target - current);
        if (delta <= 1e-6) {
            progress.set(target);
            return;
        }
        double remainingMs = Math.max(1.0, unfoldDuration.toMillis() * delta);
        var timeline = new Timeline(
            new KeyFrame(Duration.ZERO, new KeyValue(progress, current, Interpolator.LINEAR)),
            new KeyFrame(Duration.millis(remainingMs), new KeyValue(progress, target, Interpolator.LINEAR))
        );
        timeline.setCycleCount(1);
        timeline.setOnFinished(event -> {
            if (unfoldTimeline == timeline) {
                unfoldTimeline = null;
            }
        });
        unfoldTimeline = timeline;
        timeline.play();
    }

    private void stopUnfoldTimeline() {
        if (unfoldTimeline != null) {
            unfoldTimeline.stop();
            unfoldTimeline = null;
        }
    }

    private static Duration requirePositiveDuration(Duration duration, String name) {
        Objects.requireNonNull(duration, name);
        if (duration.lessThanOrEqualTo(Duration.ZERO) || duration.isIndefinite() || duration.isUnknown()) {
            throw new IllegalArgumentException(name + " must be finite and > 0, got " + duration);
        }
        return duration;
    }
}
