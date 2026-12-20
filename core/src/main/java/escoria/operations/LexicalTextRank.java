package escoria.operations;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.TextRank;
import escoria.toolkit.TextRanking;

import java.util.List;
import java.util.function.Consumer;

/** Ranks passages by normalized word overlap using BM25. */
public class LexicalTextRank extends Operation<TextRank.Input, TextRank.Result> implements TextRank {

    public LexicalTextRank(Core core) {
        super(core);
    }

    @Override
    public TextRank.Result execute(TextRank.Input input, Consumer<TextRank.Result> output) {
        if (input == null) {
            return new TextRank.Result(List.of());
        }
        return new TextRank.Result(TextRanking.bm25(input.query(), input.candidates(), input.topK()));
    }
}
