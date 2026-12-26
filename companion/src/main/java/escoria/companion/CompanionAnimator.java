package escoria.companion;

import escoria.companion.CompanionExpression.ApertureShape;
import escoria.companion.CompanionExpression.ExpressionFrame;
import java.util.Objects;
import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.ReadOnlyDoubleProperty;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.util.Duration;

/**
 * Reversible JavaFX transition driver for the Companion's radial unfolding
 * ({@code 0.0} retracted <-> {@code 1.0} unfolded) and smooth {@link CompanionExpression}
 * interpolation without continuous idle loops.
 */
public final class CompanionAnimator {
    public static final Duration DEFAULT_UNFOLD_DURATION = Duration.millis(420);
    public static final Duration DEFAULT_EXPRESSION_DURATION = Duration.millis(220);

    private final Duration unfoldDuration;
    private final Duration expressionDuration;

    private final DoubleProperty progress = new SimpleDoubleProperty(this, "progress", 0.0);
    private final DoubleProperty expressionFraction = new SimpleDoubleProperty(this, "expressionFraction", 1.0);
    private final ObjectProperty<ExpressionFrame> expressionFrame = new SimpleObjectProperty<>(
        this,
        "expressionFrame",
        CompanionExpression.interpolate(CompanionExpression.NEUTRAL, CompanionExpression.NEUTRAL, 1.0)
    );

    private boolean targetUnfolded = false;
    private Timeline unfoldTimeline;

    private CompanionExpression targetExpression = CompanionExpression.NEUTRAL;
    private ExpressionFrame expressionFromFrame;
    private ExpressionFrame expressionToFrame;
    private Timeline expressionTimeline;

    public CompanionAnimator() {
        this(DEFAULT_UNFOLD_DURATION, DEFAULT_EXPRESSION_DURATION);
    }

    public CompanionAnimator(CompanionCreatureView view) {
        this();
        Objects.requireNonNull(view, "view").bind(this);
    }

    public CompanionAnimator(Duration unfoldDuration, Duration expressionDuration) {
        this.unfoldDuration = requirePositiveDuration(unfoldDuration, "unfoldDuration");
        this.expressionDuration = requirePositiveDuration(expressionDuration, "expressionDuration");
        this.expressionFromFrame = this.expressionFrame.get();
        this.expressionToFrame = this.expressionFrame.get();

        this.expressionFraction.addListener((obs, oldVal, newVal) -> {
            double frac = UnfoldGeometry.clamp01(newVal.doubleValue());
            expressionFrame.set(interpolateFrames(expressionFromFrame, expressionToFrame, frac));
        });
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

    public ReadOnlyObjectProperty<ExpressionFrame> expressionFrameProperty() {
        return expressionFrame;
    }

    public ExpressionFrame getExpressionFrame() {
        return expressionFrame.get();
    }

    public CompanionExpression targetExpression() {
        return targetExpression;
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

    /** Smoothly transitions to {@code expression} over the expression transition duration. */
    public void setExpression(CompanionExpression expression) {
        Objects.requireNonNull(expression, "expression");
        if (this.targetExpression == expression) {
            return;
        }
        stopExpressionTimeline();
        this.targetExpression = expression;
        this.expressionFromFrame = expressionFrame.get();
        this.expressionToFrame = CompanionExpression.interpolate(expression, expression, 1.0);
        this.expressionFraction.set(0.0);

        var timeline = new Timeline(
            new KeyFrame(Duration.ZERO, new KeyValue(expressionFraction, 0.0, Interpolator.EASE_BOTH)),
            new KeyFrame(expressionDuration, new KeyValue(expressionFraction, 1.0, Interpolator.EASE_BOTH))
        );
        timeline.setCycleCount(1);
        timeline.setOnFinished(event -> {
            if (expressionTimeline == timeline) {
                expressionTimeline = null;
            }
        });
        expressionTimeline = timeline;
        timeline.play();
    }

    /** Deterministic immediate expression hook for tests and initialization. */
    public void setExpressionImmediate(CompanionExpression expression) {
        Objects.requireNonNull(expression, "expression");
        stopExpressionTimeline();
        this.targetExpression = expression;
        ExpressionFrame frame = CompanionExpression.interpolate(expression, expression, 1.0);
        this.expressionFromFrame = frame;
        this.expressionToFrame = frame;
        this.expressionFraction.set(1.0);
        this.expressionFrame.set(frame);
    }

    /** Stops any active transition timelines cleanly. */
    public void stop() {
        stopUnfoldTimeline();
        stopExpressionTimeline();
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

    private void stopExpressionTimeline() {
        if (expressionTimeline != null) {
            expressionTimeline.stop();
            expressionTimeline = null;
        }
    }

    private static ExpressionFrame interpolateFrames(ExpressionFrame from, ExpressionFrame to, double t) {
        double c = UnfoldGeometry.clamp01(t);
        return new ExpressionFrame(
            ApertureShape.interpolate(from.aperture(), to.aperture(), c),
            lerp(from.pupilOffsetXRatio(), to.pupilOffsetXRatio(), c),
            lerp(from.pupilOffsetYRatio(), to.pupilOffsetYRatio(), c),
            lerp(from.pupilScale(), to.pupilScale(), c)
        );
    }

    private static double lerp(double a, double b, double t) {
        return a + (b - a) * t;
    }

    private static Duration requirePositiveDuration(Duration duration, String name) {
        Objects.requireNonNull(duration, name);
        if (duration.lessThanOrEqualTo(Duration.ZERO) || duration.isIndefinite() || duration.isUnknown()) {
            throw new IllegalArgumentException(name + " must be finite and > 0, got " + duration);
        }
        return duration;
    }
}
