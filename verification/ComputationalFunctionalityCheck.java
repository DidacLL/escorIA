import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import escoria.dashboard.CoreClient;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Drives the model-free computational repertoire through the production client and resident core. */
class ComputationalFunctionalityCheck {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String CLASSIFICATION_FAMILY = "escoria.callable.learning.ClassifyExamples";
    private static final String CHOOSE_FAMILY = "escoria.callable.semantic.ChooseText";
    private static final long TIMEOUT_SECONDS = 30;

    private static final String REFORMULATION_FAMILY = "escoria.callable.text.ReformulateText";
    private static final String LOCAL_REWRITE = "text.reformulate.local-text";

    private final String coreLocation;
    private final boolean packaged;
    private final Path data;
    private Process core;

    private ComputationalFunctionalityCheck(String coreLocation, boolean packaged, Path data) {
        this.coreLocation = coreLocation;
        this.packaged = packaged;
        this.data = data;
    }

    public static void main(String[] args) throws Exception {
        Path data = Files.createTempDirectory("escoria-computation-check-");
        var check = new ComputationalFunctionalityCheck(args[0], args[1].equals("--core-launcher"), data);
        try {
            check.verify();
            if (args.length >= 4 && !args[2].equals("-")) check.verifyModels(Path.of(args[2]), Path.of(args[3]));
            if (args.length == 6) check.verifyLocalRewrite(Path.of(args[4]), Path.of(args[5]));
        } finally {
            if (check.core != null && check.core.isAlive()) {
                check.core.destroyForcibly().waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            }
            try (var paths = Files.walk(data)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
            }
        }
        System.out.println("Verified computational Operations, compatible alternatives, retained results and typed nested calls.");
    }

    private void verify() throws Exception {
        String routine;
        String retainedWording;
        String preparedMeanExecution;
        String lexicalExecution;
        JsonNode lexicalResult;
        var versions = JSON.readTree("""
                {"before":["Header","obsolete","Footer"],"after":["Header","small","more text","Footer"]}
                """);

        try (var client = start()) {
            require(!available(client, "represent.e5") && !available(client, "judge.evidence.nli")
                            && !available(client, "choose.criterion.evidence") && !available(client, LOCAL_REWRITE),
                    "A model-dependent computation was exposed with no configured resource");
            require(!available(client, "choose.ranked.lexical"), "Ranked choice enabled without owner policy");
            var policy = JSON.createObjectNode().put("minimum", 0.5).put("lead", 0.2);
            var saved = request(client, "settings.save",
                    JSON.createObjectNode().put("group", "choose.ranked.lexical").set("value", policy));
            require(saved.path("restartRequired").asBoolean() && !available(client, "choose.ranked.lexical"),
                    "Ranked choice policy did not use startup settings");
            var preferences = JSON.createObjectNode()
                    .put(CLASSIFICATION_FAMILY, "classify.examples.nb")
                    .put(CHOOSE_FAMILY, "choose.ranked.lexical");
            request(client, "settings.save",
                    JSON.createObjectNode().put("group", "familyPreferences").set("value", preferences));

            var ranked = verifyLexical(client);
            lexicalExecution = ranked.path("execution").path("executionId").asText();
            lexicalResult = result(ranked);

            verifyLearning(client);
            verifyDeterministicText(client);
            verifyWordingRules(client);

            var mean = returned(client, target("estimate.mean.update", JSON.readTree("""
                    {"previous":{"count":0,"sum":"0"},"added":["0.01","10000000000000000.09","-9999999999999999.95"]}
                    """)));
            preparedMeanExecution = mean.path("execution").path("executionId").asText();
            retain("mean.json", result(mean));
            require(result(mean).path("count").asLong() == 3 && result(mean).path("sum").textValue().equals("0.15"),
                    "Prepared sum lost precision: " + mean);

            verifyStructural(client);
            verifyNumericChoice(client);
            retainedWording = saveRetainedWordingRoutine(client);
            var edits = result(returned(client, target("text.line-edits.myers", versions))).path("edits");
            require(edits.size() == 1 && edits.get(0).equals(JSON.readTree("""
                    {"before":{"startInclusive":1,"endExclusive":2},"after":{"startInclusive":1,"endExclusive":3}}
                    """)), "Line edit lost the original ranges: " + edits);

            routine = saveMixedRoutine(client);
            stop(client);
        }

        try (var client = start()) {
            require(available(client, "choose.ranked.lexical"), "Configured ranked choice did not load at startup");
            var candidates = JSON.readTree("""
                    {"query":"sunrise alarm","candidates":[
                      {"id":"opaque/1","text":"set sunrise alarm","aliases":[]},
                      {"id":"opaque/2","text":"Play music","aliases":[]}]}
                    """);
            var chosen = returned(client, family(CHOOSE_FAMILY, null, candidates));
            require(result(chosen).path("selectedId").asText().equals("opaque/1"), "Wrong configured choice: " + chosen);
            verifyNested(chosen, "rank.lexical");

            var lexical = result(returned(client, target("retrieve.prepared.lexical", retained("lexical.json"))));
            require(lexical.path("hits").equals(lexicalResult.path("items")), "Prepared lexical relevance changed after restart");
            require(result(inspect(client, lexicalExecution)).equals(lexicalResult), "Saved ranking inspection changed");

            var fitted = JSON.createObjectNode().put("text", "invoice");
            fitted.set("model", retained("nb.json"));
            var classification = result(returned(client, target("classify.nb.fitted", fitted)));
            require(classification.path("label").asText().equals("invoice"), "Retained fitted classification failed");
            fitted.put("text", "uncatalogued");
            require(result(returned(client, target("classify.nb.fitted", fitted))).path("label").isNull(),
                    "Unknown lexical evidence selected a fitted label");

            var mean = retained("mean.json");
            require(result(inspect(client, preparedMeanExecution)).equals(mean), "Saved exact mean state changed");
            var accumulated = JSON.createObjectNode();
            accumulated.set("previous", mean);
            accumulated.putArray("added").add("0.13");
            var updated = result(returned(client, target("estimate.mean.update", accumulated)));
            assertEstimate(result(returned(client, target("estimate.mean.prepared", updated))), 4, "0.07");

            var mixed = returned(client, target(routine, versions));
            assertEstimate(result(mixed), 2, "7");
            verifyNested(mixed, "text.line-edits.myers", "estimate.mean");
            verifyRetainedWording(client, retainedWording);
            stop(client);
        }
    }


