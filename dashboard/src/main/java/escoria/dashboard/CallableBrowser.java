package escoria.dashboard;

import javafx.scene.control.Button;
import javafx.stage.DirectoryChooser;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.TextField;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;

import java.util.ArrayList;
import java.util.Locale;
import java.util.function.BiConsumer;

import static escoria.dashboard.DashboardControls.text;

final class CallableBrowser extends VBox {
    private final DashboardSession session;
    private final boolean useContext;
    private final BiConsumer<CallableTarget, String> open;
    private final TextField search = new TextField();
    private final ListView<CallableTarget> list = new ListView<>();
    private final javafx.scene.control.Label contextLabel = text("");
    private boolean refreshing;
    private String context;
    private boolean browsing;

    CallableBrowser(DashboardSession session, boolean useContext, BiConsumer<CallableTarget, String> open) {
        this.session = session;
        this.useContext = useContext;
        this.open = open;
        browsing = !useContext;
        setSpacing(6);
        search.setId(useContext ? "home-search" : "playground-search");
        search.setPromptText(useContext ? "Find an action, or enter path, URI or text" : "Find by name, purpose or ID");
        search.setAccessibleText("Find an action");
        HBox.setHgrow(search, Priority.ALWAYS);
        var browse = new Button("Browse");
        var searchBar = new HBox(6, search);
        var contextOptions = new HBox(6);
        var useInput = new Button("Use as input");
        var clear = new Button("Clear input");
        var empty = text("No matching actions.");
        if (useContext) {
            var pickFile = new Button("Pick file");
            pickFile.setOnAction(event -> {
                var file = new FileChooser().showOpenDialog(getScene().getWindow());
                if (file != null) use(file.toPath().toAbsolutePath().toString());
            });
            var directory = new Button("Pick folder");
            directory.setOnAction(event -> {
                var folder = new DirectoryChooser().showDialog(getScene().getWindow());
                if (folder != null) use(folder.toPath().toAbsolutePath().toString());
            });
            useInput.disableProperty().bind(search.textProperty().isEmpty());
            useInput.setOnAction(event -> use(search.getText()));
            clear.setOnAction(event -> {
                context = null;
                contextLabel.setText("");
                contextLabel.setVisible(false);
                contextLabel.setManaged(false);
                clear.setVisible(false);
                clear.setManaged(false);
                refresh();
            });
            contextLabel.setManaged(false);
            contextLabel.setVisible(false);
            clear.setManaged(false);
            clear.setVisible(false);
            contextOptions.getChildren().addAll(useInput, pickFile, directory, clear);
            searchBar.getChildren().add(browse);
            setOnDragOver(event -> {
                if (event.getDragboard().hasFiles()) event.acceptTransferModes(TransferMode.COPY);
                event.consume();
            });
            setOnDragDropped(event -> {
                var paths = event.getDragboard().getFiles();
                if (paths.size() == 1) use(paths.getFirst().toPath().toAbsolutePath().toString());
                event.setDropCompleted(paths.size() == 1);
                event.consume();
            });
            contextLabel.textProperty().addListener((property, previous, current) -> {
                boolean applied = !current.isEmpty();
                clear.setVisible(applied);
                clear.setManaged(applied);
            });
        }
        browse.setOnAction(event -> browse());
        search.textProperty().addListener((property, previous, current) -> refresh());
        list.setId(useContext ? "home-callables" : "playground-callables");
        list.setAccessibleText("Available functionality");
        list.setPlaceholder(empty);
        list.setPrefHeight(useContext ? 180 : 420);
        VBox.setVgrow(list, Priority.ALWAYS);
        list.setCellFactory(view -> new ListCell<>() {
            @Override
            protected void updateItem(CallableTarget target, boolean empty) {
                super.updateItem(target, empty);
                if (empty || target == null) {
                    setText(null);
                    return;
                }
                var catalog = session.catalog();
                setText(target.name(catalog) + (target.available(catalog) ? "" : " · Unavailable"));
                var detail = target.metadata(catalog).path("description").asText("");
                setTooltip(detail.isEmpty() ? null : new javafx.scene.control.Tooltip(detail));
            }
        });
        list.getSelectionModel().selectedItemProperty().addListener((value, previous, target) -> {
            if (!refreshing && target != null) open.accept(target, context);
        });
        list.setOnMouseClicked(event -> {
            if (event.getClickCount() == 2 && list.getSelectionModel().getSelectedItem() != null) {
                open.accept(list.getSelectionModel().getSelectedItem(), context);
            }
        });
        getChildren().addAll(searchBar, contextOptions, contextLabel, list);
        contextOptions.setManaged(useContext);
        contextOptions.setVisible(useContext);
        session.catalog.addListener((property, previous, current) -> refresh());
        refresh();
    }

    void browse() {
        browsing = true;
        refresh();
        search.requestFocus();
    }

    private void use(String supplied) {
        if (supplied.isEmpty()) return;
        context = supplied;
        search.clear();
        browsing = true;
        contextLabel.setText("Prefill: " + supplied);
        contextLabel.setManaged(true);
        contextLabel.setVisible(true);
        refresh();
        list.getSelectionModel().clearSelection();
        list.requestFocus();
    }

    private void refresh() {
        var catalog = session.catalog();
        String query = search.getText().strip().toLowerCase(Locale.ROOT);
        var filtered = new ArrayList<CallableTarget>();
        for (var target : CallableTarget.browse(catalog)) {
            if (context != null && !InputEditor.acceptsContext(target.inputType(catalog), context)) continue;
            if (query.isEmpty() || matches(target, query)) filtered.add(target);
        }
        boolean visible = browsing || context != null || !query.isEmpty();
        list.setManaged(visible);
        list.setVisible(visible);
        if (list.getItems().equals(filtered)) {
            list.refresh();
            return;
        }
        refreshing = true;
        var selected = list.getSelectionModel().getSelectedItem();
        list.getItems().setAll(filtered);
        if (filtered.contains(selected)) list.getSelectionModel().select(selected);
        refreshing = false;
    }

    private boolean matches(CallableTarget target, String query) {
        var catalog = session.catalog();
        var row = target.metadata(catalog);
        if (searchable(target, row).contains(query)) return true;
        if (target.isFamily()) {
            for (var operation : catalog.path("operations")) {
                if (target.family().equals(operation.path("family").asText())
                        && searchable(CallableTarget.operation(operation.path("operationId").asText()), operation)
                        .contains(query)) return true;
            }
        }
        return false;
    }

    private String searchable(CallableTarget target, com.fasterxml.jackson.databind.JsonNode row) {
        return String.join(" ", target.name(session.catalog()), target.operationId(), target.family(),
                row.path("description").asText(), row.path("inputType").asText()).toLowerCase(Locale.ROOT);
    }
}
