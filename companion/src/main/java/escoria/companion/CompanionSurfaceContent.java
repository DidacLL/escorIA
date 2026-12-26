package escoria.companion;

import escoria.companion.CompanionMorphology.PupilShape;
import escoria.protocol.Notification;
import java.net.URL;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Slider;
import javafx.scene.control.TextField;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

/**
 * Compact constructivist JavaFX surface hosted inside {@link CompanionCreatureView} when unfolded.
 * <p>
 * Presents Core connection status, pending {@link Notification} rows with incremental UUID diffing
 * (preserving active reply drafts across polls), and persisted Companion visual/window preferences.
 */
public final class CompanionSurfaceContent extends VBox {
    private final Label titleLabel = new Label("escorIA");
    private final Label statusLabel = new Label("Connecting to Core…");
    private final Button retractButton = new Button("Retract");

    private final Label messagesHeaderLabel = new Label("Messages");
    private final Label emptyMessagesLabel = new Label("No pending messages");
    private final VBox noticesBox = new VBox(5);
    private final ScrollPane messagesScroll = new ScrollPane();

    private final CheckBox alwaysOnTopCheckBox = new CheckBox("Always on top");
    private final Label opacityLabel = new Label("Opacity");
    private final Slider opacitySlider = new Slider(
        CompanionSettings.MIN_OPACITY,
        CompanionSettings.MAX_OPACITY,
        CompanionSettings.DEFAULT_OPACITY
    );

    private final Label surfaceSettingLabel = new Label("Surface");
    private final ComboBox<SurfaceMode> surfaceModeBox = new ComboBox<>();
    private final Label paletteSettingLabel = new Label("Palette");
    private final ComboBox<CompanionPalette> paletteBox = new ComboBox<>();
    private final Label pupilSettingLabel = new Label("Pupil");
    private final ComboBox<PupilShape> pupilShapeBox = new ComboBox<>();
    private final Label expressionSettingLabel = new Label("Expression");
    private final ComboBox<CompanionExpression> expressionBox = new ComboBox<>();

    private final Map<UUID, VBox> noticeRows = new HashMap<>();
    private final Map<UUID, Button> noticeButtons = new HashMap<>();
    private final Map<UUID, Label> noticeMessageLabels = new HashMap<>();

    private CompanionPalette currentPalette = CompanionPalette.MINERAL;
    private boolean syncing;

    private Runnable onRetract = () -> {};
    private Consumer<Boolean> onAlwaysOnTopChanged = selected -> {};
    private DoubleConsumer onOpacityPreview = value -> {};
    private DoubleConsumer onOpacityCommit = value -> {};
    private Consumer<SurfaceMode> onSurfaceModeSelected = mode -> {};
    private Consumer<CompanionPalette> onPaletteSelected = palette -> {};
    private Consumer<PupilShape> onPupilShapeSelected = shape -> {};
    private Consumer<CompanionExpression> onExpressionSelected = expr -> {};

    public CompanionSurfaceContent() {
        getStyleClass().add("companion-surface");
        URL css = CompanionSurfaceContent.class.getResource("companion.css");
        if (css != null) {
            getStylesheets().add(css.toExternalForm());
        }

        setSpacing(4);
        setPadding(new Insets(2));
        setFillWidth(true);

        var header = buildHeader();
        var topRule = buildRule();
        var messagesArea = buildMessagesArea();
        var bottomRule = buildRule();
        var settingsArea = buildSettingsArea();

        getChildren().addAll(header, topRule, messagesArea, bottomRule, settingsArea);
        applyPalette(CompanionPalette.MINERAL);
        updateEmptyState();
    }

    private HBox buildHeader() {
        titleLabel.getStyleClass().add("companion-title");
        statusLabel.getStyleClass().add("companion-status");
        statusLabel.setMinWidth(0);
        statusLabel.setMaxWidth(Double.MAX_VALUE);

        retractButton.getStyleClass().add("companion-button");
        retractButton.setMinWidth(Region.USE_PREF_SIZE);
        retractButton.setOnAction(event -> onRetract.run());

        var spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        var header = new HBox(8, titleLabel, statusLabel, spacer, retractButton);
        header.setAlignment(Pos.CENTER_LEFT);
        return header;
    }