    private void verifyModels(Path e5, Path nli) throws Exception {
        retain("e5.json", JSON.createObjectNode().put("enabled", true).put("modelDirectory", e5.toString()).put("threads", 2));
        retain("nli.json", JSON.createObjectNode().put("modelDirectory", nli.toString()).put("threads", 2)
                .put("minimumClassScore", 0.60));
        retain("e5-passages.json", JSON.createObjectNode().put("minimum", 0.79));
        retain("e5-focused-summary.json", JSON.createObjectNode().put("minimum", 0.79));
        retain("choose.ranked.e5.json", JSON.createObjectNode().put("minimum", 0.79).put("lead", 0.03));
        String routine;
        try (var client = start()) {
            require(available(client, "represent.e5"), "Configured E5 is unavailable");
            require(available(client, "judge.evidence.nli"), "Configured NLI is unavailable");
            verifyEvidencedChoice(client);

            var rows = List.of(
                    new LanguageFixture("en", "Where can visitors park their bikes?",
                            "Bicycle racks are next to the library entrance.",
                            "The cafeteria closes at five. The council discussed next year's tax rates.",
                            "The printer is out of toner and cannot print.", "The printer can print."),
                    new LanguageFixture("es", "¿Quién puede pedir la beca de material escolar?",
                            "La ayuda para comprar útiles está reservada a estudiantes de primaria.",
                            "Las matrículas de natación se abren mañana. La película dura una hora.",
                            "Se ha suspendido el servicio de autobús nocturno.", "El autobús nocturno sigue funcionando."),
                    new LanguageFixture("ca", "Com puc recuperar una contrasenya oblidada?",
                            "Per tornar a accedir al compte, sol·licita un enllaç de restabliment per correu electrònic.",
                            "Avui arriba un front fred. El restaurant ofereix amanides.",
                            "Ja no es fabriquen recanvis per al model antic.",
                            "La producció de peces de substitució del model antic s'ha aturat."));
            for (var row : rows) {
                var query = JSON.createObjectNode().put("query", row.query()).put("limit", 3);
                var collection = query.putArray("collection");
                collection.addObject().put("id", "unrelated/first").put("text", row.distractors().split("\\. ")[0])
                        .putArray("aliases");
                collection.addObject().put("id", "opaque/😀").put("text", row.evidence()).putArray("aliases");
                collection.addObject().put("id", "unrelated/last").put("text", row.distractors().split("\\. ")[1])
                        .putArray("aliases");
                var outcome = result(returned(client, target("retrieve.e5", query)));
                var hits = outcome.path("hits");
                require(hits.get(0).path("id").asText().equals("opaque/😀"), "E5 missed relevant " + row.tag() + " fixture");
                var prepared = JSON.createObjectNode().put("limit", 3);
                prepared.set("query", e5Vector(client, row.query(), "QUERY"));
                var vectors = prepared.putArray("collection");
                for (var item : collection) {
                    var vector = vectors.addObject().put("id", item.path("id").asText());
                    vector.set("representation", e5Vector(client, item.path("text").asText(), "PASSAGE"));
                }
                require(result(returned(client, target("retrieve.prepared.e5", prepared))).equals(outcome),
                        "Prepared E5 scan disagrees with raw scan");
                if (row.tag().equals("en")) {
                    retain("dense.json", prepared);
                    var selection = JSON.createObjectNode().put("query", row.query());
                    selection.set("candidates", collection);
                    var ranked = result(returned(client, family("escoria.callable.semantic.RankText", "rank.e5", selection)));
                    require(ranked.path("items").equals(hits), "E5 ranking returned different relevance from retrieval");
                    var chosen = returned(client, target("choose.ranked.e5", selection));
                    require(result(chosen).path("selectedId").asText().equals("opaque/😀"),
                            "Ranked semantic selection lost the caller's candidate ID");
                    verifyNested(chosen, "rank.e5");
                    var same = JSON.createObjectNode().put("left", row.query()).put("right", row.query());
                    require(result(returned(client, target("compare.e5", same))).path("value").asDouble() > 0.99999,
                            "Identical E5 comparison lost normalization");
                }

                String source = row.distractors().split("\\. ")[0] + ".  " + row.evidence();
                var evidence = JSON.createObjectNode().put("criterion", row.query()).put("maxMatches", 1);
                var spans = evidence.putArray("sources");
                spans.addObject().put("sourceId", "document/page-2").put("text", source);
                spans.addObject().put("sourceId", "other").put("text", row.distractors().split("\\. ")[1]);
                var extracted = result(returned(client, target("text.extract.e5-passages", evidence))).path("spans");
                require(!extracted.isEmpty(), "E5 policy abstained for " + row.tag() + " despite top relevance " + hits);
                var span = extracted.get(0);
                require(span.path("sourceId").asText().equals("document/page-2")
                                && span.path("text").asText().equals(row.evidence())
                                && source.substring(span.path("start").asInt(), span.path("end").asInt()).equals(row.evidence()),
                        "E5 extraction lost exact original source spans");
                var summary = JSON.createObjectNode().put("focus", row.query()).put("languageTag", row.tag())
                        .put("maxChars", row.evidence().length());
                summary.set("sources", spans);
                var focused = result(returned(client, family("escoria.callable.text.SummarizeText",
                        "text.summarize.e5-focused", summary)));
                require(focused.path("text").asText().equals(row.evidence()) && focused.path("excerpts").equals(extracted),
                        "Focused summary selected the wrong sentence or changed source association: " + focused);
                System.out.println("E5 " + row.tag() + " " + hits);

                var claim = JSON.createObjectNode().put("evidence", row.premise()).put("claim", row.claim());
                var verdict = result(returned(client, target("judge.evidence.nli", claim))).asText();
                require(verdict.equals(row.tag().equals("ca") ? "SUPPORTED" : "CONTRADICTED"),
                        "Wrong NLI verdict for " + row.tag() + ": " + verdict);
            }

            var irrelevant = JSON.createObjectNode().put("criterion", "When will the north elevator reopen?").put("maxMatches", 2);
            irrelevant.putArray("sources").addObject().put("sourceId", "notice")
                    .put("text", "The cafeteria sells fruit. Rain is forecast on Sunday.");
            require(result(returned(client, target("text.extract.e5-passages", irrelevant))).path("spans").isEmpty(),
                    "E5 extraction returned irrelevant evidence");
            var uncertain = JSON.createObjectNode().put("evidence", "El contracte fixa un termini de lliurament.")
                    .put("claim", "El contracte inclou una clàusula de confidencialitat.");
            require(result(returned(client, target("judge.evidence.nli", uncertain))).asText().equals("UNDETERMINED"),
                    "NLI manufactured a definite answer for inadequate evidence");
            var conflict = JSON.createObjectNode().put("evidence", "El tren circula dissabte. El tren no circula dissabte.")
                    .put("claim", "El tren circula dissabte.");
            require(result(returned(client, target("judge.evidence.nli", conflict))).asText().equals("UNDETERMINED"),
                    "NLI ignored opposed evidence");

            var overlength = JSON.createObjectNode().put("text", "model context ".repeat(600)).put("role", "QUERY");
            require(invoke(client, target("represent.e5", overlength)).path("execution").path("state")
                    .asText().equals("failed"), "Overlength E5 silently succeeded");

            var params = JSON.createObjectNode().put("displayName", "Save and reuse semantic evidence");
            params.putObject("declaration").put("inputType", "escoria.callable.text.EvidenceRequest")
                    .put("outputType", "escoria.callable.semantic.EvidenceVerdict");
            params.put("body", """
                    var spans = operations().require("text.extract.e5-passages", ExtractEvidence.class).call(input).spans();
                    var evidence = String.join("\\n", spans.stream().map(TextSpan::text).toList());
                    return operations().require("judge.evidence.nli", EvidenceClaim.class, EvidenceVerdict.class)
                            .call(new EvidenceClaim(evidence, input.criterion()));
                    """);
            routine = request(client, "routine.save", params).path("routineId").asText();
            stop(client);
        }
        try (var client = start()) {
            var acquired = JSON.createObjectNode().put("criterion", "La producció de peces de substitució del model antic s'ha aturat.").put("maxMatches", 1);
            acquired.putArray("sources").addObject().put("sourceId", "parts bulletin").put("text", "Ja no es fabriquen recanvis per al model antic.");
            var nested = returned(client, target(routine, acquired));
            verifyNested(nested, "text.extract.e5-passages", "judge.evidence.nli");
            require(result(nested).asText().equals("SUPPORTED"), "Nested evidence processing lost its meaning");
            stop(client);
        }
        retain("e5.json", JSON.createObjectNode().put("enabled", false));
        try (var client = start()) {
            require(!available(client, "retrieve.e5") && available(client, "retrieve.prepared.e5"),
                    "Prepared E5 scoring depends on an installed model");
            var retained = result(returned(client, target("retrieve.prepared.e5", retained("dense.json"))));
            require(retained.path("hits").get(0).path("id").asText().equals("opaque/😀"),
                    "Retained E5 vectors were unusable after disabling the encoder");
            stop(client);
        }
    }

