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
    private final ObjectMapper values = new ObjectMapper().registerModule(new JavaTimeModule())
            .setVisibility(com.fasterxml.jackson.annotation.PropertyAccessor.GETTER, com.fasterxml.jackson.annotation.JsonAutoDetect.Visibility.NONE)
            .setVisibility(com.fasterxml.jackson.annotation.PropertyAccessor.IS_GETTER, com.fasterxml.jackson.annotation.JsonAutoDetect.Visibility.NONE)
            .setVisibility(com.fasterxml.jackson.annotation.PropertyAccessor.FIELD, com.fasterxml.jackson.annotation.JsonAutoDetect.Visibility.ANY)
            .disable(com.fasterxml.jackson.databind.MapperFeature.USE_ANNOTATIONS);

    RunStore(Path directory) throws IOException {
        this.directory = directory;
    }

    Value save(Run run) throws IOException {
        Files.createDirectories(directory);
        Properties data = new Properties();
        data.setProperty("id", run.id().toString());
        data.setProperty("operation", run.operationClass());
        data.setProperty("state", run.state());
        data.setProperty("parent", run.parentId() == null ? "" : run.parentId().toString());
        data.setProperty("order", Integer.toString(run.invocationOrder()));
        data.setProperty("resumable", Boolean.toString(run.resumable()));
        if (run.failure() != null) data.setProperty("failure", run.failure());
        Value input = new Value(run.inputAvailable(), run.input());
        Path existingFile = file(run.id());
        if (Files.exists(existingFile)) {
            Properties existing = new Properties();
            try (var reader = Files.newBufferedReader(existingFile, StandardCharsets.UTF_8)) { existing.load(reader); }
            for (String key : existing.stringPropertyNames())
                if (key.startsWith("input.")) data.setProperty(key, existing.getProperty(key));
        } else {
            input = writeValue(data, "input", run.input(), run.inputAvailable());
        }
        writeValue(data, "result", run.result(), run.resultAvailable());
        Path temporary = Files.createTempFile(directory, "run-", ".tmp");
        try {
            try (var writer = Files.newBufferedWriter(temporary, StandardCharsets.UTF_8)) { data.store(writer, null); }
            try { Files.move(temporary, file(run.id()), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
            catch (AtomicMoveNotSupportedException ex) { Files.move(temporary, file(run.id()), StandardCopyOption.REPLACE_EXISTING); }
        } finally { Files.deleteIfExists(temporary); }
        return input;
    }

    synchronized List<Run> load() throws IOException {
        if (!Files.isDirectory(directory)) return List.of();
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

    private Value writeValue(Properties data, String name, Object value, boolean available) {
        if (!available) return new Value(false, null);
        if (value == null) {
            data.setProperty(name + ".type", "null");
            return new Value(true, null);
        }
        if (value instanceof Path path) {
            data.setProperty(name + ".type", "path");
            data.setProperty(name + ".value", path.toString());
            return new Value(true, path);
        }
        try {
            String encoded = values.writeValueAsString(value);
            if (value instanceof String || value instanceof Boolean || value instanceof Character
                    || value instanceof Byte || value instanceof Short || value instanceof Integer || value instanceof Long) {
                data.setProperty(name + ".type", value.getClass().getName());
                data.setProperty(name + ".value", encoded);
                return new Value(true, value);
            }
            Object decoded = values.readValue(encoded, value.getClass());
            if (matches(value, decoded, encoded)) {
                data.setProperty(name + ".type", value.getClass().getName());
                data.setProperty(name + ".value", encoded);
                return new Value(true, decoded);
            }
        } catch (Exception ignored) { /* Try Java's built-in serialization where supported. */ }
        try {
            var bytes = new java.io.ByteArrayOutputStream();
            try (var out = new java.io.ObjectOutputStream(bytes)) { out.writeObject(value); }
            byte[] encoded = bytes.toByteArray();
            Object decoded = readSerialized(encoded);
            if (matches(value, decoded)) {
                data.setProperty(name + ".type", value.getClass().getName());
                data.setProperty(name + ".format", "java");
                data.setProperty(name + ".value", java.util.Base64.getEncoder().encodeToString(encoded));
                return new Value(true, decoded);
            }
        } catch (Exception ignored) { /* The original value remains usable during this process. */ }
        return new Value(false, null);
    }
    private static Object readSerialized(byte[] bytes) throws IOException, ClassNotFoundException {
        try (var input = new java.io.ObjectInputStream(new java.io.ByteArrayInputStream(bytes)) {
            @Override protected Class<?> resolveClass(java.io.ObjectStreamClass description) throws IOException, ClassNotFoundException {
                try { return Class.forName(description.getName(), false, Thread.currentThread().getContextClassLoader()); }
                catch (ClassNotFoundException ex) { return super.resolveClass(description); }
            }
        }) { return input.readObject(); }
    }
    boolean matches(Object left, Object right) { return matches(left, right, null); }

    private boolean matches(Object left, Object right, String encoded) {
        if (left == null || right == null) return left == right;
        if (left instanceof Path && right instanceof Path) return left.equals(right);
        if (left.getClass() != right.getClass()) return false;
        if (left.getClass().isArray() || left instanceof java.util.Collection<?> || left instanceof java.util.Map<?, ?>
                || left.getClass().getName().startsWith("java.")) return java.util.Objects.deepEquals(left, right);
        // An untyped field does not say which Java type to restore.
        for (Class<?> type = left.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
            for (var field : type.getDeclaredFields()) {
                if (java.lang.reflect.Modifier.isStatic(field.getModifiers()) || field.isSynthetic()) continue;
                if (field.getType() == Object.class) return false;
                if ((java.util.Collection.class.isAssignableFrom(field.getType()) || java.util.Map.class.isAssignableFrom(field.getType()))
                        && field.getGenericType() instanceof Class<?>) return false;
            }
        }
        try {
            var original = encoded == null ? values.valueToTree(left) : values.readTree(encoded);
            return original.equals(values.valueToTree(right));
        } catch (IOException | IllegalArgumentException ex) { return false; }
    }
    private Value readValue(Properties data, String name) {
        String type = data.getProperty(name + ".type");
        if (type == null) return new Value(false, null);
        if (type.equals("null")) return new Value(true, null);
        if (type.equals("path")) return new Value(true, Path.of(data.getProperty(name + ".value")));
        try {
            if ("java".equals(data.getProperty(name + ".format")))
                return new Value(true, readSerialized(java.util.Base64.getDecoder().decode(data.getProperty(name + ".value"))));
            Class<?> clazz = Class.forName(type, true, Thread.currentThread().getContextClassLoader());
            return new Value(true, values.readValue(data.getProperty(name + ".value"), clazz));
        } catch (Exception ignored) { return new Value(false, null); }
    }

    record Value(boolean available, Object value) {}
}
