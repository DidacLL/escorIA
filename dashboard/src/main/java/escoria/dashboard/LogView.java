package escoria.dashboard;

import escoria.protocol.ApplicationPaths;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

import javafx.animation.KeyFrame;
import javafx.animation.PauseTransition;
import javafx.animation.Timeline;
import javafx.util.Duration;
import javafx.scene.control.CheckBox;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;

/** Observes ordinary log files directly, retaining only the currently displayed text. */
public class LogView extends BorderPane {
    private static final Logger LOG = Logger.getLogger(LogView.class.getName());

    private record Filter(String level, String query) {
        boolean includes(String line) {
            if ("SEVERE".equals(level) && !line.contains("SEVERE")) return false;
            if ("WARNING+".equals(level) && !line.contains("WARNING") && !line.contains("SEVERE")) return false;
            return query.isEmpty() || line.toLowerCase(Locale.ROOT).contains(query);
        }
    }

    private record LogUpdate(List<Path> available, Path selected, String text, boolean replace) {}

    private final ComboBox<Path> files = new ComboBox<>();
    private final ComboBox<String> levelFilter = new ComboBox<>();
    private final TextField searchField = new TextField();
    private final TextArea content = new TextArea();
    private final Label status = new Label();
    private final CheckBox follow = new CheckBox("Follow");
    private final ThreadPoolExecutor readerExecutor = new ThreadPoolExecutor(1, 1, 2, TimeUnit.SECONDS,
        new LinkedBlockingQueue<>(), runnable -> {
            Thread thread = new Thread(runnable, "escoria-log-reader");
            thread.setDaemon(true);
            return thread;
        });
    // Only readerExecutor uses these values; the JavaFX thread owns all controls.
    private static final long MAX_INITIAL_BYTES = 512L * 1024;
    private static final int MAX_DISPLAY_CHARS = 512 * 1024;
    private BufferedReader reader;
    private Path openedFile;
    private Object fileKey;
    private FileTime fileCreationTime;
    private long observedSize;
    private long readerRevision = -1;
    private volatile long revision;
    private boolean observing;
    private boolean loading;

    private final Timeline timer = new Timeline(new KeyFrame(Duration.millis(500), event -> refresh()));
    private final PauseTransition filterDelay = new PauseTransition(Duration.millis(180));

    public LogView() {
        readerExecutor.allowCoreThreadTimeOut(true);
        content.setEditable(false);
        content.setMinHeight(0);
        follow.setSelected(true);
        follow.setMinWidth(Region.USE_PREF_SIZE);

        files.setCellFactory(view -> logFileCell());
        files.setButtonCell(logFileCell());
        files.setMaxWidth(Double.MAX_VALUE);
        files.setMinWidth(0);
        HBox.setHgrow(files, Priority.ALWAYS);
        files.setOnAction(event -> invalidateDisplay(false));

        var refresh = new Button("Refresh");
        refresh.setMinWidth(Region.USE_PREF_SIZE);
        refresh.setOnAction(event -> invalidateDisplay(false));

        levelFilter.getItems().addAll("All levels", "WARNING+", "SEVERE");
        levelFilter.setValue("All levels");
        levelFilter.setMinWidth(Region.USE_PREF_SIZE);
        levelFilter.setOnAction(event -> invalidateDisplay(false));

        searchField.setPromptText("Filter logs…");
        searchField.setPrefColumnCount(16);
        searchField.textProperty().addListener((o, prev, val) -> invalidateDisplay(true));
        filterDelay.setOnFinished(event -> refresh());

        var toolbar = new HBox(8, files, levelFilter, searchField, refresh, follow);
        toolbar.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        toolbar.setPadding(new Insets(0, 0, 6, 0));
        setMinHeight(0);
        setPadding(new Insets(8));
        setTop(toolbar);
        setCenter(content);
        setBottom(status);
        timer.setCycleCount(Timeline.INDEFINITE);
    }

    private ListCell<Path> logFileCell() {
        return new ListCell<>() {
            @Override protected void updateItem(Path path, boolean empty) {
                super.updateItem(path, empty);
                setText(empty || path == null ? null : path.getFileName().toString());
                setTooltip(empty || path == null ? null : new Tooltip(path.toString()));
            }
        };
    }

    public void setObserving(boolean observing) {
        this.observing = observing;
        revision++;
        if (observing) {
            refresh();
            timer.play();
        } else {
            timer.stop();
            filterDelay.stop();
            if (!readerExecutor.isShutdown()) {
                readerExecutor.execute(this::closeReader);
            }
        }
    }

    private void invalidateDisplay(boolean delayed) {
        revision++;
        if (delayed) filterDelay.playFromStart();
        else {
            filterDelay.stop();
            refresh();
        }
    }