    private static void verifyNumericChoice(CoreClient client) throws Exception {
        var request = JSON.createObjectNode().put("direction", "MINIMUM");
        var quantities = request.putObject("quantities").put("item/α", "-9007199254740993.00001")
                .put("item/β", "-9007199254740993.00002").put("item/γ", "15.1");
        assertChoice(client, "choose.quantity.extreme", request, "item/β");
        assertChoice(client, "choose.quantity.extreme", request.put("direction", "MAXIMUM"), "item/γ");
        quantities.put("same quantity", "15.100");
        assertChoice(client, "choose.quantity.extreme", request, null);
        quantities.removeAll();
        assertChoice(client, "choose.quantity.extreme", request, null);
    }

    private String saveRetainedWordingRoutine(CoreClient client) throws Exception {
        var params = JSON.createObjectNode().put("displayName", "Use retained wording");
        params.putObject("declaration").put("family", REFORMULATION_FAMILY);
        String ownerPath = JSON.writeValueAsString(data.resolve("owner-wording.tsv").toString());
        params.put("body", """
                for (String line : java.nio.file.Files.readAllLines(java.nio.file.Path.of(%s))) {
                    String[] entry = line.split("\\t", 4);
                    if (entry[0].equals(input.languageTag()) && entry[1].equals(input.purpose())
                            && entry[2].equals(input.text()) && entry[3].length() <= input.maxChars()) {
                        return new ReformulationResult(entry[3]);
                    }
                }
                return new ReformulationResult("");
                """.formatted(ownerPath));
        return request(client, "routine.save", params).path("routineId").asText();
    }

