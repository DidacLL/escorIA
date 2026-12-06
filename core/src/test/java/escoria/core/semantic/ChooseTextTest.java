package escoria.core.semantic;

import escoria.callable.semantic.ChoiceResult;
import escoria.callable.semantic.ChooseText;
import escoria.callable.semantic.SelectionRequest;
import escoria.callable.semantic.TextCandidate;
import escoria.core.FoundationAccess;
import escoria.core.Operations;
import escoria.core.PlanDSettings;
import escoria.core.Settings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** T5: Alias and ranked choice contract tests. */
class ChooseTextTest {
    @TempDir
    Path tempDir;

    @Test
    void resolvesUniqueNormalizedAliasAndRejectsAmbiguousOrMissingMatches() throws Exception {
        Operations ops = SemanticTestSupport.newDefaultOperations(tempDir);
        ChooseText chooseAlias = ops.require("choose.alias", ChooseText.class);

        List<TextCandidate> candidates = List.of(
                new TextCandidate("app-1", "Mozilla Firefox", List.of("Firefox", "firefox", "FireFox\u0020")),
                new TextCandidate("app-2", "Notes", List.of("Notebook")));

        // Duplicate matching aliases on same ID count once and resolve!
        assertEquals(new ChoiceResult(Optional.of("app-1")),
                chooseAlias.call(new SelectionRequest("  FIREFOX ", candidates)));
        assertEquals(new ChoiceResult(Optional.of("app-2")),
                chooseAlias.call(new SelectionRequest("notes", candidates)));
        assertEquals(new ChoiceResult(Optional.empty()),
                chooseAlias.call(new SelectionRequest("missing", candidates)));
        assertEquals(new ChoiceResult(Optional.empty()),
                chooseAlias.call(new SelectionRequest("firefox", List.of())));

        // Matching aliases across two distinct IDs yield empty.
        List<TextCandidate> ambiguous = List.of(
                new TextCandidate("a", "Browser", List.of("shared")),
                new TextCandidate("b", "Other", List.of("SHARED")));
        assertEquals(new ChoiceResult(Optional.empty()),
                chooseAlias.call(new SelectionRequest("shared", ambiguous)));

        assertThrows(IllegalArgumentException.class, () -> chooseAlias.call(new SelectionRequest(" ", candidates)));
        assertThrows(IllegalArgumentException.class, () -> chooseAlias.call(
                new SelectionRequest("a", List.of(new TextCandidate("x", "t", List.of(" "))))));
    }

    @Test
    void enforcesRankedLexicalAliasPrecedenceMinimumLeadTiesAndSingleCandidate() throws Exception {
        Path configuredDir = Files.createTempDirectory(tempDir, "ranked-lexical-");
        SemanticTestSupport.writeLexicalChoicePolicy(configuredDir, 0.5, 0.2);
        Settings settings = FoundationAccess.newSettings(configuredDir);
        PlanDSettings.register(settings);
        Operations ops = SemanticTestSupport.newOperations(configuredDir, settings, escoria.core.text.QwenLocalGenerator::new);
        ChooseText chooseRanked = ops.require("choose.ranked.lexical", ChooseText.class);

        // Spec fixture: "firefox browser" vs ["Firefox web browser", "Notes"] -> first (2/3 vs 0)
        assertEquals(new ChoiceResult(Optional.of("a")), chooseRanked.call(new SelectionRequest(
                "firefox browser",
                List.of(
                        new TextCandidate("a", "Firefox web browser", List.of()),
                        new TextCandidate("b", "Notes", List.of())))));

        // Exact alias wins even when another candidate has lexical overlap, and multiple exact aliases yield empty.
        assertEquals(new ChoiceResult(Optional.of("b")), chooseRanked.call(new SelectionRequest(
                "firefox",
                List.of(
                        new TextCandidate("a", "Firefox browser", List.of()),
                        new TextCandidate("b", "Browser", List.of("Firefox"))))));
        assertEquals(new ChoiceResult(Optional.empty()), chooseRanked.call(new SelectionRequest(
                "firefox",
                List.of(
                        new TextCandidate("a", "Firefox", List.of()),
                        new TextCandidate("b", "Other", List.of("firefox"))))));

        // Equal top scores (tie) yield empty.
        assertEquals(new ChoiceResult(Optional.empty()), chooseRanked.call(new SelectionRequest(
                "firefox",
                List.of(
                        new TextCandidate("b", "Firefox", List.of()),
                        new TextCandidate("d", "Firefox", List.of())))));

        // Single candidate passing minimum (0.5) resolves without requiring lead; below minimum yields empty.
        assertEquals(new ChoiceResult(Optional.of("solo")), chooseRanked.call(new SelectionRequest(
                "firefox",
                List.of(new TextCandidate("solo", "Mozilla Firefox", List.of())))));
        assertEquals(new ChoiceResult(Optional.empty()), chooseRanked.call(new SelectionRequest(
                "firefox",
                List.of(new TextCandidate("solo", "Notes", List.of())))));

        // Insufficient lead: top = 0.5 ("firefox alpha"), second = 1/3 ("firefox beta gamma") -> diff 1/6 < 0.2 -> empty
        assertEquals(new ChoiceResult(Optional.empty()), chooseRanked.call(new SelectionRequest(
                "firefox",
                List.of(
                        new TextCandidate("a", "firefox alpha", List.of()),
                        new TextCandidate("b", "firefox beta gamma", List.of())))));

        // Empty candidates -> empty.
        assertEquals(new ChoiceResult(Optional.empty()), chooseRanked.call(new SelectionRequest("firefox", List.of())));
    }

    @Test
    void rejectsDirectCallsWhenPolicyOrE5IsUnavailable() throws Exception {
        Path e5PolicyOnlyDir = Files.createTempDirectory(tempDir, "e5-policy-only-");
        SemanticTestSupport.writeE5ChoicePolicy(e5PolicyOnlyDir, -0.2, 0.2);
        Settings settings = FoundationAccess.newSettings(e5PolicyOnlyDir);
        PlanDSettings.register(settings);
        var bindings = new SemanticTestSupport.TestRuntimeBindings();
        var e5 = new E5Encoder(settings, e5PolicyOnlyDir.resolve("native"));

        var rankedLexical = new TextChoices.RankedLexical(bindings, settings);
        var rankedE5 = new TextChoices.RankedE5(bindings, settings, e5);
        SelectionRequest req = new SelectionRequest("query", List.of(new TextCandidate("1", "query", List.of())));

        // Even with exact alias match, unconfigured policy / disabled E5 must fail without silent fallback.
        assertThrows(IllegalStateException.class, () -> rankedLexical.call(req));
        assertThrows(IllegalStateException.class, () -> rankedE5.call(req));
    }
}
