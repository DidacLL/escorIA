package escoria.companion;

import escoria.protocol.Notification;
import escoria.protocol.OperationDTO;
import escoria.protocol.TriggerDTO;
import java.net.URL;
import java.util.ArrayList;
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
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ColorPicker;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Slider;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;

/**
 * Compact constructivist JavaFX content host rendered inside the Companion's radially unfolded
 * surface. Switches cleanly between {@link Mode#MENU}, {@link Mode#SEARCH}, {@link Mode#PRESENT},
 * {@link Mode#FORM}, and {@link Mode#APPEARANCE}.
 */
public final class CompanionSurfaceContent extends VBox {

    /** Active surface view mode hosted inside the Companion's unfolded polygon. */
    public enum Mode {
        MENU,
        SEARCH,
        PRESENT,
        FORM,
        APPEARANCE
    }

    private HBox headerRow;
    private final Label kickerLabel = new Label("ESCORIA");
    private final Label statusLabel = new Label("Connecting…");
    private final Button retractButton = new Button("×");
    private final VBox bodyHost = new VBox(4);

    // Unified MENU + SEARCH view (search/prompt box right at the top of the compact menu)
    private final VBox menuPane = new VBox(4);
    private final TextField searchField = new TextField();
    private final VBox menuActionsBox = new VBox(3);
    private final Button menuMessagesButton = new Button("Messages");
    private final Button menuAppearanceButton = new Button("Appearance");
    private final Button menuDashboardButton = new Button("Open Dashboard");
    private final Button menuCloseButton = new Button("Close Companion");
    private final VBox menuContextBox = new VBox(3);
    private final VBox searchResultsBox = new VBox(3);
    private final ScrollPane menuScroll = new ScrollPane();
    private List<CompanionSearchIndex.Entry> currentSearchResults = List.of();

    // PRESENT view (notifications + latest result)
    private final VBox presentPane = new VBox(5);
    private final VBox resultCard = new VBox(3);
    private final Label resultTitleLabel = new Label();
    private final Label resultBodyLabel = new Label();
    private final Label emptyMessagesLabel = new Label("No pending messages");
    private final VBox noticesBox = new VBox(5);
    private final ScrollPane presentScroll = new ScrollPane();
    private final Map<UUID, VBox> noticeRows = new HashMap<>();
    private final Map<UUID, Button> noticeButtons = new HashMap<>();
    private final Map<UUID, Label> noticeLabels = new HashMap<>();

    // FORM view (compact inline single-value input for simple Operations invoked from Search)
    private final VBox formPane = new VBox(6);
    private final Label formHeadingLabel = new Label();
    private final Label formFieldLabel = new Label();
    private final TextField formInputField = new TextField();
    private final Button formApplyButton = new Button("Run");
    private final Button formCancelButton = new Button("Cancel");
    private OperationDTO activeFormOperation;

    // APPEARANCE view
    private final VBox appearancePane = new VBox(5);
    private final ScrollPane appearanceScroll = new ScrollPane();
    private final ComboBox<CompanionShape> bodyShapeBox = new ComboBox<>();
    private final ComboBox<CompanionShape> eyeShapeBox = new ComboBox<>();
    private final ComboBox<CompanionShape> pupilShapeBox = new ComboBox<>();
    private final ColorPicker bodyColorPicker = new ColorPicker();
    private final ColorPicker eyeColorPicker = new ColorPicker();
    private final ColorPicker pupilColorPicker = new ColorPicker();
    private final Slider bodyScaleSlider = new Slider(
        CompanionMorphology.MIN_BODY_SCALE, CompanionMorphology.MAX_BODY_SCALE, CompanionMorphology.DEFAULT_BODY_SCALE
    );
    private final Slider eyeScaleSlider = new Slider(
        CompanionMorphology.MIN_EYE_SCALE, CompanionMorphology.MAX_EYE_SCALE, CompanionMorphology.DEFAULT_EYE_SCALE
    );
    private final Slider pupilScaleSlider = new Slider(
        CompanionMorphology.MIN_PUPIL_SCALE, CompanionMorphology.MAX_PUPIL_SCALE, CompanionMorphology.DEFAULT_PUPIL_SCALE
    );
    private final Slider shadowXSlider = new Slider(
        CompanionMorphology.MIN_SHADOW_OFFSET, CompanionMorphology.MAX_SHADOW_OFFSET, CompanionMorphology.DEFAULT_SHADOW_OFFSET_X
    );
    private final Slider shadowYSlider = new Slider(
        CompanionMorphology.MIN_SHADOW_OFFSET, CompanionMorphology.MAX_SHADOW_OFFSET, CompanionMorphology.DEFAULT_SHADOW_OFFSET_Y
    );
    private final CheckBox autoShadowCheck = new CheckBox("Auto shadow tones");
    private final ColorPicker shadowDarkPicker = new ColorPicker();
    private final ColorPicker shadowLightPicker = new ColorPicker();
    private final CheckBox alwaysOnTopCheck = new CheckBox("Always on top");
    private final Slider opacitySlider = new Slider(
        CompanionSettings.MIN_OPACITY, CompanionSettings.MAX_OPACITY, CompanionSettings.DEFAULT_OPACITY
    );
    private final Button resetMorphButton = new Button("Reset defaults");