    private static void verifyWordingRules(CoreClient client) throws Exception {
        String operation = "text.reformulate.rules";
        require(available(client, operation), "Wording rules require optional resources");
        var input = rewriteInput("ca", "desenvolupar quantitats", "Mira: no envieu 2 u. fins dijous.", 100);
        assertWording(client, operation, input, "");
        var rules = JSON.createObjectNode();
        var catalan = rules.putObject("rulesByLanguage").putObject("ca");
        var edits = catalan.putArray("desenvolupar quantitats");
        edits.addObject().put("pattern", "(\\d+) u\\.").put("replacement", "$1 unitats");
        edits.addObject().put("pattern", "(?<!\\d)1 unitats").put("replacement", "1 unitat");
        catalan.putArray("canviar salutació").addObject().put("pattern", "Mira:").put("replacement", "Benvolguda Mira,");
        catalan.putArray("invalid").addObject().put("pattern", "(").put("replacement", "unused");
        var saved = request(client, "settings.save",
                JSON.createObjectNode().put("group", operation).set("value", rules));
        require(!saved.path("restartRequired").asBoolean() && !saved.path("problems").isEmpty(),
                "Wording settings did not report the invalid profile or required restarting: " + saved);
        assertWording(client, operation, input, "Mira: no envieu 2 unitats fins dijous.");
        assertWording(client, operation, input.put("text", "En queda 1 u. i en calen 11 u."),
                "En queda 1 unitat i en calen 11 unitats");
        assertWording(client, operation, input.put("maxChars", 10), "");
        assertWording(client, operation, input.put("purpose", "canviar salutació").put("maxChars", 75), "");
        assertWording(client, operation, input.put("text", "Mira: abans de les 9"), "Benvolguda Mira, abans de les 9");
        assertWording(client, operation, input.put("languageTag", "en"), "");
    }

