package escoria.operations.knowledge;

import escoria.toolkit.IndexedTextStore;

import java.nio.file.Path;

/** Resolves the owner-selected knowledge area for knowledge Operations and Routines. */
public final class KnowledgeStore {
    private KnowledgeStore() {}

    public static String normalizeArea(String area) {
        return area == null || area.isBlank() ? "personal" : area.strip();
    }

    public static IndexedTextStore open(Path root, String area) {
        return new IndexedTextStore(root, "knowledge", normalizeArea(area));
    }
}