    private Mode mode = Mode.PRESENT;
    private CompanionMorphology currentMorphology = CompanionMorphology.DEFAULT;
    private boolean syncing;

    // Callbacks
    private Runnable onRetract = () -> {};
    private Runnable onOpenSearch = () -> {};
    private Runnable onOpenMessages = () -> {};
    private Runnable onOpenAppearance = () -> {};
    private Runnable onOpenDashboard = () -> {};
    private Runnable onCloseCompanion = () -> {};
    private Runnable onDetachWindow = () -> {};
    private Consumer<String> onSearchQueryChanged = query -> {};
    private Consumer<CompanionSearchIndex.Entry> onSearchEntryActivated = entry -> {};
    private Consumer<String> onPromptSubmitted = text -> {};
    private BiConsumer<OperationDTO, String> onFormSubmitted = (op, val) -> {};
    private Consumer<CompanionMorphology> onMorphologyChanged = m -> {};
    private Consumer<Boolean> onAlwaysOnTopChanged = v -> {};
    private DoubleConsumer onOpacityPreview = v -> {};
    private DoubleConsumer onOpacityCommit = v -> {};

    public CompanionSurfaceContent() {
        getStyleClass().add("companion-surface");
        URL css = CompanionSurfaceContent.class.getResource("companion.css");
        if (css != null) {
            getStylesheets().add(css.toExternalForm());
        }

        setSpacing(4);
        setPadding(Insets.EMPTY);
        setFillWidth(true);

        headerRow = buildHeader();
        Region rule = buildRule();
        bodyHost.setFillWidth(true);
        VBox.setVgrow(bodyHost, Priority.ALWAYS);

        buildMenuPane();
        buildPresentPane();
        buildFormPane();
        buildAppearancePane();

        getChildren().addAll(headerRow, rule, bodyHost);
        setMode(Mode.PRESENT);
        applyMorphologyTheme(CompanionMorphology.DEFAULT);
    }

    /** Adjusts header horizontal clearance so only the top row sidesteps the creature's eye corner. */
    public void syncQuadrant(UnfoldQuadrant quadrant) {
        if (headerRow == null || quadrant == null) {
            return;
        }
        if (quadrant == UnfoldQuadrant.DOWN_RIGHT) {
            headerRow.setPadding(new Insets(0, 0, 0, 30));
        } else if (quadrant == UnfoldQuadrant.DOWN_LEFT) {
            headerRow.setPadding(new Insets(0, 30, 0, 0));
        } else {
            headerRow.setPadding(Insets.EMPTY);
        }
    }

    private HBox buildHeader() {
        kickerLabel.getStyleClass().add("companion-kicker");
        statusLabel.getStyleClass().add("companion-status");
        statusLabel.setMinWidth(0);

        retractButton.getStyleClass().add("companion-button");
        retractButton.setMinWidth(Region.USE_PREF_SIZE);
        retractButton.setOnAction(event -> onRetract.run());

        var spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        var header = new HBox(6, kickerLabel, statusLabel, spacer, retractButton);
        header.setAlignment(Pos.CENTER_LEFT);
        return header;
    }

