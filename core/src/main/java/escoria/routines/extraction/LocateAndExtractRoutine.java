package escoria.routines.extraction;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Routine;
import escoria.families.Extract;
import escoria.families.Rank;
import escoria.operations.extraction.PatternExtract;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Composed extraction routine: splits long text into overlapping UTF-16-safe passages,
 * ranks candidate passages using {@link Rank} from target metadata, runs {@link PatternExtract}
 * on top candidate passages, and maps matched spans back to the original {@code sourceText}.
 */
@Describe(title = "Locate & Extract", category = "Search, Extract & Verify", value = "Splits long text into chunks, locates the most relevant section, and extracts the target value.")
public class LocateAndExtractRoutine extends Routine<Extract.Input, Extract.Result> implements Extract {

    private static final int WINDOW_CHARS = 1200;
    private static final int OVERLAP_CHARS = 300;
    private static final int SHORTLIST_PASSAGES = 5;

    private record Window(int baseOffset, String text) {}

    public LocateAndExtractRoutine(Core core) {
        super(core);
    }

    @Override
    protected Extract.Result execute(Extract.Input input, Consumer<Extract.Result> output) {
        Objects.requireNonNull(input, "input");
        String sourceText = input.sourceText();
        Extract.ExtractionTarget target = input.target();
        if (sourceText == null || sourceText.isBlank() || target == null) {
            return notFound();
        }

        // Stage 1: split long source text into overlapping character windows (preserving surrogate pairs).
        List<Window> windows = chunk(sourceText);
        if (windows.isEmpty()) {
            return notFound();
        }
        if (windows.size() == 1) {
            return scanRange(sourceText, target, windows, List.of(0), 0, 1);
        }

        // Stage 2: rank windows lexically against the target field/description to try likely hits first.
        String query = buildQuery(target);
        List<String> passages = windows.stream().map(Window::text).toList();
        Rank.Result ranked = core.run(
            Rank.fastest(),
            new Rank.Input(query, passages, passages.size())
        ).await();

        var orderedIndices = new LinkedHashSet<Integer>();
        for (Rank.Match match : ranked.matches()) {
            orderedIndices.add(match.index());
        }
        for (int i = 0; i < windows.size(); i++) {
            orderedIndices.add(i);
        }

        // Stage 3: extract from top-ranked shortlist first; fall back to remaining windows only if needed.
        List<Integer> candidates = List.copyOf(orderedIndices);
        int shortlistLimit = Math.min(candidates.size(), SHORTLIST_PASSAGES);

        Extract.Result best = scanRange(sourceText, target, windows, candidates, 0, shortlistLimit);
        if (best.found()) {
            return best;
        }
        if (shortlistLimit < candidates.size()) {
            return scanRange(sourceText, target, windows, candidates, shortlistLimit, candidates.size());
        }
        return notFound();
    }

    private Extract.Result scanRange(
        String sourceText,
        Extract.ExtractionTarget target,
        List<Window> windows,
        List<Integer> indices,
        int from,
        int to
    ) {
        Extract.Result best = notFound();
        for (int i = from; i < to; i++) {
            Window window = windows.get(indices.get(i));
            Extract.Result local = core.run(
                PatternExtract.class,
                new Extract.Input(window.text(), target)
            ).await();
            if (!local.found()) {
                continue;
            }
            // Translate window-local offsets back to global sourceText indices and verify exact substring match.
            int globalStart = window.baseOffset() + local.start();
            int globalEnd = window.baseOffset() + local.end();
            if (globalStart < 0 || globalEnd > sourceText.length() || globalStart >= globalEnd) {
                continue;
            }
            String mapped = sourceText.substring(globalStart, globalEnd);
            if (!mapped.equals(local.value())) {
                continue;
            }
            if (!best.found() || local.score() > best.score()) {
                best = new Extract.Result(mapped, globalStart, globalEnd, local.score(), true);
            }
        }
        return best;
    }

    private static List<Window> chunk(String sourceText) {
        var windows = new ArrayList<Window>();
        for (int offset = 0; offset < sourceText.length(); offset += WINDOW_CHARS - OVERLAP_CHARS) {
            int endOffset = offset + Math.min(WINDOW_CHARS, sourceText.length() - offset);
            int windowStart = splitsCodePoint(sourceText, offset) ? offset - 1 : offset;
            int windowEnd = splitsCodePoint(sourceText, endOffset) ? endOffset + 1 : endOffset;
            windows.add(new Window(windowStart, sourceText.substring(windowStart, windowEnd)));
            if (endOffset == sourceText.length()) {
                break;
            }
        }
        return windows;
    }

    private static String buildQuery(Extract.ExtractionTarget target) {
        StringBuilder sb = new StringBuilder();
        if (target.fieldName() != null && !target.fieldName().isBlank()) {
            sb.append(target.fieldName().strip());
        }
        if (target.description() != null && !target.description().isBlank()) {
            if (!sb.isEmpty()) {
                sb.append(' ');
            }
            sb.append(target.description().strip());
        }
        return sb.toString();
    }

    private static boolean splitsCodePoint(String text, int offset) {
        return offset > 0 && offset < text.length()
            && Character.isSurrogatePair(text.charAt(offset - 1), text.charAt(offset));
    }

    private static Extract.Result notFound() {
        return new Extract.Result("", -1, -1, 0.0, false);
    }
}
