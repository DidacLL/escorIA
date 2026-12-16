package org.escoria.core;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.UUID;

/** Stores independent Run records in the owner's application data directory. */
final class RunStore {
    private final Path directory;
    private final ObjectMapper values = new ObjectMapper().registerModule(new JavaTimeModule());

    RunStore(Path directory) throws IOException {
        this.directory = directory;
        Files.createDirectories(directory);
    }

    synchronized void save(Run run) throws IOException {
        Properties data = new Properties();
        data.setProperty("id", run.id().toString());
        data.setProperty("operation", run.operationClass());
        data.setProperty("state", run.state());
        data.setProperty("parent", run.parentId() == null ? "" : run.parentId().toString());
        data.setProperty("order", Integer.toString(run.invocationOrder()));
        data.setProperty("resumable", Boolean.toString(run.resumable()));
        if (run.failure() != null) data.setProperty("failure", run.failure());
        writeValue(data, "input", run.input(), run.inputAvailable());
        writeValue(data, "result", run.result(), run.resultAvailable());
        Path temporary = Files.createTempFile(directory, "run-", ".tmp");
        try {
            try (var writer = Files.newBufferedWriter(temporary, StandardCharsets.UTF_8)) { data.store(writer, null); }
            try { Files.move(temporary, file(run.id()), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
            catch (AtomicMoveNotSupportedException ex) { Files.move(temporary, file(run.id()), StandardCopyOption.REPLACE_EXISTING); }
        } finally { Files.deleteIfExists(temporary); }
    }

    synchronized List<Run> load() throws IOException {
        List<Run> runs = new ArrayList<>();
        try (var files = Files.list(directory)) {
            for (Path path : files.filter(p -> p.getFileName().toString().endsWith(".properties")).toList()) {
                Properties data = new Properties();
                try (var reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) { data.load(reader); }
                Value input = readValue(data, "input"), result = readValue(data, "result");
                String parent = data.getProperty("parent", "");
                runs.add(new Run(UUID.fromString(data.getProperty("id")), data.getProperty("operation"),
                        input.value(), input.available(), data.getProperty("state"), result.value(), result.available(),
                        data.getProperty("failure"), parent.isEmpty() ? null : UUID.fromString(parent),
                        Integer.parseInt(data.getProperty("order", "0")), Boolean.parseBoolean(data.getProperty("resumable"))));
            }
        }
        return runs;
    }

    synchronized void delete(UUID id) throws IOException { Files.deleteIfExists(file(id)); }

    private Path file(UUID id) { return directory.resolve(id + ".properties"); }

    private void writeValue(Properties data, String name, Object value, boolean available) {
        if (!available) return;
        if (value == null) { data.setProperty(name + ".type", "null"); return; }
        try {
            String encoded = values.writeValueAsString(value);
            // Do not claim a retained value unless this runtime can reconstruct it.
            Object decoded = values.readValue(encoded, value.getClass());
            if (!sameValue(value, decoded)) return;
            data.setProperty(name + ".type", value.getClass().getName());
            data.setProperty(name + ".value", encoded);
        } catch (Exception ignored) { /* The original value remains usable during this process. */ }
    }

    boolean matches(Object retained, Object supplied) {
        try { return sameValue(retained, supplied); }
        catch (ReflectiveOperationException ex) { return false; }
    }

    /** Check Java values without requiring DTO authors to implement equals. */
    private static boolean sameValue(Object left, Object right) throws ReflectiveOperationException {
        if (left == null || right == null) return left == right;
        Class<?> type = left.getClass();
        if (type != right.getClass()) return false;
        if (type.isArray()) {
            int length = java.lang.reflect.Array.getLength(left);
            if (length != java.lang.reflect.Array.getLength(right)) return false;
            for (int i = 0; i < length; i++)
                if (!sameValue(java.lang.reflect.Array.get(left, i), java.lang.reflect.Array.get(right, i))) return false;
            return true;
        }
        if (left instanceof List<?> first && right instanceof List<?> second) {
            if (first.size() != second.size()) return false;
            for (int i = 0; i < first.size(); i++) if (!sameValue(first.get(i), second.get(i))) return false;
            return true;
        }
        if (left instanceof java.util.Map<?, ?> first && right instanceof java.util.Map<?, ?> second) {
            if (!first.keySet().equals(second.keySet())) return false;
            for (Object key : first.keySet()) if (!sameValue(first.get(key), second.get(key))) return false;
            return true;
        }
        if (type.getName().startsWith("java.")) return left.equals(right);
        boolean hasFields = false;
        for (Class<?> current = type; current != null && current != Object.class; current = current.getSuperclass()) {
            for (var field : current.getDeclaredFields()) {
                if (java.lang.reflect.Modifier.isStatic(field.getModifiers()) || field.isSynthetic()) continue;
                hasFields = true;
                if (!field.trySetAccessible() || !sameValue(field.get(left), field.get(right))) return false;
            }
        }
        return hasFields || left.equals(right);
    }
    private Value readValue(Properties data, String name) {
        String type = data.getProperty(name + ".type");
        if (type == null) return new Value(false, null);
        if (type.equals("null")) return new Value(true, null);
        try {
            Class<?> clazz = Class.forName(type, true, Thread.currentThread().getContextClassLoader());
            return new Value(true, values.readValue(data.getProperty(name + ".value"), clazz));
        } catch (Exception ignored) { return new Value(false, null); }
    }

    private record Value(boolean available, Object value) {}
}
