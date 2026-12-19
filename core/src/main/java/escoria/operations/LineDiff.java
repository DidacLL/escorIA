package escoria.operations;

import escoria.core.Core;
import escoria.core.Operation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

/**
 * Minimal-edit LCS line diff between two versions of a text, enabling incremental reuse on unchanged lines.
 */
public class LineDiff extends Operation<LineDiff.Input, LineDiff.Result> {

    public enum Kind { EQUAL, INSERT, DELETE }

    public record Edit(Kind kind, int originalLine, int revisedLine, String text) {}

    public record Input(String original, String revised) {}

    public record Result(int unchanged, int inserted, int deleted, List<Edit> edits) {}

    public LineDiff(Core core) {
        super(core);
    }

    @Override
    public Result execute(Input input, Consumer<Result> output) {
        List<String> a = input.original() == null || input.original().isEmpty()
            ? List.of() : input.original().lines().toList();
        List<String> b = input.revised() == null || input.revised().isEmpty()
            ? List.of() : input.revised().lines().toList();

        int m = a.size(), n = b.size();
        int[][] lcs = new int[m + 1][n + 1];
        for (int i = m - 1; i >= 0; i--) {
            for (int j = n - 1; j >= 0; j--) {
                lcs[i][j] = a.get(i).equals(b.get(j))
                    ? lcs[i + 1][j + 1] + 1
                    : Math.max(lcs[i + 1][j], lcs[i][j + 1]);
            }
        }

        var edits = new ArrayList<Edit>();
        int i = 0, j = 0, unchanged = 0, inserted = 0, deleted = 0;
        while (i < m && j < n) {
            if (a.get(i).equals(b.get(j))) {
                edits.add(new Edit(Kind.EQUAL, i + 1, j + 1, a.get(i)));
                unchanged++;
                i++;
                j++;
            } else if (lcs[i + 1][j] >= lcs[i][j + 1]) {
                edits.add(new Edit(Kind.DELETE, i + 1, -1, a.get(i)));
                deleted++;
                i++;
            } else {
                edits.add(new Edit(Kind.INSERT, -1, j + 1, b.get(j)));
                inserted++;
                j++;
            }
        }
        while (i < m) {
            edits.add(new Edit(Kind.DELETE, i + 1, -1, a.get(i)));
            deleted++;
            i++;
        }
        while (j < n) {
            edits.add(new Edit(Kind.INSERT, -1, j + 1, b.get(j)));
            inserted++;
            j++;
        }
        return new Result(unchanged, inserted, deleted, Collections.unmodifiableList(edits));
    }
}
