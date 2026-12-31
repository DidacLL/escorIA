package escoria.companion;

import escoria.protocol.OperationDTO;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Pure, deterministic progressive search and ranking for the Companion search/prompt box.
 *
 * <p>Searches the creature's own actions before broadening to discovered Operations. A named
 * event binding is not an independently invocable action. Unresolved text can be submitted as
 * the prompt event by the caller.
 */
public final class CompanionSearchIndex {

    /** Progressive search entry category in priority order. */
    public enum EntryKind {
        MENU_ACTION,
        OPERATION
    }

    /** Normalized search result item returned by {@link #rank}. */
    public record Entry(
        EntryKind kind,
        String id,
        String title,
        String subtitle,
        String searchText,
        OperationDTO operation
    ) {
        public Entry {
            Objects.requireNonNull(kind, "kind");
            id = id == null ? "" : id;
            title = title == null ? "" : title;
            subtitle = subtitle == null ? "" : subtitle;
            searchText = searchText == null ? "" : searchText;
        }
    }

    private static final int MIN_RELEVANCE_SCORE = 160;
    private static final int SCORE_EXACT = 1000;
    private static final int SCORE_PREFIX = 850;
    private static final int SCORE_WORD_START = 700;
    private static final int SCORE_SUBSTRING = 540;
    private static final int SCORE_SECONDARY_WORD_START = 440;
    private static final int SCORE_SECONDARY_SUBSTRING = 340;
    private static final int SCORE_FUZZY_BASE = 160;

    private CompanionSearchIndex() {}

    /** Gives direct menu matches precedence, and broadens weak matches to Operation discovery. */
    public static List<Entry> rank(
        String query,
        List<Entry> menuActions,
        List<OperationDTO> operations,
        int limit
    ) {
        if (limit <= 0 || query == null || query.isBlank()) {
            return List.of();
        }
        NormalizedText normalizedQuery = normalizeText(query);
        if (normalizedQuery.compact().isEmpty()) {
            return List.of();
        }

        var scored = new ArrayList<ScoredEntry>();
        for (Entry action : menuActions) {
            int score = scoreFields(normalizedQuery, List.of(action.title()),
                List.of(action.subtitle(), action.searchText()));
            addMatch(scored, action, score);
        }
        // Secondary descriptions and fuzzy menu suggestions must not hide a direct Operation match.
        if (scored.stream().noneMatch(match -> match.score() >= SCORE_WORD_START)) {
            for (OperationDTO operation : operations) {
                Entry entry = toOperationEntry(operation);
                int score = scoreFields(normalizedQuery,
                    List.of(entry.title(), simpleClassName(operation.className())),
                    List.of(nonNull(operation.description()), nonNull(operation.className()),
                        formatFamilySimpleNames(operation.families())));
                addMatch(scored, entry, score);
            }
        }
        return scored.stream()
            .sorted(Comparator.comparingInt(ScoredEntry::score).reversed()
                .thenComparing(item -> item.entry().title(), String.CASE_INSENSITIVE_ORDER)
                .thenComparing(item -> item.entry().id()))
            .limit(limit)
            .map(ScoredEntry::entry)
            .toList();
    }

    private static void addMatch(List<ScoredEntry> matches, Entry entry, int score) {
        if (score >= MIN_RELEVANCE_SCORE) {
            matches.add(new ScoredEntry(entry, score));
        }
    }

    private static Entry toOperationEntry(OperationDTO operation) {
        String simpleName = simpleClassName(operation.className());
        String title = operation.title() != null && !operation.title().isBlank()
            ? operation.title().strip()
            : simpleName;
        String familyNames = formatFamilySimpleNames(operation.families());

        String subtitle;
        if (operation.description() != null && !operation.description().isBlank()) {
            subtitle = operation.description().strip();
        } else if (!familyNames.isEmpty()) {
            subtitle = familyNames;
        } else {
            subtitle = nonNull(operation.className());
        }

        String searchText = String.join(
            " ",
            title,
            simpleName,
            nonNull(operation.className()),
            nonNull(operation.description()),
            familyNames
        ).strip();

        return new Entry(
            EntryKind.OPERATION,
            nonNull(operation.className()),
            title,
            subtitle,
            searchText,
            operation
        );
    }

