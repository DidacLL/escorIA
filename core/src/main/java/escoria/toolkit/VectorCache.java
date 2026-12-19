package escoria.toolkit;

import escoria.protocol.ApplicationPaths;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Optional Developer Toolkit helper for persisting prepared dense text vectors under
 * {@code <escoria.root>/information/embeddings/}.
 *
 * <p>Each cache file is keyed by both the owner's {@code cacheName} and the active model's
 * {@code modelFingerprint} (filename, byte size, and modification timestamp) so switching
 * embedding models never compares incompatible vector spaces even when dimensions match.
 */
public final class VectorCache {

    private static final ObjectMapper JSON = JsonMapper.builder().build();
    private static final Object LOCK = new Object();

    private VectorCache() {}

    /** Loads cached text-to-vector entries for {@code (cacheName, modelFingerprint)}. */
    public static Map<String, float[]> load(String cacheName, String modelFingerprint) throws IOException {
        synchronized (LOCK) {
            var map = new LinkedHashMap<String, float[]>();
            if (cacheName == null || cacheName.isBlank()) {
                return map;
            }
            Path path = cachePath(cacheName, modelFingerprint);
            if (!Files.isRegularFile(path)) {
                return map;
            }
            var root = JSON.readTree(path.toFile());
            for (var entry : root.properties()) {
                var arr = entry.getValue();
                float[] vec = new float[arr.size()];
                for (int i = 0; i < arr.size(); i++) {
                    vec[i] = (float) arr.get(i).asDouble();
                }
                map.put(entry.getKey(), vec);
            }
            return map;
        }
    }

    /** Persists {@code cache} atomically under {@code (cacheName, modelFingerprint)}. */
    public static void save(String cacheName, String modelFingerprint, Map<String, float[]> cache)
        throws IOException {
        synchronized (LOCK) {
            Path path = cachePath(cacheName, modelFingerprint);
            Files.createDirectories(path.getParent());
            JSON.writeValue(path.toFile(), cache);
        }
    }

    private static Path cachePath(String cacheName, String modelFingerprint) {
        String safeCache = cacheName.strip().replaceAll("[^a-zA-Z0-9._-]", "_");
        String safeModel = modelFingerprint.replaceAll("[^a-zA-Z0-9._-]", "_");
        return ApplicationPaths.INFORMATION.resolve("embeddings").resolve(safeCache + "__" + safeModel + ".json");
    }
}
