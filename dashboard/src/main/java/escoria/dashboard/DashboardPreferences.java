package escoria.dashboard;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;
import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;

/** Dashboard-owned presentation preferences, shared by Home and Configuration. */
final class DashboardPreferences {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final Path file;
    private List<CallableTarget> pins = List.of();
    private List<String> bookmarks = List.of();
    private String loadProblem;

    DashboardPreferences(Path applicationData) {
        file = applicationData.resolve("dashboard.json");
        try (var reader = Files.newBufferedReader(file)) {
            var prefs = JSON.readTree(reader);
            if (prefs == null || !prefs.isObject()) throw new IOException("Expected a JSON object.");
            var savedPins = new ArrayList<CallableTarget>();
            for (var row : prefs.path("pins")) {
                var target = new CallableTarget(row.path("operationId").asText(""), row.path("family").asText(""));
                if (!target.empty() && !savedPins.contains(target)) savedPins.add(target);
            }
            pins = List.copyOf(savedPins);
            var savedPaths = new ArrayList<String>();
            for (var path : prefs.path("bookmarks")) {
                if (path.isTextual() && !savedPaths.contains(path.textValue())) savedPaths.add(path.textValue());
            }
            bookmarks = List.copyOf(savedPaths);
        } catch (NoSuchFileException fresh) {
            // The owner starts with no shortcuts or bookmarked information.
        } catch (IOException failure) {
            loadProblem = "Dashboard preferences in " + file + ": " + failure.getMessage();
        }
    }

    String loadProblem() { return loadProblem; }
    List<CallableTarget> pins() { return pins; }
    List<String> bookmarks() { return bookmarks; }

    void setPins(List<CallableTarget> ordered) throws IOException {
        write(ordered, bookmarks);
        pins = List.copyOf(ordered);
    }

    void addBookmark(String path) throws IOException {
        var next = new ArrayList<>(bookmarks);
        if (!next.contains(path)) next.add(path);
        setBookmarks(next);
    }

    void removeBookmark(String path) throws IOException {
        var next = new ArrayList<>(bookmarks);
        if (next.remove(path)) setBookmarks(next);
    }

    private void setBookmarks(List<String> next) throws IOException {
        write(pins, next);
        bookmarks = List.copyOf(next);
    }

    private void write(List<CallableTarget> ordered, List<String> paths) throws IOException {
        // Leave an unreadable owner file intact and explain where it can be corrected.
        if (loadProblem != null) throw new IOException(loadProblem);
        var preferences = JSON.createObjectNode();
        var rows = preferences.putArray("pins");
        for (var target : ordered) rows.add(target.reference());
        var savedPaths = preferences.putArray("bookmarks");
        paths.forEach(savedPaths::add);
        var parent = file.getParent();
        Files.createDirectories(parent);
        var temporary = Files.createTempFile(parent, "dashboard-", ".json");
        try {
            try (var writer = Files.newBufferedWriter(temporary)) {
                JSON.writerWithDefaultPrettyPrinter().writeValue(writer, preferences);
            }
            try {
                Files.move(temporary, file, ATOMIC_MOVE, REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(temporary, file, REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }
}