    private static String formatFamilySimpleNames(List<String> families) {
        if (families == null || families.isEmpty()) {
            return "";
        }
        var parts = new ArrayList<String>(families.size());
        for (String family : families) {
            String simple = simpleClassName(family);
            if (!simple.isEmpty()) {
                parts.add(simple);
            }
        }
        return String.join(", ", parts);
    }

    private static String simpleClassName(String className) {
        if (className == null || className.isBlank()) {
            return "";
        }
        int dot = className.lastIndexOf('.');
        return dot >= 0 && dot + 1 < className.length() ? className.substring(dot + 1) : className;
    }

    private static String nonNull(String value) {
        return value == null ? "" : value;
    }

    private static int scoreFields(
        NormalizedText query,
        List<String> primaryFields,
        List<String> secondaryFields
    ) {
        int best = 0;
        for (String field : primaryFields) {
            NormalizedText candidate = normalizeText(field);
            if (candidate.compact().isEmpty()) {
                continue;
            }
            best = Math.max(best, scorePrimary(query, candidate));
            if (best >= SCORE_EXACT) {
                return best;
            }
        }
        for (String field : secondaryFields) {
            NormalizedText candidate = normalizeText(field);
            if (candidate.compact().isEmpty()) {
                continue;
            }
            best = Math.max(best, scoreSecondary(query, candidate));
        }
        return best;
    }

    private static int scorePrimary(NormalizedText query, NormalizedText candidate) {
        if (candidate.phrase().equals(query.phrase()) || candidate.compact().equals(query.compact())) {
            return SCORE_EXACT;
        }
        if (candidate.phrase().startsWith(query.phrase())
            || candidate.compact().startsWith(query.compact())) {
            int ratioBonus = (int) Math.round(
                40.0 * query.compact().length() / candidate.compact().length()
            );
            return SCORE_PREFIX + ratioBonus;
        }
        int wordPrefix = scoreWordStartPrefix(query, candidate);
        if (wordPrefix > 0) {
            return SCORE_WORD_START + wordPrefix;
        }
        if (candidate.phrase().contains(query.phrase())
            || candidate.compact().contains(query.compact())) {
            int ratioBonus = (int) Math.round(
                30.0 * query.compact().length() / candidate.compact().length()
            );
            return SCORE_SUBSTRING + ratioBonus;
        }
        return scoreFuzzySubsequence(query.compact(), candidate);
    }

    private static int scoreSecondary(NormalizedText query, NormalizedText candidate) {
        if (scoreWordStartPrefix(query, candidate) > 0) {
            return SCORE_SECONDARY_WORD_START;
        }
        if (candidate.phrase().contains(query.phrase())
            || candidate.compact().contains(query.compact())) {
            return SCORE_SECONDARY_SUBSTRING;
        }
        return 0;
    }

    private static int scoreWordStartPrefix(NormalizedText query, NormalizedText candidate) {
        List<String> qWords = query.words();
        List<String> cWords = candidate.words();
        if (qWords.isEmpty() || cWords.isEmpty() || qWords.size() > cWords.size()) {
            return 0;
        }

        int searchFrom = 0;
        int firstMatchedWord = -1;
        for (String qWord : qWords) {
            boolean matched = false;
            for (int j = searchFrom; j < cWords.size(); j++) {
                if (cWords.get(j).startsWith(qWord)) {
                    if (firstMatchedWord < 0) {
                        firstMatchedWord = j;
                    }
                    searchFrom = j + 1;
                    matched = true;
                    break;
                }
            }
            if (!matched) {
                return 0;
            }
        }
        return Math.max(1, 40 - Math.min(firstMatchedWord, 10) * 3);
    }