    private void refresh() {
        if (!observing || loading || filterDelay.getStatus() == javafx.animation.Animation.Status.RUNNING) return;
        Path requested = files.getValue();
        long requestedRevision = revision;
        Filter filter = new Filter(levelFilter.getValue(), Objects.toString(searchField.getText(), "").strip().toLowerCase(Locale.ROOT));
        var task = new Task<LogUpdate>() {
            @Override protected LogUpdate call() throws IOException {
                return readLog(requested, requestedRevision, filter);
            }
        };
        loading = true;
        task.setOnSucceeded(event -> {
            loading = false;
            if (!observing) return;
            if (requestedRevision != revision) {
                refresh();
                return;
            }
            LogUpdate update = task.getValue();
            if (!update.available().equals(files.getItems()) || !Objects.equals(update.selected(), files.getValue())) {
                files.setOnAction(null);
                files.getItems().setAll(update.available());
                files.setValue(update.selected());
                files.setOnAction(action -> invalidateDisplay(false));
            }
            if (update.selected() == null) {
                content.clear();
                status.setText("No log files.");
            } else {
                if (update.replace()) replaceText(update.text());
                else if (!update.text().isEmpty()) append(update.text());
                if (follow.isSelected()) content.positionCaret(content.getLength());
                status.setText("");
            }
        });
        task.setOnFailed(event -> {
            loading = false;
            LOG.log(Level.WARNING, "Cannot read escorIA logs", task.getException());
            if (observing) status.setText("Could not read log files. Refresh to try again.");
        });
        readerExecutor.execute(task);
    }

    private LogUpdate readLog(Path requested, long requestedRevision, Filter filter) throws IOException {
        List<Path> available = List.of();
        if (Files.isDirectory(ApplicationPaths.LOGS)) {
            try (var paths = Files.list(ApplicationPaths.LOGS)) {
                available = paths.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().endsWith(".log"))
                    .sorted().toList();
            }
        }
        Path selected = requested != null && available.contains(requested) ? requested : available.isEmpty() ? null : available.getFirst();
        if (selected == null) {
            closeReader();
            return new LogUpdate(available, null, "", true);
        }
        try {
            BasicFileAttributes attributes = Files.readAttributes(selected, BasicFileAttributes.class);
            boolean replace = reader == null || !selected.equals(openedFile)
                || readerRevision != requestedRevision
                || !Objects.equals(fileKey, attributes.fileKey())
                || (fileKey == null && !Objects.equals(fileCreationTime, attributes.creationTime()))
                || attributes.size() < observedSize;
            if (replace) {
                closeReader();
                reader = openTailReader(selected, attributes.size(), MAX_INITIAL_BYTES);
                openedFile = selected;
                fileKey = attributes.fileKey();
                fileCreationTime = attributes.creationTime();
                readerRevision = requestedRevision;
            }
            observedSize = attributes.size();
            var text = new StringBuilder();
            String line;
            while (requestedRevision == revision && (line = reader.readLine()) != null) {
                if (filter.includes(line)) {
                    text.append(line).append('\n');
                    if (text.length() > MAX_DISPLAY_CHARS) {
                        int drop = text.indexOf("\n", text.length() - MAX_DISPLAY_CHARS);
                        if (drop > 0) text.delete(0, drop + 1);
                    }
                }
            }
            return new LogUpdate(available, selected, text.toString(), replace);
        } catch (IOException failure) {
            closeReader();
            throw failure;
        }
    }

    static BufferedReader openTailReader(Path file, long fileSize, long maxInitialBytes) throws IOException {
        FileChannel channel = FileChannel.open(file, StandardOpenOption.READ);
        try {
            boolean truncated = fileSize > maxInitialBytes;
            if (truncated) {
                channel.position(fileSize - maxInitialBytes);
            }
            var decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPLACE)
                .onUnmappableCharacter(CodingErrorAction.REPLACE);
            var tailReader = new BufferedReader(Channels.newReader(channel, decoder, -1));
            if (truncated) {
                tailReader.readLine(); // Skip partial leading line after byte seek.
            }
            return tailReader;
        } catch (IOException | RuntimeException failure) {
            try {
                channel.close();
            } catch (IOException suppressed) {
                failure.addSuppressed(suppressed);
            }
            throw failure;
        }
    }

    private void replaceText(String text) {
        double scrollTop = content.getScrollTop();
        double scrollLeft = content.getScrollLeft();
        content.setText(text);
        if (!follow.isSelected()) {
            content.setScrollTop(scrollTop);
            content.setScrollLeft(scrollLeft);
        }
    }

    private void append(String text) {
        double scrollTop = content.getScrollTop();
        double scrollLeft = content.getScrollLeft();
        int anchor = content.getAnchor();
        int caret = content.getCaretPosition();
        content.appendText(text);
        if (content.getLength() > MAX_DISPLAY_CHARS) {
            int excess = content.getLength() - MAX_DISPLAY_CHARS;
            int newline = content.getText(0, Math.min(content.getLength(), excess + 256)).indexOf('\n', excess);
            int trimEnd = newline >= 0 ? newline + 1 : excess;
            content.deleteText(0, trimEnd);
            anchor = Math.max(0, anchor - trimEnd);
            caret = Math.max(0, caret - trimEnd);
        }
        if (!follow.isSelected()) {
            content.selectRange(anchor, caret);
            content.setScrollTop(scrollTop);
            content.setScrollLeft(scrollLeft);
        }
    }

    void dispose() {
        setObserving(false);
        readerExecutor.shutdown();
    }

    private void closeReader() {
        try {
            if (reader != null) reader.close();
        } catch (IOException failure) {
            LOG.log(Level.WARNING, "Cannot close a log reader", failure);
        } finally {
            reader = null;
            openedFile = null;
            fileKey = null;
            fileCreationTime = null;
            observedSize = 0;
            readerRevision = -1;
        }
    }
}
