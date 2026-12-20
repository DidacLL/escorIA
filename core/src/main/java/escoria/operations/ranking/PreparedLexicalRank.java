package escoria.operations.ranking;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.PreparedRank;
import escoria.families.Rank;
import escoria.toolkit.ComputationalStateStore;
import escoria.toolkit.TextProcessing;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Objects;
import java.util.function.Consumer;

/** BM25 over retained corpus statistics; only the query is tokenized. */
public class PreparedLexicalRank extends Operation<PreparedRank.Input, PreparedRank.Result>
        implements PreparedRank {
    public PreparedLexicalRank(Core core) {
        super(core);
    }

    @Override
    public PreparedRank.Result execute(PreparedRank.Input input, Consumer<PreparedRank.Result> output) {
        Objects.requireNonNull(input, "input");
        LexicalIndexPrepare.Index index;
        try {
            index = new ComputationalStateStore().load(LexicalIndexPrepare.KIND,
                input.collectionName(), LexicalIndexPrepare.METADATA, LexicalIndexPrepare.Index.class);
        } catch (IOException failure) {
            throw new UncheckedIOException("Cannot load lexical index " + input.collectionName(), failure);
        }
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
        var candidates = documents.stream().map(LexicalIndexPrepare.Document::text).toList();
        return new PreparedRank.Result(RankedPassages.order(candidates, scores, input.topK()).matches().stream()
            .map(match -> new Rank.Match(match.index(), match.text(), match.score())).toList());
    }
}