    private static int scoreFuzzySubsequence(String qCompact, NormalizedText candidate) {
        int qLen = qCompact.length();
        String target = candidate.compact();
        int tLen = target.length();
        if (qLen < 2 || qLen > tLen) {
            return 0;
        }

        boolean[] wordStarts = candidate.compactWordStarts();
        int bestScore = 0;
        char firstChar = qCompact.charAt(0);

        for (int start = 0; start <= tLen - qLen; start++) {
            if (target.charAt(start) != firstChar) {
                continue;
            }
            int qi = 0;
            int prevMatch = -1;
            int consecutive = 0;
            int wordStartHits = 0;
            int lastMatch = start;

            for (int ti = start; ti < tLen && qi < qLen; ti++) {
                if (target.charAt(ti) == qCompact.charAt(qi)) {
                    if (prevMatch >= 0 && ti == prevMatch + 1) {
                        consecutive++;
                    }
                    if (wordStarts[ti]) {
                        wordStartHits++;
                    }
                    prevMatch = ti;
                    lastMatch = ti;
                    qi++;
                }
            }

            if (qi < qLen) {
                continue;
            }

            if (qLen == 2) {
                if (wordStartHits == 2) {
                    bestScore = Math.max(bestScore, SCORE_FUZZY_BASE + 50);
                }
                continue;
            }

            int span = lastMatch - start + 1;
            double compactness = (double) qLen / span;
            if (compactness < 0.40 && wordStartHits < 2) {
                continue;
            }
            if (compactness < 0.25) {
                continue;
            }

            int score = SCORE_FUZZY_BASE
                + (int) Math.round(compactness * 50.0)
                + Math.min(consecutive * 8, 24)
                + Math.min(wordStartHits * 6, 18);
            bestScore = Math.max(bestScore, score);
        }

        return bestScore;
    }

    private static NormalizedText normalizeText(String raw) {
        if (raw == null || raw.isBlank()) {
            return NormalizedText.EMPTY;
        }
        String decomposed = Normalizer.normalize(raw, Normalizer.Form.NFD);
        var words = new ArrayList<String>();
        var current = new StringBuilder();
        boolean prevWasLowerOrDigit = false;
        boolean prevWasUpper = false;

        int len = decomposed.length();
        for (int i = 0; i < len; ) {
            int cp = decomposed.codePointAt(i);
            int charCount = Character.charCount(cp);
            int type = Character.getType(cp);
            i += charCount;

            if (type == Character.NON_SPACING_MARK
                || type == Character.COMBINING_SPACING_MARK
                || type == Character.ENCLOSING_MARK) {
                continue;
            }

            if (!Character.isLetterOrDigit(cp)) {
                flushWord(words, current);
                prevWasLowerOrDigit = false;
                prevWasUpper = false;
                continue;
            }

            boolean isUpper = Character.isUpperCase(cp);
            boolean nextIsLower = i < len && Character.isLowerCase(decomposed.codePointAt(i));
            if (current.length() > 0 && isUpper && (prevWasLowerOrDigit || (prevWasUpper && nextIsLower))) {
                flushWord(words, current);
            }

            current.appendCodePoint(Character.toLowerCase(cp));
            prevWasUpper = isUpper;
            prevWasLowerOrDigit = !isUpper;
        }
        flushWord(words, current);

        if (words.isEmpty()) {
            return NormalizedText.EMPTY;
        }

        String phrase = String.join(" ", words);
        var compactBuilder = new StringBuilder(phrase.length());
        for (String word : words) {
            compactBuilder.append(word);
        }
        String compact = compactBuilder.toString();
        var wordStarts = new boolean[compact.length()];
        int offset = 0;
        for (String word : words) {
            wordStarts[offset] = true;
            offset += word.length();
        }
        return new NormalizedText(phrase, compact, List.copyOf(words), wordStarts);
    }

    private static void flushWord(List<String> words, StringBuilder current) {
        if (!current.isEmpty()) {
            words.add(current.toString());
            current.setLength(0);
        }
    }

    private record NormalizedText(
        String phrase,
        String compact,
        List<String> words,
        boolean[] compactWordStarts
    ) {
        static final NormalizedText EMPTY = new NormalizedText("", "", List.of(), new boolean[0]);
    }

    private record ScoredEntry(Entry entry, int score) {}
}
