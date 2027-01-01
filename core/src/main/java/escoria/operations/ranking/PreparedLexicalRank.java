package escoria.operations.ranking;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Operation;
import escoria.families.PreparedRank;
import escoria.toolkit.ComputationalStateStore;
import escoria.toolkit.TextProcessing;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Objects;
import java.util.function.Consumer;

/** BM25 over retained corpus statistics; only the query is tokenized. */
@Describe(title = "Prepared Lexical Rank", advanced = true, value = "Searches a previously indexed text collection using keywords without re-indexing.")
public class PreparedLexicalRank extends Operation<PreparedRank.Input, PreparedRank.Result>
        implements PreparedRank {
    private final String collectionName;
    private final LexicalIndexPrepare.Index retainedIndex;

    public PreparedLexicalRank(Core core) {
        super(core);
        this.collectionName = null;
        this.retainedIndex = null;
    }

    /** Uses a retained snapshot already loaded by a composing Routine. */
    public PreparedLexicalRank(Core core, String collectionName, LexicalIndexPrepare.Index retainedIndex) {
        super(core);
        this.collectionName = Objects.requireNonNull(collectionName, "collectionName");
        this.retainedIndex = Objects.requireNonNull(retainedIndex, "retainedIndex");
    }

    @Override
    protected PreparedRank.Result execute(PreparedRank.Input input, Consumer<PreparedRank.Result> output) {
        Objects.requireNonNull(input, "input");
        LexicalIndexPrepare.Index index = retainedIndex;
        if (index == null) {
            try {
                index = ComputationalStateStore.forApplicationRoot(core.getRoot()).load(LexicalIndexPrepare.KIND,
                    input.collectionName(), LexicalIndexPrepare.METADATA, LexicalIndexPrepare.Index.class);
            } catch (IOException failure) {
                throw new UncheckedIOException("Cannot load lexical index " + input.collectionName(), failure);
            }
        } else if (!collectionName.equals(input.collectionName())) {
            throw new IllegalArgumentException("Input collection differs from the retained lexical snapshot.");
        }
        // Tokenize only the query; corpus term frequencies and document frequencies come from the retained index.
        var documents = index.documents();
        var queryTerms = TextProcessing.tokenize(input.query());
        var scores = new double[documents.size()];
        for (int i = 0; i < documents.size(); i++) {
            var document = documents.get(i);
            if (document.itemIndex() != i) {
                throw new IllegalArgumentException("Invalid retained lexical item position.");
            }
            scores[i] = Bm25.score(queryTerms, document.termFrequencies(), document.length(),
                index.documentFrequencies(), documents.size(), index.averageLength());
        }
        var candidates = new java.util.AbstractList<String>() {
            @Override public String get(int index) { return documents.get(index).text(); }
            @Override public int size() { return documents.size(); }
        };
        return new PreparedRank.Result(RankedPassages.order(candidates, scores, input.topK()).matches());
    }
}