    private static void assertWording(CoreClient client, String operation, ObjectNode input, String expected)
            throws Exception {
        var observed = result(returned(client, family(REFORMULATION_FAMILY, operation, input))).path("text").asText();
        require(expected.equals(observed), "Expected wording " + expected + ", got " + observed);
    }

    private void verifyRetainedWording(CoreClient client, String routine) throws Exception {
        var file = data.resolve("owner-wording.tsv");
        var input = rewriteInput("ca", "avís breu", "La biblioteca obre a les 9.", 75);
        for (String wording : List.of("Biblioteca: obertura a les 9.", "Obertura de la biblioteca a les 9.")) {
            Files.writeString(file, "ca\tavís breu\tLa biblioteca obre a les 9.\t" + wording + "\n");
            var observed = result(returned(client, family(REFORMULATION_FAMILY, routine, input)));
            require(observed.path("text").asText().equals(wording), "Owner wording did not follow the retained file");
        }
        var absent = result(returned(client, family(REFORMULATION_FAMILY, routine,
                input.put("purpose", "avís per correu"))));
        require(absent.path("text").asText().isEmpty(), "Routine invented wording for an absent retained entry");
    }

    private static void verifyEvidencedChoice(CoreClient client) throws Exception {
        String operation = "choose.criterion.evidence";
        var choice = JSON.createObjectNode().put("criterion", "The printer can print.");
        var candidates = choice.putArray("candidates");
        candidates.addObject().put("id", "available/à").put("text", "The printer is working and can print normal copies.")
                .putArray("aliases");
        candidates.addObject().put("id", "unavailable/β").put("text", "The printer is out of toner and cannot print.")
                .putArray("aliases");

        var inspection = assertChoice(client, operation, choice, "available/à");
        verifyNested(inspection, "judge.evidence.nli", "judge.evidence.nli");

        candidates.addObject().put("id", "unknown").put("text", "").putArray("aliases");
        assertChoice(client, operation, choice, null);
        candidates.remove(2);
        candidates.addObject().put("id", "also available").put("text", "The printer is printing documents normally.")
                .putArray("aliases");
        assertChoice(client, operation, choice, null);

        var second = JSON.createObjectNode().put("criterion", "El servei circula els dissabtes.");
        second.putArray("candidates").addObject().put("id", "no service")
                .put("text", "El servei no circula els dissabtes.").putArray("aliases");
        assertChoice(client, operation, second, null);
    }

    private static JsonNode assertChoice(CoreClient client, String operation, ObjectNode input, String expected)
            throws Exception {
        var inspection = returned(client, target(operation, input));
        var selected = result(inspection).path("selectedId");
        require(expected == null ? selected.isNull() : expected.equals(selected.asText()),
                "Unexpected choice from " + operation + ": " + selected);
        return inspection;
    }

    private void verifyLocalRewrite(Path executable, Path model) throws Exception {
        retain("reformulation-local-text.json", JSON.createObjectNode().put("executablePath", executable.toString())
                .put("modelPath", model.toString()).put("threads", 4).put("contextTokens", 1024));
        try (var client = start()) {
            require(available(client, LOCAL_REWRITE), "Configured local wording method is unavailable");
            boolean changed = verifyRewrite(client, "en", "Make the instructions suitable for a polite email.",
                    "The keys must reach Mira by Friday. Do not copy the master key.", "Mira", "Friday", "master key");
            changed |= verifyRewrite(client, "es", "Redacta el aviso en una sola frase.",
                    "El aula 23 abre a las 9. La entrada norte está cerrada.", "23", "9", "norte");
            changed |= verifyRewrite(client, "ca", "Redacta un avís breu en català.",
                    "La reunió passa a dijous a les 10. La sala A3 no està disponible.", "dijous", "10", "A3");
            require(changed, "The configured optional method produced no wording changes");
            stop(client);
        }
    }

    private static boolean verifyRewrite(CoreClient client, String language, String purpose, String source,
                                      String... markers) throws Exception {
        var input = rewriteInput(language, purpose, source, 155);
        var text = result(returned(client, family(REFORMULATION_FAMILY, LOCAL_REWRITE, input))).path("text").asText();
        if (text.isEmpty()) {
            System.out.println("Reformulation " + language + ": no rewrite");
            return false;
        }
        require(text.length() <= 155 && !text.strip().equals(source.strip()),
                "Unchanged or overlength final wording: " + text);
        for (String marker : markers) require(text.contains(marker), "Reformulation lost " + marker + ": " + text);
        System.out.println("Reformulation " + language + ": " + text);
        return true;
    }

    private static ObjectNode rewriteInput(String language, String purpose, String text, int maxChars) {
        return JSON.createObjectNode().put("languageTag", language).put("purpose", purpose)
                .put("text", text).put("maxChars", maxChars);
    }

