package escoria.toolkit;

import escoria.protocol.ApplicationPaths;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.json.JsonMapper;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Human-readable, Dashboard-inspectable file persistence for Operations and Routines.
 *
 * <p>Stores named UTF-8 text, line lists, key-value properties, and structured JSON documents
 * under {@link ApplicationPaths#INFORMATION} (or a custom root directory) using a two-level
 * {@code <root>/<namespace>/<name><extension>} layout.
 *
 * <p>All reads and writes are coordinated per target path via {@link ReentrantReadWriteLock},
 * writes replace target files atomically through sibling temporary files, and I/O errors are
 * surfaced as {@link UncheckedIOException} so callers inside {@code Operation} and compiled
 * {@code Routine} bodies do not require checked exception boilerplate.
 */
public final class RetainedInformation {

    private static final Pattern PORTABLE_SEGMENT =
            Pattern.compile("[A-Za-z0-9][A-Za-z0-9_-]{0,119}");

    private static final Pattern WINDOWS_RESERVED_DEVICE_NAME =
            Pattern.compile("^(?:CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9])$", Pattern.CASE_INSENSITIVE);

    private static final Comparator<String> ENTRY_KEY_ORDER =
            String.CASE_INSENSITIVE_ORDER.thenComparing(Comparator.naturalOrder());

    private static final ConcurrentHashMap<Path, ReentrantReadWriteLock> LOCKS =
            new ConcurrentHashMap<>();

    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .build();

    private final Path root;

    /**
     * Supported human-readable file formats managed under {@link RetainedInformation}.
     */
    public enum Format {
        /** Plain UTF-8 text or line-oriented files ({@code .txt}). */
        TEXT(".txt"),
        /** Structured UTF-8 JSON documents ({@code .json}). */
        JSON(".json"),
        /** UTF-8 key-value properties files ({@code .properties}). */
        PROPERTIES(".properties");

        private final String extension;

        Format(String extension) {
            this.extension = extension;
        }

        /**
         * Returns the filename extension associated with this format, including the leading dot.
         *
         * @return format file extension (for example {@code ".json"})
         */
        public String extension() {
            return extension;
        }
    }

    /**
     * Creates a store backed by {@link ApplicationPaths#INFORMATION}.
     */
    public RetainedInformation() {
        this(ApplicationPaths.INFORMATION);
    }

    /**
     * Creates a store backed by an explicit root directory.
     *
     * @param root base directory under which namespaced files are stored
     */
    public RetainedInformation(Path root) {
        this.root = Objects.requireNonNull(root, "Root directory must not be null.");
    }

    /**
     * Resolves and normalizes the target file path for a namespace, name, and format.
     *
     * @param format file format
     * @param namespace portable single-segment directory name ({@code [A-Za-z0-9][A-Za-z0-9_-]{0,119}})
     * @param name portable single-segment file stem ({@code [A-Za-z0-9][A-Za-z0-9_-]{0,119}})
     * @return normalized absolute target path
     * @throws IllegalArgumentException if {@code namespace} or {@code name} is not a valid portable segment
     */
    public Path pathOf(Format format, String namespace, String name) {
        Objects.requireNonNull(format, "Format must not be null.");
        return root.resolve(segment(namespace, "namespace"))
                .resolve(segment(name, "name") + format.extension())
                .toAbsolutePath()
                .normalize();
    }

    // -------------------------------------------------------------------------
    // Text & Line Operations (.txt, UTF-8)
    // -------------------------------------------------------------------------

    /**
     * Reads a UTF-8 text file if present.
     *
     * @param namespace portable namespace segment
     * @param name portable entry name segment
     * @return the file contents when present, or {@link Optional#empty()} when absent
     * @throws IllegalArgumentException if {@code namespace} or {@code name} is invalid
     * @throws UncheckedIOException if reading fails
     */
    public Optional<String> findText(String namespace, String name) {
        Path target = pathOf(Format.TEXT, namespace, name);
        var readLock = lockFor(target).readLock();
        readLock.lock();
        try {
            return readTextIfPresent(target);
        } finally {
            readLock.unlock();
        }
    }

    /**
     * Reads a UTF-8 text file, returning {@code defaultValue} when the file does not exist.
     *
     * @param namespace portable namespace segment
     * @param name portable entry name segment
     * @param defaultValue fallback value returned when the file is absent
     * @return the stored text, or {@code defaultValue} if absent
     * @throws IllegalArgumentException if {@code namespace} or {@code name} is invalid
     * @throws UncheckedIOException if reading fails
     */
    public String readText(String namespace, String name, String defaultValue) {
        return findText(namespace, name).orElse(defaultValue);
    }

    /**
     * Atomically writes UTF-8 text content to a named {@code .txt} file.
     *
     * @param namespace portable namespace segment
     * @param name portable entry name segment
     * @param content non-null text content to store
     * @throws IllegalArgumentException if {@code namespace} or {@code name} is invalid
     * @throws UncheckedIOException if writing fails
     */
    public void writeText(String namespace, String name, String content) {
        Path target = pathOf(Format.TEXT, namespace, name);
        Objects.requireNonNull(content, "Text content must not be null.");

        var writeLock = lockFor(target).writeLock();
        writeLock.lock();
        try {
            writeUtf8Atomically(target, content);
        } finally {
            writeLock.unlock();
        }
    }

    /**
     * Atomically reads, transforms, and persists UTF-8 text content under the target write lock.
     *
     * <p>When the target file does not exist, {@code updater} receives {@code ""}.
     *
     * @param namespace portable namespace segment
     * @param name portable entry name segment
     * @param updater function computing the replacement text (must return non-null)
     * @return the persisted text content
     * @throws IllegalArgumentException if {@code namespace} or {@code name} is invalid
     * @throws UncheckedIOException if reading or writing fails
     */
    public String updateText(String namespace, String name, UnaryOperator<String> updater) {
        Path target = pathOf(Format.TEXT, namespace, name);
        Objects.requireNonNull(updater, "Text updater must not be null.");

        var writeLock = lockFor(target).writeLock();
        writeLock.lock();
        try {
            String current = readTextIfPresent(target).orElse("");
            String updated = Objects.requireNonNull(
                    updater.apply(current), "Updated text content must not be null.");
            writeUtf8Atomically(target, updated);
            return updated;
        } finally {
            writeLock.unlock();
        }
    }

    /**
     * Reads all UTF-8 lines from a named {@code .txt} file.
     *
     * @param namespace portable namespace segment
     * @param name portable entry name segment
     * @return unmodifiable list of lines, or an empty list if the file is absent
     * @throws IllegalArgumentException if {@code namespace} or {@code name} is invalid
     * @throws UncheckedIOException if reading fails
     */
    public List<String> readLines(String namespace, String name) {
        Path target = pathOf(Format.TEXT, namespace, name);
        var readLock = lockFor(target).readLock();
        readLock.lock();
        try {
            return Collections.unmodifiableList(readLinesIfPresent(target));
        } finally {
            readLock.unlock();
        }
    }

    /**
     * Atomically writes a list of lines to a named {@code .txt} file.
     *
     * <p>Rejects null lists, null elements, and elements containing {@code '\r'} or {@code '\n'}
     * before creating directories or temporary files.
     *
     * @param namespace portable namespace segment
     * @param name portable entry name segment
     * @param lines non-null list of single-line strings
     * @throws IllegalArgumentException if {@code namespace}, {@code name}, or any line is invalid
     * @throws UncheckedIOException if writing fails
     */
    public void writeLines(String namespace, String name, List<String> lines) {
        Path target = pathOf(Format.TEXT, namespace, name);
        List<String> validated = validateLines(lines);

        var writeLock = lockFor(target).writeLock();
        writeLock.lock();
        try {
            writeLinesAtomically(target, validated);
        } finally {
            writeLock.unlock();
        }
    }

    /**
     * Atomically appends a single line to a named {@code .txt} file.
     *
     * @param namespace portable namespace segment
     * @param name portable entry name segment
     * @param line single-line string without {@code '\r'} or {@code '\n'}
     * @return unmodifiable list containing all lines after the append
     * @throws IllegalArgumentException if {@code namespace}, {@code name}, or {@code line} is invalid
     * @throws UncheckedIOException if reading or writing fails
     */
    public List<String> appendLine(String namespace, String name, String line) {
        Path target = pathOf(Format.TEXT, namespace, name);
        validateLine(line);

        var writeLock = lockFor(target).writeLock();
        writeLock.lock();
        try {
            List<String> updated = readLinesIfPresent(target);
            updated.add(line);
            writeLinesAtomically(target, updated);
            return Collections.unmodifiableList(updated);
        } finally {
            writeLock.unlock();
        }
    }

    /**
     * Atomically reads, transforms, and persists lines under the target write lock.
     *
     * <p>The {@code updater} receives a mutable {@link ArrayList} (empty when the file is absent).
     * The returned list is validated before creating directories or temporary files.
     *
     * @param namespace portable namespace segment
     * @param name portable entry name segment
     * @param updater function computing the replacement lines
     * @return unmodifiable list containing the persisted lines
     * @throws IllegalArgumentException if {@code namespace}, {@code name}, or any returned line is invalid
     * @throws UncheckedIOException if reading or writing fails
     */
    public List<String> updateLines(String namespace, String name, UnaryOperator<List<String>> updater) {
        Path target = pathOf(Format.TEXT, namespace, name);
        Objects.requireNonNull(updater, "Lines updater must not be null.");

        var writeLock = lockFor(target).writeLock();
        writeLock.lock();
        try {
            List<String> current = readLinesIfPresent(target);
            List<String> validated = validateLines(updater.apply(current));
            writeLinesAtomically(target, validated);
            return Collections.unmodifiableList(validated);
        } finally {
            writeLock.unlock();
        }
    }

    // -------------------------------------------------------------------------
    // Key-Value Entry Operations (.properties, UTF-8)
    // -------------------------------------------------------------------------

    /**
     * Reads all key-value entries from a UTF-8 {@code .properties} file.
     *
     * <p>Keys are ordered deterministically using {@link String#CASE_INSENSITIVE_ORDER} followed
     * by {@link Comparator#naturalOrder()}.
     *
     * @param namespace portable namespace segment
     * @param name portable entry name segment
     * @return unmodifiable ordered map of entries, or an empty map if the file is absent
     * @throws IllegalArgumentException if {@code namespace}, {@code name}, or file content is invalid
     * @throws UncheckedIOException if reading fails
     */
    public Map<String, String> readEntries(String namespace, String name) {
        Path target = pathOf(Format.PROPERTIES, namespace, name);
        var readLock = lockFor(target).readLock();
        readLock.lock();
        try {
            Map<String, String> entries = readEntriesIfPresent(target);
            return entries.isEmpty() ? Map.of() : Collections.unmodifiableMap(entries);
        } finally {
            readLock.unlock();
        }
    }

    /**
     * Reads a single property value from a UTF-8 {@code .properties} file.
     *
     * @param namespace portable namespace segment
     * @param name portable entry name segment
     * @param key non-null, non-blank property key
     * @return property value if the file and key exist, otherwise {@link Optional#empty()}
     * @throws IllegalArgumentException if {@code namespace}, {@code name}, {@code key}, or file content is invalid
     * @throws UncheckedIOException if reading fails
     */
    public Optional<String> getEntry(String namespace, String name, String key) {
        Path target = pathOf(Format.PROPERTIES, namespace, name);
        validatePropertyKey(key);

        var readLock = lockFor(target).readLock();
        readLock.lock();
        try {
            Map<String, String> entries = readEntriesIfPresent(target);
            return Optional.ofNullable(entries.get(key));
        } finally {
            readLock.unlock();
        }
    }

    /**
     * Atomically writes key-value entries to a UTF-8 {@code .properties} file.
     *
     * @param namespace portable namespace segment
     * @param name portable entry name segment
     * @param entries non-null map with non-null, non-blank keys and non-null values
     * @throws IllegalArgumentException if {@code namespace}, {@code name}, or any key/value is invalid
     * @throws UncheckedIOException if writing fails
     */
    public void writeEntries(String namespace, String name, Map<String, String> entries) {
        Path target = pathOf(Format.PROPERTIES, namespace, name);
        Map<String, String> validated = validateAndOrderEntries(entries);

        var writeLock = lockFor(target).writeLock();
        writeLock.lock();
        try {
            writeEntriesAtomically(target, validated);
        } finally {
            writeLock.unlock();
        }
    }

    /**
     * Atomically inserts or updates a single key-value entry in a UTF-8 {@code .properties} file.
     *
     * @param namespace portable namespace segment
     * @param name portable entry name segment
     * @param key non-null, non-blank property key
     * @param value non-null property value
     * @throws IllegalArgumentException if {@code namespace}, {@code name}, {@code key}, or {@code value} is invalid
     * @throws UncheckedIOException if reading or writing fails
     */
    public void putEntry(String namespace, String name, String key, String value) {
        Path target = pathOf(Format.PROPERTIES, namespace, name);
        validatePropertyEntry(key, value);

        var writeLock = lockFor(target).writeLock();
        writeLock.lock();
        try {
            Map<String, String> updated = readEntriesIfPresent(target);
            updated.put(key, value);
            writeEntriesAtomically(target, validateAndOrderEntries(updated));
        } finally {
            writeLock.unlock();
        }
    }

    /**
     * Atomically reads, transforms, and persists entries in a UTF-8 {@code .properties} file.
     *
     * <p>The {@code updater} receives a mutable {@link LinkedHashMap} ordered by
     * {@link String#CASE_INSENSITIVE_ORDER} then {@link Comparator#naturalOrder()}. Returned
     * entries are validated and sorted before creating directories or temporary files.
     *
     * @param namespace portable namespace segment
     * @param name portable entry name segment
     * @param updater function computing the replacement entries
     * @return unmodifiable ordered map containing the persisted entries
     * @throws IllegalArgumentException if {@code namespace}, {@code name}, or any returned key/value is invalid
     * @throws UncheckedIOException if reading or writing fails
     */
    public Map<String, String> updateEntries(
            String namespace,
            String name,
            UnaryOperator<Map<String, String>> updater) {
        Path target = pathOf(Format.PROPERTIES, namespace, name);
        Objects.requireNonNull(updater, "Entries updater must not be null.");

        var writeLock = lockFor(target).writeLock();
        writeLock.lock();
        try {
            Map<String, String> current = readEntriesIfPresent(target);
            Map<String, String> validated = validateAndOrderEntries(updater.apply(current));
            writeEntriesAtomically(target, validated);
            return Collections.unmodifiableMap(validated);
        } finally {
            writeLock.unlock();
        }
    }

    // -------------------------------------------------------------------------
    // Structured JSON Operations (.json, UTF-8)
    // -------------------------------------------------------------------------

    /**
     * Reads a JSON document as an instance of {@code type} if present.
     *
     * <p>Returns {@link Optional#empty()} when the file does not exist or contains literal JSON
     * {@code null}.
     *
     * @param <T> target value type
     * @param namespace portable namespace segment
     * @param name portable entry name segment
     * @param type non-null target class
     * @return parsed value if present and non-null, otherwise {@link Optional#empty()}
     * @throws IllegalArgumentException if {@code namespace}, {@code name}, or JSON content is invalid
     * @throws UncheckedIOException if reading fails
     */
    public <T> Optional<T> findJson(String namespace, String name, Class<T> type) {
        Path target = pathOf(Format.JSON, namespace, name);
        Objects.requireNonNull(type, "Target type must not be null.");

        var readLock = lockFor(target).readLock();
        readLock.lock();
        try {
            return readJsonIfPresent(target, type);
        } finally {
            readLock.unlock();
        }
    }

    /**
     * Reads a JSON document as an instance of {@code type}, returning {@code defaultValue} when the
     * file is absent or contains literal JSON {@code null}.
     *
     * @param <T> target value type
     * @param namespace portable namespace segment
     * @param name portable entry name segment
     * @param type non-null target class
     * @param defaultValue fallback value returned when absent or JSON {@code null}
     * @return parsed value or {@code defaultValue}
     * @throws IllegalArgumentException if {@code namespace}, {@code name}, or JSON content is invalid
     * @throws UncheckedIOException if reading fails
     */
    public <T> T readJson(String namespace, String name, Class<T> type, T defaultValue) {
        return findJson(namespace, name, type).orElse(defaultValue);
    }

    /**
     * Atomically writes a value as pretty-printed UTF-8 JSON.
     *
     * @param <T> value type
     * @param namespace portable namespace segment
     * @param name portable entry name segment
     * @param value non-null value to serialize
     * @throws IllegalArgumentException if {@code namespace}, {@code name}, or serialization fails
     * @throws UncheckedIOException if writing fails
     */
    public <T> void writeJson(String namespace, String name, T value) {
        Path target = pathOf(Format.JSON, namespace, name);
        Objects.requireNonNull(value, "JSON value must not be null.");
        String json = toPrettyJson(value, target);

        var writeLock = lockFor(target).writeLock();
        writeLock.lock();
        try {
            writeUtf8Atomically(target, json);
        } finally {
            writeLock.unlock();
        }
    }

    /**
     * Atomically reads, transforms, and persists a JSON document under the target write lock.
     *
     * @param <T> value type
     * @param namespace portable namespace segment
     * @param name portable entry name segment
     * @param type non-null target class
     * @param updater function computing the non-null replacement value from the current optional value
     * @return the persisted value
     * @throws IllegalArgumentException if {@code namespace}, {@code name}, or JSON serialization/deserialization fails
     * @throws UncheckedIOException if reading or writing fails
     */
    public <T> T updateJson(
            String namespace,
            String name,
            Class<T> type,
            Function<Optional<T>, T> updater) {
        Path target = pathOf(Format.JSON, namespace, name);
        Objects.requireNonNull(type, "Target type must not be null.");
        Objects.requireNonNull(updater, "JSON updater must not be null.");

        var writeLock = lockFor(target).writeLock();
        writeLock.lock();
        try {
            Optional<T> current = readJsonIfPresent(target, type);
            T updated = Objects.requireNonNull(
                    updater.apply(current), "Updated JSON value must not be null.");
            String json = toPrettyJson(updated, target);
            writeUtf8Atomically(target, json);
            return updated;
        } finally {
            writeLock.unlock();
        }
    }

    /**
     * Reads a JSON array document as an unmodifiable list of {@code elementType}.
     *
     * <p>Returns {@link List#of()} when the file does not exist or contains literal JSON {@code null}.
     *
     * @param <T> element type
     * @param namespace portable namespace segment
     * @param name portable entry name segment
     * @param elementType non-null element class
     * @return unmodifiable list of deserialized elements
     * @throws IllegalArgumentException if {@code namespace}, {@code name}, or JSON content is invalid
     * @throws UncheckedIOException if reading fails
     */
    public <T> List<T> readJsonList(String namespace, String name, Class<T> elementType) {
        Path target = pathOf(Format.JSON, namespace, name);
        Objects.requireNonNull(elementType, "Element type must not be null.");

        var readLock = lockFor(target).readLock();
        readLock.lock();
        try {
            List<T> items = readJsonListIfPresent(target, elementType);
            return items.isEmpty() ? List.of() : Collections.unmodifiableList(items);
        } finally {
            readLock.unlock();
        }
    }

    /**
     * Atomically writes a list as a pretty-printed UTF-8 JSON array.
     *
     * @param <T> element type
     * @param namespace portable namespace segment
     * @param name portable entry name segment
     * @param items non-null list to serialize
     * @throws IllegalArgumentException if {@code namespace}, {@code name}, or serialization fails
     * @throws UncheckedIOException if writing fails
     */
    public <T> void writeJsonList(String namespace, String name, List<T> items) {
        Path target = pathOf(Format.JSON, namespace, name);
        Objects.requireNonNull(items, "JSON list must not be null.");
        String json = toPrettyJson(items, target);

        var writeLock = lockFor(target).writeLock();
        writeLock.lock();
        try {
            writeUtf8Atomically(target, json);
        } finally {
            writeLock.unlock();
        }
    }

    /**
     * Atomically appends an item to a JSON array file.
     *
     * @param <T> element type
     * @param namespace portable namespace segment
     * @param name portable entry name segment
     * @param elementType non-null element class
     * @param item item to append
     * @return unmodifiable list containing all elements after the append
     * @throws IllegalArgumentException if {@code namespace}, {@code name}, or JSON serialization/deserialization fails
     * @throws UncheckedIOException if reading or writing fails
     */
    public <T> List<T> appendJsonList(
            String namespace,
            String name,
            Class<T> elementType,
            T item) {
        Path target = pathOf(Format.JSON, namespace, name);
        Objects.requireNonNull(elementType, "Element type must not be null.");

        var writeLock = lockFor(target).writeLock();
        writeLock.lock();
        try {
            List<T> updated = readJsonListIfPresent(target, elementType);
            updated.add(item);
            String json = toPrettyJson(updated, target);
            writeUtf8Atomically(target, json);
            return Collections.unmodifiableList(updated);
        } finally {
            writeLock.unlock();
        }
    }

    /**
     * Atomically reads, transforms, and persists a JSON array file under the target write lock.
     *
     * <p>The {@code updater} receives a mutable {@link ArrayList} (empty when the file is absent or
     * contains literal JSON {@code null}).
     *
     * @param <T> element type
     * @param namespace portable namespace segment
     * @param name portable entry name segment
     * @param elementType non-null element class
     * @param updater function computing the non-null replacement list
     * @return unmodifiable list containing the persisted elements
     * @throws IllegalArgumentException if {@code namespace}, {@code name}, or JSON serialization/deserialization fails
     * @throws UncheckedIOException if reading or writing fails
     */
    public <T> List<T> updateJsonList(
            String namespace,
            String name,
            Class<T> elementType,
            UnaryOperator<List<T>> updater) {
        Path target = pathOf(Format.JSON, namespace, name);
        Objects.requireNonNull(elementType, "Element type must not be null.");
        Objects.requireNonNull(updater, "JSON list updater must not be null.");

        var writeLock = lockFor(target).writeLock();
        writeLock.lock();
        try {
            List<T> current = readJsonListIfPresent(target, elementType);
            List<T> updated = Objects.requireNonNull(
                    updater.apply(current), "Updated JSON list must not be null.");
            List<T> copy = new ArrayList<>(updated);
            String json = toPrettyJson(copy, target);
            writeUtf8Atomically(target, json);
            return Collections.unmodifiableList(copy);
        } finally {
            writeLock.unlock();
        }
    }

    /**
     * Reads a JSON object document as an insertion-ordered unmodifiable map with {@code valueType} values.
     *
     * <p>Returns {@link Map#of()} when the file does not exist or contains literal JSON {@code null}.
     *
     * @param <T> value type
     * @param namespace portable namespace segment
     * @param name portable entry name segment
     * @param valueType non-null map value class
     * @return unmodifiable insertion-ordered map of deserialized entries
     * @throws IllegalArgumentException if {@code namespace}, {@code name}, or JSON content is invalid
     * @throws UncheckedIOException if reading fails
     */
    public <T> Map<String, T> readJsonMap(String namespace, String name, Class<T> valueType) {
        Path target = pathOf(Format.JSON, namespace, name);
        Objects.requireNonNull(valueType, "Value type must not be null.");

        var readLock = lockFor(target).readLock();
        readLock.lock();
        try {
            Map<String, T> entries = readJsonMapIfPresent(target, valueType);
            return entries.isEmpty() ? Map.of() : Collections.unmodifiableMap(entries);
        } finally {
            readLock.unlock();
        }
    }

    /**
     * Atomically writes a string-keyed map as a pretty-printed UTF-8 JSON object.
     *
     * @param <T> value type
     * @param namespace portable namespace segment
     * @param name portable entry name segment
     * @param entries non-null map to serialize
     * @throws IllegalArgumentException if {@code namespace}, {@code name}, or serialization fails
     * @throws UncheckedIOException if writing fails
     */
    public <T> void writeJsonMap(String namespace, String name, Map<String, T> entries) {
        Path target = pathOf(Format.JSON, namespace, name);
        Objects.requireNonNull(entries, "JSON map must not be null.");
        String json = toPrettyJson(validateJsonMap(entries), target);

        var writeLock = lockFor(target).writeLock();
        writeLock.lock();
        try {
            writeUtf8Atomically(target, json);
        } finally {
            writeLock.unlock();
        }
    }

    /**
     * Atomically reads, transforms, and persists a JSON object map under the target write lock.
     *
     * <p>The {@code updater} receives a mutable {@link LinkedHashMap} preserving insertion order
     * (empty when the file is absent or contains literal JSON {@code null}).
     *
     * @param <T> value type
     * @param namespace portable namespace segment
     * @param name portable entry name segment
     * @param valueType non-null map value class
     * @param updater function computing the non-null replacement map
     * @return unmodifiable insertion-ordered map containing the persisted entries
     * @throws IllegalArgumentException if {@code namespace}, {@code name}, or JSON serialization/deserialization fails
     * @throws UncheckedIOException if reading or writing fails
     */
    public <T> Map<String, T> updateJsonMap(
            String namespace,
            String name,
            Class<T> valueType,
            UnaryOperator<Map<String, T>> updater) {
        Path target = pathOf(Format.JSON, namespace, name);
        Objects.requireNonNull(valueType, "Value type must not be null.");
        Objects.requireNonNull(updater, "JSON map updater must not be null.");

        var writeLock = lockFor(target).writeLock();
        writeLock.lock();
        try {
            Map<String, T> current = readJsonMapIfPresent(target, valueType);
            Map<String, T> updated = Objects.requireNonNull(
                    updater.apply(current), "Updated JSON map must not be null.");
            Map<String, T> copy = validateJsonMap(updated);
            String json = toPrettyJson(copy, target);
            writeUtf8Atomically(target, json);
            return Collections.unmodifiableMap(copy);
        } finally {
            writeLock.unlock();
        }
    }

    // -------------------------------------------------------------------------
    // Lifecycle Operations
    // -------------------------------------------------------------------------

    /**
     * Checks whether a retained file exists on disk for the given format, namespace, and name.
     *
     * <p>Returns {@code false} when {@code namespace} or {@code name} is {@code null} or blank.
     * Throws {@link IllegalArgumentException} when {@code format} is {@code null} or a non-blank
     * segment violates the portable segment rule.
     *
     * @param format file format (must not be {@code null})
     * @param namespace namespace segment
     * @param name entry name segment
     * @return {@code true} if the target regular file exists
     * @throws IllegalArgumentException if {@code format} is {@code null} or a non-blank segment is invalid
     */
    public boolean exists(Format format, String namespace, String name) {
        if (format == null) {
            throw new IllegalArgumentException("Format must not be null.");
        }
        if (namespace == null || namespace.isBlank() || name == null || name.isBlank()) {
            return false;
        }
        Path target = pathOf(format, namespace, name);
        var readLock = lockFor(target).readLock();
        readLock.lock();
        try {
            return Files.isRegularFile(target);
        } finally {
            readLock.unlock();
        }
    }

    /**
     * Deletes a retained file if present under the target path's write lock.
     *
     * @param format file format
     * @param namespace portable namespace segment
     * @param name portable entry name segment
     * @return {@code true} if a file existed and was deleted
     * @throws IllegalArgumentException if {@code namespace} or {@code name} is invalid
     * @throws UncheckedIOException if deletion fails
     */
    public boolean delete(Format format, String namespace, String name) {
        Path target = pathOf(format, namespace, name);
        var writeLock = lockFor(target).writeLock();
        writeLock.lock();
        try {
            return Files.deleteIfExists(target);
        } catch (IOException failure) {
            throw new UncheckedIOException("Failed to delete retained information: " + target, failure);
        } finally {
            writeLock.unlock();
        }
    }

    /**
     * Lists all valid entry names stored under {@code namespace} for the given {@code format}.
     *
     * @param format file format
     * @param namespace portable namespace segment
     * @return sorted unmodifiable list of entry names (without extension), or an empty list if the
     *     namespace directory does not exist
     * @throws IllegalArgumentException if {@code namespace} is invalid
     * @throws UncheckedIOException if listing the directory fails
     */
    public List<String> list(Format format, String namespace) {
        Objects.requireNonNull(format, "Format must not be null.");
        Path dir = root.resolve(segment(namespace, "namespace")).toAbsolutePath().normalize();
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        String ext = format.extension();
        try (Stream<Path> entries = Files.list(dir)) {
            return entries
                    .filter(Files::isRegularFile)
                    .map(path -> path.getFileName().toString())
                    .filter(fileName -> fileName.endsWith(ext))
                    .map(fileName -> fileName.substring(0, fileName.length() - ext.length()))
                    .filter(RetainedInformation::isValidSegment)
                    .sorted()
                    .toList();
        } catch (IOException failure) {
            throw new UncheckedIOException("Failed to list retained information in: " + dir, failure);
        }
    }

    // -------------------------------------------------------------------------
    // Internal Helpers
    // -------------------------------------------------------------------------

    private static Optional<String> readTextIfPresent(Path target) {
        try {
            return Optional.of(Files.readString(target, StandardCharsets.UTF_8));
        } catch (NoSuchFileException missing) {
            return Optional.empty();
        } catch (IOException failure) {
            throw new UncheckedIOException("Failed to read text information: " + target, failure);
        }
    }

    private static List<String> readLinesIfPresent(Path target) {
        try {
            return new ArrayList<>(Files.readAllLines(target, StandardCharsets.UTF_8));
        } catch (NoSuchFileException missing) {
            return new ArrayList<>();
        } catch (IOException failure) {
            throw new UncheckedIOException("Failed to read line information: " + target, failure);
        }
    }

    private static Map<String, String> readEntriesIfPresent(Path target) {
        var props = new Properties();
        try (var reader = Files.newBufferedReader(target, StandardCharsets.UTF_8)) {
            props.load(reader);
        } catch (NoSuchFileException missing) {
            return new LinkedHashMap<>();
        } catch (IOException failure) {
            throw new UncheckedIOException("Failed to read properties information: " + target, failure);
        }

        var ordered = new LinkedHashMap<String, String>();
        props.stringPropertyNames().stream()
                .sorted(ENTRY_KEY_ORDER)
                .forEach(key -> ordered.put(key, props.getProperty(key, "")));
        return ordered;
    }

    private static <T> Optional<T> readJsonIfPresent(Path target, Class<T> type) {
        Optional<String> raw = readTextIfPresent(target);
        if (raw.isEmpty()) {
            return Optional.empty();
        }
        try {
            return Optional.ofNullable(JSON.readValue(raw.get(), type));
        } catch (JacksonException failure) {
            throw new IllegalArgumentException("Invalid JSON information in " + target + ": " + failure.getMessage(), failure);
        }
    }

    private static <T> List<T> readJsonListIfPresent(Path target, Class<T> elementType) {
        Optional<String> raw = readTextIfPresent(target);
        if (raw.isEmpty()) {
            return new ArrayList<>();
        }
        try {
            JavaType listType = JSON.getTypeFactory().constructCollectionType(List.class, elementType);
            List<T> parsed = JSON.readValue(raw.get(), listType);
            return parsed == null ? new ArrayList<>() : new ArrayList<>(parsed);
        } catch (JacksonException failure) {
            throw new IllegalArgumentException("Invalid JSON list in " + target + ": " + failure.getMessage(), failure);
        }
    }

    private static <T> Map<String, T> readJsonMapIfPresent(Path target, Class<T> valueType) {
        Optional<String> raw = readTextIfPresent(target);
        if (raw.isEmpty()) {
            return new LinkedHashMap<>();
        }
        try {
            JavaType mapType = JSON.getTypeFactory().constructMapType(LinkedHashMap.class, String.class, valueType);
            Map<String, T> parsed = JSON.readValue(raw.get(), mapType);
            return parsed == null ? new LinkedHashMap<>() : new LinkedHashMap<>(parsed);
        } catch (JacksonException failure) {
            throw new IllegalArgumentException("Invalid JSON map in " + target + ": " + failure.getMessage(), failure);
        }
    }

    private static String toPrettyJson(Object value, Path target) {
        try {
            String formatted = JSON.writerWithDefaultPrettyPrinter().writeValueAsString(value);
            return formatted.endsWith("\n") ? formatted : formatted + "\n";
        } catch (JacksonException failure) {
            throw new IllegalArgumentException("Cannot serialize JSON information for " + target + ": " + failure.getMessage(), failure);
        }
    }

    @FunctionalInterface
    private interface TempFileWriter {
        void write(Path temporary) throws IOException;
    }

    private static void writeAtomically(Path target, String errorPrefix, TempFileWriter writer) {
        try {
            Files.createDirectories(target.getParent());
            Path temporary = Files.createTempFile(target.getParent(), "info-", ".tmp");
            Throwable primary = null;
            try {
                writer.write(temporary);
                moveReplacing(temporary, target);
            } catch (Throwable failure) {
                primary = failure;
                throw failure;
            } finally {
                try {
                    Files.deleteIfExists(temporary);
                } catch (IOException cleanupFailure) {
                    if (primary != null) {
                        primary.addSuppressed(cleanupFailure);
                    } else {
                        throw cleanupFailure;
                    }
                }
            }
        } catch (IOException failure) {
            throw new UncheckedIOException(errorPrefix + target, failure);
        }
    }

    private static void writeUtf8Atomically(Path target, String content) {
        writeAtomically(target, "Failed to write retained information: ",
                temporary -> Files.writeString(temporary, content, StandardCharsets.UTF_8));
    }

    private static void writeLinesAtomically(Path target, List<String> lines) {
        writeAtomically(target, "Failed to write line information: ", temporary -> {
            try (BufferedWriter writer = Files.newBufferedWriter(temporary, StandardCharsets.UTF_8)) {
                for (String line : lines) {
                    writer.write(line);
                    writer.write('\n');
                }
            }
        });
    }

    private static void writeEntriesAtomically(Path target, Map<String, String> entries) {
        writeAtomically(target, "Failed to write properties information: ", temporary -> {
            try (BufferedWriter writer = Files.newBufferedWriter(temporary, StandardCharsets.UTF_8)) {
                for (var entry : entries.entrySet()) {
                    writer.write(escapeProperty(entry.getKey(), true));
                    writer.write('=');
                    writer.write(escapeProperty(entry.getValue(), false));
                    writer.write('\n');
                }
            }
        });
    }

    private static String escapeProperty(String text, boolean escapeKey) {
        var out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
                case ' ' -> {
                    if (escapeKey || i == 0) {
                        out.append('\\');
                    }
                    out.append(' ');
                }
                case '\\' -> out.append("\\\\");
                case '\t' -> out.append("\\t");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\f' -> out.append("\\f");
                case '=', ':', '#', '!' -> {
                    out.append('\\');
                    out.append(c);
                }
                default -> {
                    if (c < 0x20 || c == 0x7f) {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        return out.toString();
    }

    private static void moveReplacing(Path temporary, Path target) throws IOException {
        try {
            Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException unsupported) {
            Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static ReentrantReadWriteLock lockFor(Path target) {
        return LOCKS.computeIfAbsent(target, ignored -> new ReentrantReadWriteLock());
    }

    private static List<String> validateLines(List<String> lines) {
        Objects.requireNonNull(lines, "Lines list must not be null.");
        List<String> copy = new ArrayList<>(lines.size());
        for (String line : lines) {
            validateLine(line);
            copy.add(line);
        }
        return copy;
    }

    private static void validateLine(String line) {
        if (line == null) {
            throw new IllegalArgumentException("Line must not be null.");
        }
        if (line.indexOf('\n') >= 0 || line.indexOf('\r') >= 0) {
            throw new IllegalArgumentException("Line must not contain line breaks.");
        }
    }

    private static Map<String, String> validateAndOrderEntries(Map<String, String> entries) {
        Objects.requireNonNull(entries, "Entries map must not be null.");
        var validated = new LinkedHashMap<String, String>();
        entries.forEach((key, value) -> {
            validatePropertyEntry(key, value);
            validated.put(key, value);
        });
        var ordered = new LinkedHashMap<String, String>(validated.size());
        validated.keySet().stream()
                .sorted(ENTRY_KEY_ORDER)
                .forEach(key -> ordered.put(key, validated.get(key)));
        return ordered;
    }

    private static void validatePropertyEntry(String key, String value) {
        validatePropertyKey(key);
        if (value == null) {
            throw new IllegalArgumentException("Property value must not be null.");
        }
    }

    private static void validatePropertyKey(String key) {
        if (key == null || key.isBlank()) {
            throw new IllegalArgumentException("Property key must not be null or blank.");
        }
    }

    private static <T> Map<String, T> validateJsonMap(Map<String, T> entries) {
        var copy = new LinkedHashMap<String, T>(entries.size());
        entries.forEach((key, value) -> {
            if (key == null) {
                throw new IllegalArgumentException("JSON map keys must not be null.");
            }
            copy.put(key, value);
        });
        return copy;
    }

    private static String segment(String value, String label) {
        if (!isValidSegment(value)) {
            throw new IllegalArgumentException("Invalid retained information " + label + ": " + value);
        }
        return value;
    }

    private static boolean isValidSegment(String value) {
        return value != null
                && PORTABLE_SEGMENT.matcher(value).matches()
                && !WINDOWS_RESERVED_DEVICE_NAME.matcher(value).matches();
    }
}
