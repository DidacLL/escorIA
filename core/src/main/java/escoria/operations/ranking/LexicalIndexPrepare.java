package escoria.operations.ranking;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.protocol.InputHint;
import escoria.core.Operation;
import escoria.toolkit.ComputationalStateStore;
import escoria.toolkit.TextProcessing;

import java.io.IOException;
import java.io.Serializable;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Prepares reusable lexical statistics for a named collection of text items. */
@Describe(title = "Prepare Lexical Index", advanced = true, value = "Pre-indexes a list of texts and saves the index so future keyword searches run instantly.")
public class LexicalIndexPrepare extends Operation<LexicalIndexPrepare.Input, LexicalIndexPrepare.PreparedState> {

    @Describe("Collection name and text items to index for BM25 retrieval.")
    public record Input(
        @Describe(value = "Unique name for the stored lexical index.", inputHint = InputHint.SHORT_TEXT) String collectionName,
        @Describe("Ordered list of texts to index.") List<String> items
    ) {}
    @Describe("Summary of the persisted lexical index.")
    public record PreparedState(
        @Describe("Stored collection name.") String name,
        @Describe("Number of indexed items.") int itemCount,
        @Describe("Artifact kind identifier.") String kind
    ) {}

    public static final String KIND = "lexical";
    public static final ComputationalStateStore.Metadata METADATA =
            new ComputationalStateStore.Metadata("lexical-index-v1", null, null);

    /** Item identity is its zero-based position in the original collection. */
    public record Document(int itemIndex, String text, Map<String, Integer> termFrequencies, int length) implements Serializable {}
    public record Index(List<Document> documents, Map<String, Integer> documentFrequencies,
                        double averageLength) implements Serializable {}

    public LexicalIndexPrepare(Core core) {
        super(core);
    }

    @Override
    protected PreparedState execute(Input input, Consumer<PreparedState> output) {
        if (input == null || input.items() == null) {
            throw new IllegalArgumentException("A named collection of text items is required.");
        }

        // Compute BM25 corpus statistics for the collection.
        List<String> items = new ArrayList<>(input.items());
        var documents = new ArrayList<Document>(items.size());
        var documentFrequencies = new HashMap<String, Integer>();
        double totalLength = 0.0;

        for (int i = 0; i < items.size(); i++) {
            String text = items.get(i);
            if (text == null) {
                throw new IllegalArgumentException("Null text at item " + i);
            }
            var frequencies = TextProcessing.termFrequencies(text);
            int length = frequencies.values().stream().mapToInt(Integer::intValue).sum();
            documents.add(new Document(i, text, frequencies, length));
            totalLength += length;
            for (String term : frequencies.keySet()) {
                documentFrequencies.merge(term, 1, Integer::sum);
            }
        }

        double averageLength = documents.isEmpty() ? 0.0 : totalLength / documents.size();
        var index = new Index(documents, documentFrequencies, averageLength);
        try {
            ComputationalStateStore.forApplicationRoot(core.getRoot()).save(KIND, input.collectionName(), METADATA, index);
        } catch (IOException failure) {
            throw new UncheckedIOException("Cannot retain lexical index " + input.collectionName(), failure);
        }
        return new PreparedState(input.collectionName(), documents.size(), KIND);
    }
}