    private static void verifyDeterministicText(CoreClient client) throws Exception {
        var request = JSON.createObjectNode().put("criterion", "cost").put("maxMatches", 3);
        request.putArray("sources").addObject().put("sourceId", "invoice")
                .put("text", "💡 Cost: EUR 50.  Due: Tuesday. Cost: EUR 50.");
        var literal = result(returned(client, family("escoria.callable.text.ExtractEvidence",
                "text.extract.literal", request))).path("spans");
        require(literal.size() == 2 && literal.get(0).path("start").asInt() == 3
                        && literal.get(0).path("text").asText().equals("Cost"),
                "Literal extraction changed original UTF-16 offsets or case");
        var regex = JSON.createObjectNode().put("regex", "Cost: EUR (\\d+)").put("captureGroup", 1).put("maxMatches", 1);
        regex.set("sources", request.path("sources"));
        var captured = result(returned(client, target("text.extract.regex", regex))).path("spans");
        require(captured.size() == 1 && captured.get(0).path("text").asText().equals("50"),
                "Regex extraction lost original captured value");
        var summary = JSON.createObjectNode().put("focus", "Due").put("languageTag", "en").put("maxChars", 20);
        summary.set("sources", request.path("sources"));
        var reduced = result(returned(client, target("text.summarize.extractive", summary)));
        require(reduced.path("text").asText().equals("Due: Tuesday."), "Focused lexical summary changed: " + reduced);
        var lines = JSON.createObjectNode().put("text", " Cafè\n\n Llet ").put("form", "NUMBERED");
        require(result(returned(client, target("text.reformulate.lines", lines))).path("text").asText()
                .equals("1. Cafè\n2. Llet"), "Line formatter changed original content");
    }


    private static JsonNode e5Vector(CoreClient client, String text, String role) throws Exception {
        return result(returned(client, target("represent.e5", JSON.createObjectNode().put("text", text).put("role", role))));
    }

    private record LanguageFixture(String tag, String query, String evidence, String distractors,
                                   String premise, String claim) {}


    private JsonNode verifyLexical(CoreClient client) throws Exception {
        var path = JSON.createObjectNode().put("left", "Cafè").put("right", "  Cafe\u0300 ");
        var exact = result(returned(client, target("compare.exact", path)));
        var edit = result(returned(client, target("compare.edit", path)));
        require(exact.path("value").asDouble() == 0 && edit.path("value").asDouble() == 1, "Comparison semantics changed");

        var input = (ObjectNode) JSON.readTree("""
                {"query":"data transfer","candidates":[
                  {"id":"section/3","text":"Local data transfer","aliases":[]},
                  {"id":"section/5","text":"Nearby printer","aliases":[]},
                  {"id":"section/1","text":"Data transfer","aliases":["Transfer guide"]},
                  {"id":"section/9","text":"Data transfer","aliases":[]}]}
                """);
        var ranked = returned(client, target("rank.lexical", input));
        var order = new ArrayList<String>();
        for (JsonNode candidate : result(ranked).path("items")) order.add(candidate.path("id").asText());
        require(order.equals(List.of("section/1", "section/9", "section/3", "section/5")), "Ranks lost stable identities");

        var raw = JSON.createObjectNode().put("query", input.path("query").asText()).put("limit", 20);
        raw.set("collection", input.path("candidates"));
        require(result(returned(client, target("retrieve.lexical", raw))).path("hits").equals(result(ranked).path("items")),
                "Different raw retrieval scores for the same relevance calculation");

        var prepared = JSON.createObjectNode().put("limit", 20);
        prepared.set("query", representation(client, input.path("query").asText()));
        var rows = prepared.putArray("collection");
        for (JsonNode candidate : input.path("candidates")) {
            rows.addObject().put("id", candidate.path("id").asText())
                    .set("representation", representation(client, candidate.path("text").asText()));
        }
        retain("lexical.json", prepared);

        input.put("query", "Transfer guide");
        require(result(returned(client, target("choose.alias", input))).path("selectedId").asText().equals("section/1"),
                "Unique caller-supplied alias did not preserve the original ID");
        input.put("query", "Data transfer");
        require(result(returned(client, target("choose.alias", input))).path("selectedId").isNull(),
                "Ambiguous aliases were resolved");
        var invalid = JSON.readTree("""
                {"query":"Notes","limit":0,"collection":[{"id":"same","text":"First","aliases":[]},
                                                       {"id":"same","text":"Second","aliases":[]}]}
                """);
        var failure = invoke(client, target("retrieve.lexical", invalid));
        require(failure.path("execution").path("state").asText().equals("failed")
                        && failure.path("calls").get(0).path("exception").toString().contains("Duplicate candidate ID"),
                "Invalid candidate identity became an empty result: " + failure);
        var literal = result(returned(client, target("judge.text-condition", JSON.readTree("""
                {"evidence":"🐈a.b","criterion":{"mode":"CONTAINS_LITERAL","expression":"a.b","ignoreCase":false}}
                """))));
        require(literal.path("match").path("startInclusive").asInt() == 2
                        && literal.path("match").path("endExclusive").asInt() == 5,
                "Literal did not preserve offsets in the original UTF-16 text");
        return ranked;
    }