    private VBox buildMessagesArea() {
        messagesHeaderLabel.getStyleClass().add("companion-section-label");
        emptyMessagesLabel.getStyleClass().add("companion-empty-label");

        noticesBox.getStyleClass().add("companion-notices");
        noticesBox.setFillWidth(true);

        var scrollContent = new VBox(4, emptyMessagesLabel, noticesBox);
        scrollContent.setFillWidth(true);

        messagesScroll.getStyleClass().add("companion-scroll");
        messagesScroll.setContent(scrollContent);
        messagesScroll.setFitToWidth(true);
        messagesScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        messagesScroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        messagesScroll.setMinHeight(56);
        VBox.setVgrow(messagesScroll, Priority.ALWAYS);

        var box = new VBox(3, messagesHeaderLabel, messagesScroll);
        box.setFillWidth(true);
        VBox.setVgrow(box, Priority.ALWAYS);
        return box;
    }

    private VBox buildSettingsArea() {
        alwaysOnTopCheckBox.getStyleClass().add("companion-checkbox");
        alwaysOnTopCheckBox.setSelected(CompanionSettings.DEFAULT_ALWAYS_ON_TOP);
        alwaysOnTopCheckBox.setMinWidth(Region.USE_PREF_SIZE);
        alwaysOnTopCheckBox.selectedProperty().addListener((obs, oldVal, newVal) -> {
            if (!syncing) {
                onAlwaysOnTopChanged.accept(Boolean.TRUE.equals(newVal));
            }
        });

        opacityLabel.getStyleClass().add("companion-setting-label");
        opacityLabel.setMinWidth(Region.USE_PREF_SIZE);

        opacitySlider.getStyleClass().add("companion-slider");
        opacitySlider.setMinWidth(60);
        HBox.setHgrow(opacitySlider, Priority.ALWAYS);
        opacitySlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            if (syncing) {
                return;
            }
            double value = newVal.doubleValue();
            onOpacityPreview.accept(value);
            if (!opacitySlider.isValueChanging()) {
                onOpacityCommit.accept(value);
            }
        });
        opacitySlider.valueChangingProperty().addListener((obs, wasChanging, isChanging) -> {
            if (!syncing && !isChanging) {
                onOpacityCommit.accept(opacitySlider.getValue());
            }
        });

        var windowRow = new HBox(8, alwaysOnTopCheckBox, opacityLabel, opacitySlider);
        windowRow.setAlignment(Pos.CENTER_LEFT);

        configureComboBox(
            surfaceModeBox,
            SurfaceMode.values(),
            CompanionSettings.DEFAULT_SURFACE_MODE,
            SurfaceMode::displayName,
            selected -> {
                if (!syncing && selected != null) {
                    onSurfaceModeSelected.accept(selected);
                }
            }
        );
        configureComboBox(
            paletteBox,
            CompanionPalette.values(),
            CompanionPalette.MINERAL,
            CompanionSurfaceContent::formatEnumName,
            selected -> {
                if (!syncing && selected != null) {
                    onPaletteSelected.accept(selected);
                }
            }
        );
        configureComboBox(
            pupilShapeBox,
            PupilShape.values(),
            PupilShape.CIRCLE,
            PupilShape::displayName,
            selected -> {
                if (!syncing && selected != null) {
                    onPupilShapeSelected.accept(selected);
                }
            }
        );
        configureComboBox(
            expressionBox,
            CompanionExpression.values(),
            CompanionExpression.NEUTRAL,
            CompanionSurfaceContent::formatEnumName,
            selected -> {
                if (!syncing && selected != null) {
                    onExpressionSelected.accept(selected);
                }
            }
        );

        var grid = new GridPane();
        grid.setHgap(8);
        grid.setVgap(4);
        var col1 = new ColumnConstraints();
        col1.setPercentWidth(50);
        var col2 = new ColumnConstraints();
        col2.setPercentWidth(50);
        grid.getColumnConstraints().addAll(col1, col2);

        grid.add(labeledCombo(surfaceSettingLabel, surfaceModeBox), 0, 0);
        grid.add(labeledCombo(paletteSettingLabel, paletteBox), 1, 0);
        grid.add(labeledCombo(pupilSettingLabel, pupilShapeBox), 0, 1);
        grid.add(labeledCombo(expressionSettingLabel, expressionBox), 1, 1);

        var container = new VBox(5, windowRow, grid);
        container.setFillWidth(true);
        return container;
    }

    private HBox labeledCombo(Label label, ComboBox<?> combo) {
        label.getStyleClass().add("companion-setting-label");
        label.setMinWidth(Region.USE_PREF_SIZE);
        combo.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(combo, Priority.ALWAYS);
        var row = new HBox(4, label, combo);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    private static <T extends Enum<T>> void configureComboBox(
        ComboBox<T> combo,
        T[] values,
        T initialValue,
        java.util.function.Function<T, String> formatter,
        Consumer<T> onSelected
    ) {
        combo.getStyleClass().add("companion-combo");
        combo.getItems().setAll(values);
        combo.setValue(initialValue);
        combo.setConverter(new StringConverter<>() {
            @Override
            public String toString(T object) {
                return object == null ? "" : formatter.apply(object);
            }

            @Override
            public T fromString(String string) {
                return null;
            }
        });
        combo.valueProperty().addListener((obs, oldVal, newVal) -> onSelected.accept(newVal));
    }

    private static Region buildRule() {
        var rule = new Region();
        rule.getStyleClass().add("companion-rule");
        rule.setMaxWidth(Double.MAX_VALUE);
        return rule;
    }

    /**
     * Updates the displayed notification rows incrementally by {@link UUID}, preserving any active
     * reply {@link TextField} drafts for notifications still pending.
     */
    public void updateNotifications(
        List<Notification> pending,
        BiConsumer<Notification, String> onRespond
    ) {
        Objects.requireNonNull(pending, "pending");
        Objects.requireNonNull(onRespond, "onRespond");

        var activeIds = new HashSet<UUID>();
        for (var notification : pending) {
            UUID id = notification.id();
            activeIds.add(id);
            if (noticeRows.containsKey(id)) {
                continue;
            }

            var message = new Label(notification.message());
            message.getStyleClass().add("companion-notice-message");
            message.setWrapText(true);
            message.setTextFill(currentPalette.textColor());

            var row = new VBox(4, message);
            row.getStyleClass().add("companion-notice-row");
            row.setFillWidth(true);

            TextField answerField = null;
            if (notification.expectsReply()) {
                answerField = new TextField();
                answerField.getStyleClass().add("companion-reply-field");
                answerField.setPromptText("Your reply");
                row.getChildren().add(answerField);
            }

            var actionButton = new Button(notification.expectsReply() ? "Send" : "Dismiss");
            actionButton.getStyleClass().add(
                notification.expectsReply() ? "companion-button-accent" : "companion-button"
            );

            TextField replyInput = answerField;
            actionButton.setOnAction(event -> {
                actionButton.setDisable(true);
                String reply = notification.expectsReply() ? replyInput.getText() : null;
                onRespond.accept(notification, reply);
            });
            if (replyInput != null) {
                replyInput.setOnAction(event -> {
                    if (!actionButton.isDisabled()) {
                        actionButton.fire();
                    }
                });
            }

            row.getChildren().add(actionButton);
            noticeRows.put(id, row);
            noticeButtons.put(id, actionButton);
            noticeMessageLabels.put(id, message);
            noticesBox.getChildren().add(row);
        }

        noticeRows.entrySet().removeIf(entry -> {
            if (activeIds.contains(entry.getKey())) {
                return false;
            }
            noticesBox.getChildren().remove(entry.getValue());
            noticeButtons.remove(entry.getKey());
            noticeMessageLabels.remove(entry.getKey());
            return true;
        });

        updateEmptyState();
    }

    /** Re-enables the action button for a notification row after an asynchronous reply failure. */
    public void markResponseFailed(UUID notificationId) {
        if (notificationId == null) {
            return;
        }
        Button button = noticeButtons.get(notificationId);
        if (button != null) {
            button.setDisable(false);
        }
    }

    /** Applies palette tokens so text and controls remain crisp on any surface fill. */
    public void applyPalette(CompanionPalette palette) {
        Objects.requireNonNull(palette, "palette");
        this.currentPalette = palette;

        setStyle(String.format(
            Locale.ROOT,
            "-companion-surface: %s; -companion-border: %s; -companion-accent: %s; -companion-ink: %s;",
            palette.surfaceFillHex(),
            palette.surfaceBorderHex(),
            palette.accentHex(),
            palette.textHex()
        ));

        var ink = palette.textColor();
        titleLabel.setTextFill(ink);
        statusLabel.setTextFill(ink);
        messagesHeaderLabel.setTextFill(ink);
        emptyMessagesLabel.setTextFill(ink);
        alwaysOnTopCheckBox.setTextFill(ink);
        opacityLabel.setTextFill(ink);
        surfaceSettingLabel.setTextFill(ink);
        paletteSettingLabel.setTextFill(ink);
        pupilSettingLabel.setTextFill(ink);
        expressionSettingLabel.setTextFill(ink);
        for (Label messageLabel : noticeMessageLabels.values()) {
            messageLabel.setTextFill(ink);
        }
    }

    /** Synchronizes control values from persisted settings and active expression without firing callbacks. */
    public void syncFrom(CompanionSettings settings, CompanionExpression expression) {
        Objects.requireNonNull(settings, "settings");
        Objects.requireNonNull(expression, "expression");
        syncing = true;
        try {
            alwaysOnTopCheckBox.setSelected(settings.alwaysOnTop());
            opacitySlider.setValue(settings.opacity());
            surfaceModeBox.setValue(settings.surfaceMode());
            paletteBox.setValue(settings.palette());
            pupilShapeBox.setValue(settings.pupilShape());
            expressionBox.setValue(expression);
        } finally {
            syncing = false;
        }
    }

    public void setStatusText(String text) {
        statusLabel.setText(text == null ? "" : text);
    }

    public Label statusLabel() {
        return statusLabel;
    }

    public VBox noticesBox() {
        return noticesBox;
    }

    public int messageCount() {
        return noticeRows.size();
    }

    public Button retractButton() {
        return retractButton;
    }

    public CheckBox alwaysOnTopCheckBox() {
        return alwaysOnTopCheckBox;
    }

    public Slider opacitySlider() {
        return opacitySlider;
    }

    public ComboBox<SurfaceMode> surfaceModeBox() {
        return surfaceModeBox;
    }

    public ComboBox<CompanionPalette> paletteBox() {
        return paletteBox;
    }

    public ComboBox<PupilShape> pupilShapeBox() {
        return pupilShapeBox;
    }

    public ComboBox<CompanionExpression> expressionBox() {
        return expressionBox;
    }

    public void setOnRetract(Runnable onRetract) {
        this.onRetract = Objects.requireNonNull(onRetract, "onRetract");
    }

    public void setOnAlwaysOnTopChanged(Consumer<Boolean> onAlwaysOnTopChanged) {
        this.onAlwaysOnTopChanged = Objects.requireNonNull(onAlwaysOnTopChanged, "onAlwaysOnTopChanged");
    }

    public void setOnOpacityPreview(DoubleConsumer onOpacityPreview) {
        this.onOpacityPreview = Objects.requireNonNull(onOpacityPreview, "onOpacityPreview");
    }

    public void setOnOpacityCommit(DoubleConsumer onOpacityCommit) {
        this.onOpacityCommit = Objects.requireNonNull(onOpacityCommit, "onOpacityCommit");
    }

    public void setOnSurfaceModeSelected(Consumer<SurfaceMode> onSurfaceModeSelected) {
        this.onSurfaceModeSelected = Objects.requireNonNull(onSurfaceModeSelected, "onSurfaceModeSelected");
    }

    public void setOnPaletteSelected(Consumer<CompanionPalette> onPaletteSelected) {
        this.onPaletteSelected = Objects.requireNonNull(onPaletteSelected, "onPaletteSelected");
    }

    public void setOnPupilShapeSelected(Consumer<PupilShape> onPupilShapeSelected) {
        this.onPupilShapeSelected = Objects.requireNonNull(onPupilShapeSelected, "onPupilShapeSelected");
    }

    public void setOnExpressionSelected(Consumer<CompanionExpression> onExpressionSelected) {
        this.onExpressionSelected = Objects.requireNonNull(onExpressionSelected, "onExpressionSelected");
    }

    private void updateEmptyState() {
        boolean empty = noticeRows.isEmpty();
        emptyMessagesLabel.setVisible(empty);
        emptyMessagesLabel.setManaged(empty);
    }

    private static String formatEnumName(Enum<?> value) {
        String lower = value.name().toLowerCase(Locale.ROOT);
        return Character.toUpperCase(lower.charAt(0)) + lower.substring(1);
    }
}