    private void buildMenuPane() {
        menuPane.setFillWidth(true);
        VBox.setVgrow(menuPane, Priority.ALWAYS);

        searchField.getStyleClass().add("companion-search-field");
        searchField.setPromptText("Search routine, action, or prompt…");
        searchField.textProperty().addListener((obs, oldVal, newVal) -> {
            String query = newVal == null ? "" : newVal;
            updateMenuSearchVisibility(!query.isBlank());
            if (!syncing) {
                onSearchQueryChanged.accept(query);
            }
        });
        searchField.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.ESCAPE) {
                onRetract.run();
                event.consume();
            } else if (event.getCode() == KeyCode.ENTER) {
                submitSearchOrPrompt();
                event.consume();
            }
        });

        configureMenuButton(menuMessagesButton, () -> onOpenMessages.run());
        configureMenuButton(menuAppearanceButton, () -> onOpenAppearance.run());
        configureMenuButton(menuDashboardButton, () -> onOpenDashboard.run());
        configureMenuButton(menuCloseButton, () -> onCloseCompanion.run());

        menuContextBox.setFillWidth(true);
        menuActionsBox.setFillWidth(true);
        menuActionsBox.getChildren().addAll(
            menuMessagesButton,
            menuContextBox,
            menuAppearanceButton,
            menuDashboardButton,
            menuCloseButton
        );

        searchResultsBox.setFillWidth(true);
        setNodeVisible(searchResultsBox, false);

        var scrollContent = new VBox(3, menuActionsBox, searchResultsBox);
        scrollContent.setFillWidth(true);

        menuScroll.getStyleClass().add("companion-scroll");
        menuScroll.setContent(scrollContent);
        menuScroll.setFitToWidth(true);
        menuScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        menuScroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        VBox.setVgrow(menuScroll, Priority.ALWAYS);

        menuPane.getChildren().addAll(searchField, menuScroll);
    }

    private void updateMenuSearchVisibility(boolean searching) {
        setNodeVisible(menuActionsBox, !searching);
        setNodeVisible(searchResultsBox, searching);
    }

    private static void configureMenuButton(Button button, Runnable action) {
        button.getStyleClass().add("companion-menu-item");
        button.setMaxWidth(Double.MAX_VALUE);
        button.setOnAction(event -> action.run());
    }

    private void buildPresentPane() {
        presentPane.setFillWidth(true);
        VBox.setVgrow(presentPane, Priority.ALWAYS);

        resultCard.getStyleClass().add("companion-notice-row");
        resultCard.setFillWidth(true);
        resultTitleLabel.getStyleClass().add("companion-result-title");
        resultBodyLabel.getStyleClass().add("companion-notice-message");
        resultBodyLabel.setWrapText(true);
        var clearResult = new Button("Clear");
        clearResult.getStyleClass().add("companion-button");
        clearResult.setOnAction(event -> clearRunResult());
        resultCard.getChildren().addAll(resultTitleLabel, resultBodyLabel, clearResult);
        setNodeVisible(resultCard, false);

        emptyMessagesLabel.getStyleClass().add("companion-muted");
        noticesBox.setFillWidth(true);

        var scrollContent = new VBox(5, resultCard, emptyMessagesLabel, noticesBox);
        scrollContent.setFillWidth(true);

        presentScroll.getStyleClass().add("companion-scroll");
        presentScroll.setContent(scrollContent);
        presentScroll.setFitToWidth(true);
        presentScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        presentScroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        VBox.setVgrow(presentScroll, Priority.ALWAYS);

        presentPane.getChildren().add(presentScroll);
        updatePresentEmptyState();
    }

    private void buildFormPane() {
        formPane.setFillWidth(true);
        formHeadingLabel.getStyleClass().add("companion-result-title");
        formFieldLabel.getStyleClass().add("companion-section-label");
        formInputField.getStyleClass().add("companion-reply-field");
        formInputField.setOnAction(event -> submitForm());

        formApplyButton.getStyleClass().add("companion-button-accent");
        formApplyButton.setOnAction(event -> submitForm());

        formCancelButton.getStyleClass().add("companion-button");
        formCancelButton.setOnAction(event -> setMode(Mode.SEARCH));

        var actions = new HBox(8, formApplyButton, formCancelButton);
        actions.setAlignment(Pos.CENTER_LEFT);

        formPane.getChildren().addAll(formHeadingLabel, formFieldLabel, formInputField, actions);
    }

    private void buildAppearancePane() {
        appearancePane.setFillWidth(true);
        VBox.setVgrow(appearancePane, Priority.ALWAYS);

        bodyShapeBox.getItems().setAll(CompanionShape.values());
        eyeShapeBox.getItems().setAll(CompanionShape.values());
        pupilShapeBox.getItems().setAll(CompanionShape.values());

        bodyColorPicker.getStyleClass().add("companion-color-picker");
        eyeColorPicker.getStyleClass().add("companion-color-picker");
        pupilColorPicker.getStyleClass().add("companion-color-picker");
        shadowDarkPicker.getStyleClass().add("companion-color-picker");
        shadowLightPicker.getStyleClass().add("companion-color-picker");

        for (Slider s : List.of(bodyScaleSlider, eyeScaleSlider, pupilScaleSlider, shadowXSlider, shadowYSlider, opacitySlider)) {
            s.getStyleClass().add("companion-slider");
            HBox.setHgrow(s, Priority.ALWAYS);
        }

        autoShadowCheck.getStyleClass().add("companion-checkbox");
        alwaysOnTopCheck.getStyleClass().add("companion-checkbox");
        resetMorphButton.getStyleClass().add("companion-button");

        var swatches = new HBox(4,
            swatchButton("Mineral", CompanionColors.DEFAULT_BODY_HEX),
            swatchButton("Sage", CompanionColors.SAGE_HEX),
            swatchButton("Mist", CompanionColors.MIST_HEX),
            swatchButton("Clay", CompanionColors.CLAY_HEX)
        );
        swatches.setAlignment(Pos.CENTER_LEFT);

        var content = new VBox(5,
            labeledRow("Body", bodyShapeBox, bodyColorPicker),
            labeledRow("Body size", bodyScaleSlider),
            swatches,
            labeledRow("Eye", eyeShapeBox, eyeColorPicker),
            labeledRow("Eye size", eyeScaleSlider),
            labeledRow("Pupil", pupilShapeBox, pupilColorPicker),
            labeledRow("Pupil size", pupilScaleSlider),
            buildRule(),
            labeledRow("Shadow X", shadowXSlider),
            labeledRow("Shadow Y", shadowYSlider),
            autoShadowCheck,
            labeledRow("Tones", shadowDarkPicker, shadowLightPicker),
            buildRule(),
            alwaysOnTopCheck,
            labeledRow("Opacity", opacitySlider),
            resetMorphButton
        );
        content.setFillWidth(true);

        appearanceScroll.getStyleClass().add("companion-scroll");
        appearanceScroll.setContent(content);
        appearanceScroll.setFitToWidth(true);
        appearanceScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        appearanceScroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        VBox.setVgrow(appearanceScroll, Priority.ALWAYS);

        appearancePane.getChildren().add(appearanceScroll);

        wireAppearanceListeners();
    }

    private Button swatchButton(String label, String hex) {
        var btn = new Button(label);
        btn.getStyleClass().add("companion-chip");
        btn.setOnAction(event -> {
            if (!syncing) {
                emitMorphology(currentMorphology.withBodyColor(hex));
            }
        });
        return btn;
    }

    private void wireAppearanceListeners() {
        bodyShapeBox.setOnAction(e -> {
            if (!syncing && bodyShapeBox.getValue() != null) {
                emitMorphology(currentMorphology.withBodyShape(bodyShapeBox.getValue()));
            }
        });
        eyeShapeBox.setOnAction(e -> {
            if (!syncing && eyeShapeBox.getValue() != null) {
                emitMorphology(currentMorphology.withEyeShape(eyeShapeBox.getValue()));
            }
        });
        pupilShapeBox.setOnAction(e -> {
            if (!syncing && pupilShapeBox.getValue() != null) {
                emitMorphology(currentMorphology.withPupilShape(pupilShapeBox.getValue()));
            }
        });
        bodyColorPicker.setOnAction(e -> {
            if (!syncing && bodyColorPicker.getValue() != null) {
                emitMorphology(currentMorphology.withBodyColor(CompanionColors.toHex(bodyColorPicker.getValue())));
            }
        });
        eyeColorPicker.setOnAction(e -> {
            if (!syncing && eyeColorPicker.getValue() != null) {
                emitMorphology(currentMorphology.withEyeColor(CompanionColors.toHex(eyeColorPicker.getValue())));
            }
        });
        pupilColorPicker.setOnAction(e -> {
            if (!syncing && pupilColorPicker.getValue() != null) {
                emitMorphology(currentMorphology.withPupilColor(CompanionColors.toHex(pupilColorPicker.getValue())));
            }
        });
        bodyScaleSlider.valueProperty().addListener((obs, o, n) -> {
            if (!syncing) {
                emitMorphology(currentMorphology.withBodyScale(n.doubleValue()));
            }
        });
        eyeScaleSlider.valueProperty().addListener((obs, o, n) -> {
            if (!syncing) {
                emitMorphology(currentMorphology.withEyeScale(n.doubleValue()));
            }
        });
        pupilScaleSlider.valueProperty().addListener((obs, o, n) -> {
            if (!syncing) {
                emitMorphology(currentMorphology.withPupilScale(n.doubleValue()));
            }
        });
        shadowXSlider.valueProperty().addListener((obs, o, n) -> {
            if (!syncing) {
                emitMorphology(currentMorphology.withShadowOffset(n.doubleValue(), currentMorphology.shadowOffsetY()));
            }
        });
        shadowYSlider.valueProperty().addListener((obs, o, n) -> {
            if (!syncing) {
                emitMorphology(currentMorphology.withShadowOffset(currentMorphology.shadowOffsetX(), n.doubleValue()));
            }
        });
        autoShadowCheck.selectedProperty().addListener((obs, o, n) -> {
            if (!syncing) {
                boolean auto = Boolean.TRUE.equals(n);
                updateShadowPickersDisabled(auto);
                emitMorphology(currentMorphology.withAutomaticShadow(auto));
            }
        });
        shadowDarkPicker.setOnAction(e -> {
            if (!syncing && shadowDarkPicker.getValue() != null) {
                emitMorphology(currentMorphology.withCustomShadowColors(
                    CompanionColors.toHex(shadowDarkPicker.getValue()),
                    currentMorphology.effectiveShadowLightHex()
                ));
            }
        });
        shadowLightPicker.setOnAction(e -> {
            if (!syncing && shadowLightPicker.getValue() != null) {
                emitMorphology(currentMorphology.withCustomShadowColors(
                    currentMorphology.effectiveShadowDarkHex(),
                    CompanionColors.toHex(shadowLightPicker.getValue())
                ));
            }
        });
        alwaysOnTopCheck.selectedProperty().addListener((obs, o, n) -> {
            if (!syncing) {
                onAlwaysOnTopChanged.accept(Boolean.TRUE.equals(n));
            }
        });
        opacitySlider.valueProperty().addListener((obs, o, n) -> {
            if (syncing) {
                return;
            }
            double val = n.doubleValue();
            onOpacityPreview.accept(val);
            if (!opacitySlider.isValueChanging()) {
                onOpacityCommit.accept(val);
            }
        });
        opacitySlider.valueChangingProperty().addListener((obs, was, is) -> {
            if (!syncing && !is) {
                onOpacityCommit.accept(opacitySlider.getValue());
            }
        });
        resetMorphButton.setOnAction(e -> {
            if (!syncing) {
                emitMorphology(CompanionMorphology.DEFAULT);
            }
        });
    }

    private void emitMorphology(CompanionMorphology next) {
        currentMorphology = next;
        applyMorphologyTheme(next);
        onMorphologyChanged.accept(next);
    }

    private static HBox labeledRow(String title, Node... controls) {
        var label = new Label(title);
        label.getStyleClass().add("companion-section-label");
        label.setMinWidth(58);
        var row = new HBox(6);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getChildren().add(label);
        row.getChildren().addAll(controls);
        return row;
    }

    private static Region buildRule() {
        var rule = new Region();
        rule.getStyleClass().add("companion-rule");
        rule.setMaxWidth(Double.MAX_VALUE);
        return rule;
    }

    private void updateShadowPickersDisabled(boolean automatic) {
        shadowDarkPicker.setDisable(automatic);
        shadowLightPicker.setDisable(automatic);
    }

    public Mode getMode() {
        return mode;
    }

    public void setMode(Mode mode) {
        this.mode = Objects.requireNonNull(mode, "mode");
        Node target = switch (mode) {
            case MENU -> {
                kickerLabel.setText("ESCORIA");
                updateMenuSearchVisibility(!getSearchQuery().isBlank());
                yield menuPane;
            }
            case SEARCH -> {
                kickerLabel.setText("ESCORIA");
                updateMenuSearchVisibility(!getSearchQuery().isBlank());
                yield menuPane;
            }
            case PRESENT -> {
                kickerLabel.setText("MESSAGES");
                yield presentPane;
            }
            case FORM -> {
                kickerLabel.setText("INPUT");
                yield formPane;
            }
            case APPEARANCE -> {
                kickerLabel.setText("APPEARANCE");
                yield appearancePane;
            }
        };
        bodyHost.getChildren().setAll(target);
    }

    /** Clears and focuses the search/prompt text box. */
    public void focusSearchField(boolean clearText) {
        if (clearText) {
            syncing = true;
            try {
                searchField.clear();
            } finally {
                syncing = false;
            }
            updateMenuSearchVisibility(false);
        }
        searchField.requestFocus();
        searchField.positionCaret(searchField.getText().length());
    }

    public String getSearchQuery() {
        return searchField.getText() == null ? "" : searchField.getText();
    }

    /** Refreshes the compact right-click menu's context actions (attached window + enabled companion triggers). */
    public void updateMenuContext(
        WindowAssociation association,
        int pendingMessageCount,
        List<TriggerDTO> triggers,
        Consumer<TriggerDTO> onEmitTrigger
    ) {
        menuMessagesButton.setText(
            pendingMessageCount > 0 ? "Messages (" + pendingMessageCount + ")" : "Messages"
        );
        menuContextBox.getChildren().clear();

        if (association != null) {
            var detachBtn = new Button("Detach: " + association.shortLabel());
            configureMenuButton(detachBtn, () -> onDetachWindow.run());
            menuContextBox.getChildren().add(detachBtn);
        }

        if (triggers != null) {
            int added = 0;
            for (TriggerDTO trigger : triggers) {
                if (trigger == null || !trigger.enabled()) {
                    continue;
                }
                if (trigger.config() == null || trigger.config().get("eventName") == null) {
                    continue;
                }
                String eventName = trigger.config().get("eventName").asString();
                if (eventName == null || !eventName.startsWith("companion.")) {
                    continue;
                }
                var btn = new Button("Run: " + trigger.name());
                configureMenuButton(btn, () -> onEmitTrigger.accept(trigger));
                menuContextBox.getChildren().add(btn);
                if (++added >= 2) {
                    break;
                }
            }
        }
        setNodeVisible(menuContextBox, !menuContextBox.getChildren().isEmpty());
    }

    /** Renders the ranked search entries or an unresolved free-text prompt action. */
    public void updateSearchResults(String query, List<CompanionSearchIndex.Entry> entries) {
        currentSearchResults = entries == null ? List.of() : List.copyOf(entries);
        searchResultsBox.getChildren().clear();

        if (currentSearchResults.isEmpty()) {
            String trimmed = query == null ? "" : query.strip();
            if (!trimmed.isEmpty()) {
                var promptBtn = new Button("Send prompt: \"" + truncate(trimmed, 28) + "\"");
                promptBtn.getStyleClass().add("companion-button-accent");
                promptBtn.setMaxWidth(Double.MAX_VALUE);
                promptBtn.setOnAction(event -> onPromptSubmitted.accept(trimmed));
                var hint = new Label("No matching action or Routine — emits companion.prompt.");
                hint.getStyleClass().add("companion-muted");
                hint.setWrapText(true);
                searchResultsBox.getChildren().addAll(promptBtn, hint);
            } else {
                var empty = new Label("Type to search actions, triggers, or Routines.");
                empty.getStyleClass().add("companion-muted");
                searchResultsBox.getChildren().add(empty);
            }
            return;
        }

        for (CompanionSearchIndex.Entry entry : currentSearchResults) {
            var title = new Label(entry.title());
            title.getStyleClass().add("companion-result-title");
            var subtitle = new Label(entry.subtitle());
            subtitle.getStyleClass().add("companion-result-subtitle");
            subtitle.setWrapText(true);

            var row = new VBox(1, title, subtitle);
            row.getStyleClass().add("companion-result-row");
            row.setFillWidth(true);
            row.setOnMouseClicked(event -> onSearchEntryActivated.accept(entry));
            searchResultsBox.getChildren().add(row);
        }
    }

    private void submitSearchOrPrompt() {
        if (!currentSearchResults.isEmpty()) {
            onSearchEntryActivated.accept(currentSearchResults.getFirst());
            return;
        }
        String trimmed = getSearchQuery().strip();
        if (!trimmed.isEmpty()) {
            onPromptSubmitted.accept(trimmed);
        }
    }

    /** Opens a compact inline single-field input form for an Operation chosen from Search. */
    public void showOperationInputForm(OperationDTO operation, String fieldLabel, String initialValue) {
        this.activeFormOperation = Objects.requireNonNull(operation, "operation");
        String title = operation.title() != null && !operation.title().isBlank()
            ? operation.title()
            : operation.className();
        formHeadingLabel.setText(title);
        formFieldLabel.setText(fieldLabel == null || fieldLabel.isBlank() ? "Input" : fieldLabel);
        formInputField.setText(initialValue == null ? "" : initialValue);
        setMode(Mode.FORM);
        formInputField.requestFocus();
    }

    private void submitForm() {
        if (activeFormOperation != null) {
            onFormSubmitted.accept(activeFormOperation, formInputField.getText());
        }
    }

    /** Shows the latest Companion Run result summary inside {@link Mode#PRESENT}. */
    public void showRunResult(String title, String body) {
        resultTitleLabel.setText(title == null ? "Result" : title);
        resultBodyLabel.setText(body == null ? "" : body);
        setNodeVisible(resultCard, true);
        updatePresentEmptyState();
    }

    public void clearRunResult() {
        setNodeVisible(resultCard, false);
        updatePresentEmptyState();
    }

    /**
     * Incrementally updates pending Core notifications by UUID while preserving in-progress reply
     * drafts across polls.
     */
    public void updateNotifications(
        List<Notification> pending,
        BiConsumer<Notification, String> onRespond
    ) {
        Objects.requireNonNull(pending, "pending");
        Objects.requireNonNull(onRespond, "onRespond");

        var activeIds = new HashSet<UUID>();
        for (Notification notification : pending) {
            UUID id = notification.id();
            activeIds.add(id);
            if (noticeRows.containsKey(id)) {
                continue;
            }

            var message = new Label(notification.message());
            message.getStyleClass().add("companion-notice-message");
            message.setWrapText(true);

            var row = new VBox(4, message);
            row.getStyleClass().add("companion-notice-row");
            row.setFillWidth(true);

            TextField replyField = null;
            if (notification.expectsReply()) {
                replyField = new TextField();
                replyField.getStyleClass().add("companion-reply-field");
                replyField.setPromptText("Your reply");
                row.getChildren().add(replyField);
            }

            var actionButton = new Button(notification.expectsReply() ? "Send" : "Dismiss");
            actionButton.getStyleClass().add(
                notification.expectsReply() ? "companion-button-accent" : "companion-button"
            );

            TextField inputRef = replyField;
            actionButton.setOnAction(event -> {
                actionButton.setDisable(true);
                String reply = notification.expectsReply() ? inputRef.getText() : null;
                onRespond.accept(notification, reply);
            });
            if (inputRef != null) {
                inputRef.setOnAction(event -> {
                    if (!actionButton.isDisabled()) {
                        actionButton.fire();
                    }
                });
            }

            row.getChildren().add(actionButton);
            noticeRows.put(id, row);
            noticeButtons.put(id, actionButton);
            noticeLabels.put(id, message);
            noticesBox.getChildren().add(row);
        }

        noticeRows.entrySet().removeIf(entry -> {
            if (activeIds.contains(entry.getKey())) {
                return false;
            }
            noticesBox.getChildren().remove(entry.getValue());
            noticeButtons.remove(entry.getKey());
            noticeLabels.remove(entry.getKey());
            return true;
        });

        updatePresentEmptyState();
    }

    public void markResponseFailed(UUID notificationId) {
        if (notificationId == null) {
            return;
        }
        Button button = noticeButtons.get(notificationId);
        if (button != null) {
            button.setDisable(false);
        }
    }

    /** Applies high-contrast CSS tokens derived directly from the active {@link CompanionMorphology}. */
    public void applyMorphologyTheme(CompanionMorphology morphology) {
        Objects.requireNonNull(morphology, "morphology");
        this.currentMorphology = morphology;

        String surfaceHex = morphology.bodyColorHex();
        String inkHex = morphology.contrastInkHex();
        String accentHex = morphology.pupilColorHex();
        boolean darkInk = CompanionColors.DARK_INK_HEX.equals(inkHex);
        String fieldBg = darkInk ? "rgba(21, 25, 24, 0.10)" : "rgba(255, 255, 255, 0.14)";
        String rowBg = darkInk ? "rgba(21, 25, 24, 0.08)" : "rgba(255, 255, 255, 0.11)";
        String rowHover = darkInk ? "rgba(21, 25, 24, 0.16)" : "rgba(255, 255, 255, 0.22)";
        String ruleColor = darkInk ? "rgba(21, 25, 24, 0.24)" : "rgba(255, 255, 255, 0.28)";

        setStyle(String.format(
            Locale.ROOT,
            "-companion-surface: %s; -companion-ink: %s; -companion-accent: %s; "
                + "-companion-field-bg: %s; -companion-row-bg: %s; -companion-row-hover: %s; -companion-rule: %s;",
            surfaceHex, inkHex, accentHex, fieldBg, rowBg, rowHover, ruleColor
        ));
    }

    /** Syncs appearance and window controls from persisted settings without triggering callbacks. */
    public void syncFrom(CompanionSettings settings) {
        Objects.requireNonNull(settings, "settings");
        CompanionMorphology m = settings.morphology();
        syncing = true;
        try {
            currentMorphology = m;
            bodyShapeBox.setValue(m.bodyShape());
            eyeShapeBox.setValue(m.eyeShape());
            pupilShapeBox.setValue(m.pupilShape());
            bodyColorPicker.setValue(m.bodyColor());
            eyeColorPicker.setValue(m.eyeColor());
            pupilColorPicker.setValue(m.pupilColor());
            bodyScaleSlider.setValue(m.bodyScale());
            eyeScaleSlider.setValue(m.eyeScale());
            pupilScaleSlider.setValue(m.pupilScale());
            shadowXSlider.setValue(m.shadowOffsetX());
            shadowYSlider.setValue(m.shadowOffsetY());
            autoShadowCheck.setSelected(m.automaticShadow());
            shadowDarkPicker.setValue(m.effectiveShadowDarkColor());
            shadowLightPicker.setValue(m.effectiveShadowLightColor());
            updateShadowPickersDisabled(m.automaticShadow());
            alwaysOnTopCheck.setSelected(settings.alwaysOnTop());
            opacitySlider.setValue(settings.opacity());
        } finally {
            syncing = false;
        }
        applyMorphologyTheme(m);
    }

    public void setStatusText(String text) {
        statusLabel.setText(text == null ? "" : text);
    }

    public Label statusLabel() {
        return statusLabel;
    }

    public int messageCount() {
        return noticeRows.size();
    }

    public VBox noticesBox() {
        return noticesBox;
    }

    public TextField searchField() {
        return searchField;
    }

    public List<CompanionSearchIndex.Entry> currentSearchResults() {
        return currentSearchResults;
    }

    public Button retractButton() {
        return retractButton;
    }

    public CheckBox alwaysOnTopCheckBox() {
        return alwaysOnTopCheck;
    }

    public Slider opacitySlider() {
        return opacitySlider;
    }

    public void setOnRetract(Runnable callback) {
        this.onRetract = Objects.requireNonNull(callback, "callback");
    }

    public void setOnOpenSearch(Runnable callback) {
        this.onOpenSearch = Objects.requireNonNull(callback, "callback");
    }

    public void setOnOpenMessages(Runnable callback) {
        this.onOpenMessages = Objects.requireNonNull(callback, "callback");
    }

    public void setOnOpenAppearance(Runnable callback) {
        this.onOpenAppearance = Objects.requireNonNull(callback, "callback");
    }

    public void setOnOpenDashboard(Runnable callback) {
        this.onOpenDashboard = Objects.requireNonNull(callback, "callback");
    }

    public void setOnCloseCompanion(Runnable callback) {
        this.onCloseCompanion = Objects.requireNonNull(callback, "callback");
    }

    public void setOnDetachWindow(Runnable callback) {
        this.onDetachWindow = Objects.requireNonNull(callback, "callback");
    }

    public void setOnSearchQueryChanged(Consumer<String> callback) {
        this.onSearchQueryChanged = Objects.requireNonNull(callback, "callback");
    }

    public void setOnSearchEntryActivated(Consumer<CompanionSearchIndex.Entry> callback) {
        this.onSearchEntryActivated = Objects.requireNonNull(callback, "callback");
    }

    public void setOnPromptSubmitted(Consumer<String> callback) {
        this.onPromptSubmitted = Objects.requireNonNull(callback, "callback");
    }

    public void setOnFormSubmitted(BiConsumer<OperationDTO, String> callback) {
        this.onFormSubmitted = Objects.requireNonNull(callback, "callback");
    }

    public void setOnMorphologyChanged(Consumer<CompanionMorphology> callback) {
        this.onMorphologyChanged = Objects.requireNonNull(callback, "callback");
    }

    public void setOnAlwaysOnTopChanged(Consumer<Boolean> callback) {
        this.onAlwaysOnTopChanged = Objects.requireNonNull(callback, "callback");
    }

    public void setOnOpacityPreview(DoubleConsumer callback) {
        this.onOpacityPreview = Objects.requireNonNull(callback, "callback");
    }

    public void setOnOpacityCommit(DoubleConsumer callback) {
        this.onOpacityCommit = Objects.requireNonNull(callback, "callback");
    }

    private void updatePresentEmptyState() {
        boolean empty = noticeRows.isEmpty() && !resultCard.isVisible();
        setNodeVisible(emptyMessagesLabel, empty);
    }

    private static void setNodeVisible(Node node, boolean visible) {
        node.setVisible(visible);
        node.setManaged(visible);
    }

    private static String truncate(String text, int maxLen) {
        return text.length() <= maxLen ? text : text.substring(0, maxLen - 1) + "…";
    }
}