    private void verifyLearning(CoreClient client) throws Exception {
        var input = (ObjectNode) JSON.readTree("""
                {"text":"invoice","examples":[{"label":"invoice","text":"invoice invoice"},
                                            {"label":"meeting","text":"meeting meeting"}]}
                """);
        var nearest = returned(client, family(CLASSIFICATION_FAMILY, "classify.examples.nearest", input));
        var preferred = returned(client, family(CLASSIFICATION_FAMILY, null, input));
        require(result(nearest).path("label").asText().equals("invoice")
                        && result(preferred).path("label").asText().equals("invoice")
                        && preferred.path("calls").get(0).path("operationId").asText().equals("classify.examples.nb"),
                "Explicit and preferred alternatives were not independently callable");
        var fit = JSON.createObjectNode().set("examples", input.path("examples"));
        var model = result(returned(client, target("classify.nb.fit", fit)));
        require(model.path("labels").get(0).path("termCounts").path("invoice").asLong() == 2,
                "Fitted statistics did not preserve repeated term counts");
        retain("nb.json", model);
        assertEstimate(result(returned(client, target("estimate.median", JSON.readTree("""
                {"values":["1","2","100"]}
                """)))), 3, "2");
    }

    private static void verifyStructural(CoreClient client) throws Exception {
        var weighted = result(returned(client, target("match.weighted", JSON.readTree("""
                {"leftIds":["left A","left B"],"rightIds":["right X","right Y"],"evidence":[
                  {"leftId":"left A","rightId":"right X","weight":9},
                  {"leftId":"left A","rightId":"right Y","weight":8},
                  {"leftId":"left B","rightId":"right X","weight":8}]}
                """))));
        require(weighted.path("totalWeight").asLong() == 16 && weighted.path("matches").path("pairs").equals(JSON.readTree("""
                [{"leftId":"left A","rightId":"right Y"},{"leftId":"left B","rightId":"right X"}]
                """)), "Joint matching did not deliver the optimal original pairs: " + weighted);
        var duplicateKeys = result(returned(client, target("match.keys", JSON.readTree("""
                {"left":[{"id":"a","key":"k"},{"id":"b","key":"k"}],"right":[{"id":"x","key":"k"}]}
                """))));
        require(duplicateKeys.path("pairs").isEmpty() && duplicateKeys.path("unmatchedLeft").size() == 2
                        && duplicateKeys.path("unmatchedRight").size() == 1, "Exact matching resolved duplicate keys");

        var allocation = (ObjectNode) JSON.readTree("""
                {"items":[{"id":"a","demand":4,"eligibleDestinations":["X","Y"]},
                          {"id":"b","demand":3,"eligibleDestinations":["X","Y"]},
                          {"id":"c","demand":2,"eligibleDestinations":["X","Y"]}],
                 "destinations":[{"id":"X","capacity":5},{"id":"Y","capacity":4}],"maxNodes":100,"maxMillis":30000}
                """);
        var feasible = result(returned(client, target("allocate.feasible.search", allocation)));
        require(feasible.path("status").asText().equals("FEASIBLE") && feasible.path("placements").equals(JSON.readTree("""
                [{"itemId":"a","destinationId":"Y"},{"itemId":"b","destinationId":"X"},{"itemId":"c","destinationId":"X"}]
                """)), "Allocation did not find the full witness after backtracking");
        allocation.put("maxNodes", 1);
        var limited = result(returned(client, target("allocate.feasible.search", allocation)));
        require(limited.path("status").asText().equals("NODE_LIMIT") && limited.path("placements").isEmpty(),
                "Node-limited search returned an unproven outcome");
        allocation.put("maxNodes", 100);
        ((ObjectNode) allocation.withArray("destinations").get(0)).put("capacity", 3);
        var impossible = result(returned(client, target("allocate.feasible.search", allocation)));
        require(impossible.path("status").asText().equals("INFEASIBLE") && impossible.path("placements").isEmpty(),
                "Infeasible allocation returned placements");
    }

    private static String saveMixedRoutine(CoreClient client) throws Exception {
        var params = JSON.createObjectNode().put("displayName", "Estimate changed line length");
        params.putObject("declaration").put("inputType", "escoria.callable.files.TextVersions")
                .put("outputType", "escoria.callable.learning.Estimate");
        params.put("body", """
                var edits = operations().require("text.line-edits.myers", IdentifyLineEdits.class).call(input);
                var lengths = new java.util.ArrayList<java.math.BigDecimal>();
                for (var edit : edits.edits()) {
                    for (String line : input.after().subList(edit.after().startInclusive(), edit.after().endExclusive())) {
                        lengths.add(java.math.BigDecimal.valueOf(line.length()));
                    }
                }
                return operations().require("estimate.mean", Observations.class, Estimate.class)
                        .call(new Observations(lengths));
                """);
        var saved = request(client, "routine.save", params);
        String id = saved.path("routineId").asText();
        require(!id.isBlank(), "Routine was not saved: " + saved);
        return id;
    }

    private static void verifyNested(JsonNode execution, String... ids) {
        var calls = execution.path("calls");
        require(calls.size() == ids.length + 1, "Nested calls were not observable: " + calls);
        for (int i = 0; i < ids.length; i++) {
            var nested = calls.get(i + 1);
            require(nested.path("operationId").asText().equals(ids[i])
                            && nested.path("parentCallId").equals(calls.get(0).path("callId")),
                    "Nested call lost the original operation or parent: " + nested);
        }
    }

    private static void assertEstimate(JsonNode result, long count, String value) {
        require(result.path("count").asLong() == count && result.path("value").isTextual()
                        && new BigDecimal(result.path("value").textValue()).compareTo(new BigDecimal(value)) == 0,
                "Estimate changed the count or decimal value: " + result);
    }

    private void retain(String file, JsonNode value) throws IOException {
        Files.writeString(data.resolve(file), value.toString());
    }

    private JsonNode retained(String file) throws IOException {
        return JSON.readTree(Files.readString(data.resolve(file)));
    }

    private static JsonNode representation(CoreClient client, String text) throws Exception {
        return result(returned(client, target("represent.lexical", JSON.createObjectNode().put("text", text))));
    }

    private static boolean available(CoreClient client, String id) throws Exception {
        for (JsonNode row : request(client, "operation.list", JSON.createObjectNode()).path("operations")) {
            if (id.equals(row.path("operationId").asText())) return row.path("available").asBoolean();
        }
        throw new AssertionError("Missing registration: " + id);
    }

    private CoreClient start() throws Exception {
        String java = ProcessHandle.current().info().command().orElseThrow();
        var command = packaged ? List.of(coreLocation, "--data-dir", data.toString())
                : List.of(java, "--enable-native-access=ALL-UNNAMED", "-cp", coreLocation,
                           "escoria.core.CoreMain", "--data-dir", data.toString());
        core = new ProcessBuilder(command).inheritIO().start();
        long deadline = deadline();
        while (System.nanoTime() < deadline) {
            require(core.isAlive(), "Core stopped before connection: " + core);
            try {
                return CoreClient.attach(data, ignored -> {});
            } catch (IOException starting) {
                Thread.sleep(25);
            }
        }
        throw new AssertionError("Could not reach the core");
    }

    private void stop(CoreClient client) throws Exception {
        request(client, "core.stop", JSON.createObjectNode());
        require(core.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS) && core.exitValue() == 0, "Core did not stop");
    }

    private static long deadline() {
        return System.nanoTime() + TimeUnit.SECONDS.toNanos(TIMEOUT_SECONDS);
    }

    private static ObjectNode target(String id, JsonNode input) {
        var params = JSON.createObjectNode().put("operationId", id);
        params.putObject("arguments").set("input", input);
        return params;
    }

    private static ObjectNode family(String type, String id, JsonNode input) {
        var params = JSON.createObjectNode().put("family", type);
        if (id != null) params.put("implementationId", id);
        params.putObject("arguments").set("input", input);
        return params;
    }

    private static JsonNode request(CoreClient client, String method, ObjectNode params) throws Exception {
        return client.request(method, params).get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
    }

    private static JsonNode invoke(CoreClient client, ObjectNode params) throws Exception {
        String id = request(client, "operation.invoke", params).path("executionId").asText();
        return waitForInvocation(client, id);
    }

    private static JsonNode waitForInvocation(CoreClient client, String id) throws Exception {
        long deadline = deadline();
        while (System.nanoTime() < deadline) {
            var inspection = inspect(client, id);
            String state = inspection.path("execution").path("state").asText();
            if (state.equals("returned") || state.equals("failed")) return inspection;
            Thread.sleep(20);
        }
        throw new AssertionError("Execution did not complete: " + id);
    }

    private static JsonNode returned(CoreClient client, ObjectNode params) throws Exception {
        var outcome = invoke(client, params);
        require(outcome.path("execution").path("state").asText().equals("returned"), "Call failed: " + outcome);
        return outcome;
    }

    private static JsonNode inspect(CoreClient client, String execution) throws Exception {
        return request(client, "execution.inspect", JSON.createObjectNode().put("executionId", execution));
    }

    private static JsonNode result(JsonNode finished) {
        return finished.path("calls").get(0).path("result");
    }

    private static void require(boolean passed, String message) {
        if (!passed) throw new AssertionError(message);
    }
}
