package escoria.dashboard;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TitledPane;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeTableView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;

/** Side-by-side inspection of the selected executions, including recorded preparation runs. */
final class ComparisonView {
    private ComparisonView() {}

    static Node render(List<JsonNode> inspections, JsonNode catalog) {
        if (inspections.isEmpty()) return OutcomeView.notice("Select executions to compare.");
        var runs = inspections.stream().map(Run::new).toList();
        var input = runs.getFirst().call().path("input");
        boolean commonInput = runs.size() > 1 && !input.isMissingNode()
                && runs.stream().allMatch(run -> input.equals(run.call().path("input")));
        var measure = OutcomeView.section("Run durations", durations(runs));
        var comparison = OutcomeView.group(measure);
        if (commonInput) {
            var common = new TitledPane("Common recorded input", OutcomeView.argument(runs.getFirst().call()));
            common.setExpanded(false);
            comparison.getChildren().add(common);
        }
        var rankingRuns = runs.stream().filter(run -> isRanking(run.call().path("result"))).toList();
        if (rankingRuns.size() > 1) {
            comparison.getChildren().add(OutcomeView.section("Returned ranks by candidate ID", alignRanks(rankingRuns)));
        }
        var panels = new HBox(12);
        panels.setFillHeight(true);
        for (var run : runs) {
            var panel = runPanel(run, commonInput, catalog);
            panel.setMinWidth(300);
            panel.setPrefWidth(390);
            panel.setMaxWidth(Double.MAX_VALUE);
            HBox.setHgrow(panel, Priority.ALWAYS);
            panels.getChildren().add(panel);
        }
        comparison.getChildren().add(panels);
        comparison.setPadding(new Insets(10));
        var scroll = new ScrollPane(comparison);
        scroll.setFitToWidth(true);
        scroll.setPannable(true);
        return scroll;
    }

    private record Run(JsonNode inspection, JsonNode execution, JsonNode call) {
        Run(JsonNode inspection) {
            this(inspection, inspection.path("execution"), OutcomeView.rootCall(inspection));
        }

        String name() {
            return execution.path("name").asText(operation());
        }

        String operation() {
            return execution.path("operationId").asText();
        }
    }

    private static Node durations(List<Run> runs) {
        var rows = new ArrayList<JsonNode>();
        for (var run : runs) {
            rows.add(JsonNodeFactory.instance.objectNode()
                    .put("run", run.name())
                    .put("operation", run.operation())
                    .put("purpose", purpose(run.operation()))
                    .put("start", run.execution().path("startedAt").asText())
                    .put("state", OutcomeView.state(run.execution().path("state").asText()))
                    .put("duration", OutcomeView.elapsed(run.call())));
        }
        return OutcomeView.table(rows, OutcomeView.field("Run", "run"), OutcomeView.field("Callable", "operation"),
                OutcomeView.field("Role", "purpose"), OutcomeView.field("Started", "start"),
                OutcomeView.field("State", "state"), OutcomeView.field("Inclusive body time", "duration"));
    }

    private static String purpose(String operation) {
        if (operation.equals("classify.nb.fit") || operation.equals("estimate.mean.update")
                || operation.startsWith("represent.")) return "Preparation";
        if (operation.equals("classify.nb.fitted") || operation.equals("estimate.mean.prepared")
                || operation.startsWith("retrieve.prepared.")) return "Reuse";
        return "—";
    }

    private static boolean isRanking(JsonNode result) {
        return result.path("items").isArray() || result.path("hits").isArray();
    }

    private record Rank(int index, String measure, String value) {}

    private static Node alignRanks(List<Run> runs) {
        var candidates = new LinkedHashSet<String>();
        var rankings = new ArrayList<LinkedHashMap<String, Rank>>();
        for (var run : runs) {
            var ranking = new LinkedHashMap<String, Rank>();
            var rows = OutcomeView.rankedRows(run.call().path("result"));
            for (int i = 0; i < rows.size(); i++) {
                var row = rows.get(i);
                var id = row.path("id").asText();
                var score = row.path("score");
                candidates.add(id);
                ranking.put(id, new Rank(i + 1, OutcomeView.display(score.path("measure")),
                        OutcomeView.display(score.path("value"))));
            }
            rankings.add(ranking);
        }
        var columns = new ArrayList<OutcomeView.Column>();
        columns.add(new OutcomeView.Column("Candidate ID", JsonNode::asText));
        for (int index = 0; index < runs.size(); index++) {
            var run = runs.get(index);
            var ranking = rankings.get(index);
            String header = (index + 1) + ". " + run.operation();
            columns.add(new OutcomeView.Column(header + " rank", row -> {
                var rank = ranking.get(row.textValue());
                return rank == null ? "—" : Integer.toString(rank.index());
            }));
            columns.add(new OutcomeView.Column(header + " measure", row -> {
                var rank = ranking.get(row.textValue());
                return rank == null ? "—" : rank.measure();
            }));
            columns.add(new OutcomeView.Column(header + " score", row -> {
                var rank = ranking.get(row.textValue());
                return rank == null ? "—" : rank.value();
            }));
        }
        List<JsonNode> rows = candidates.stream().map(id -> (JsonNode) JsonNodeFactory.instance.textNode(id)).toList();
        return OutcomeView.table(rows, columns.toArray(OutcomeView.Column[]::new));
    }

    private static VBox runPanel(Run run, boolean commonInput, JsonNode catalog) {
        var call = run.call();
        var body = OutcomeView.group(
                OutcomeView.notice(run.operation() + " · " + OutcomeView.state(run.execution().path("state").asText())),
                OutcomeView.notice(OutcomeView.display(run.execution().path("startedAt"))
                        + " · " + OutcomeView.elapsed(call)));
        if (!commonInput) body.getChildren().add(OutcomeView.section("Recorded input", OutcomeView.argument(call)));
        body.getChildren().add(OutcomeView.section("Outcome", OutcomeView.render(run.operation(), call, catalog)));
        var calls = new TreeTableView<JsonNode>();
        ExecutionInspector.configureTree(calls);
        calls.setRoot(ExecutionInspector.buildTree(OutcomeView.rows(run.inspection().path("calls")),
                new LinkedHashMap<String, TreeItem<JsonNode>>()));
        calls.setPrefHeight(220);
        var selectedCall = OutcomeView.group();
        calls.getSelectionModel().selectedItemProperty().addListener((observable, old, selected) -> {
            selectedCall.getChildren().clear();
            if (selected == null) return;
            var nested = selected.getValue();
            selectedCall.getChildren().addAll(OutcomeView.section("Selected call input", OutcomeView.argument(nested)),
                    OutcomeView.section("Selected call outcome",
                            OutcomeView.render(nested.path("operationId").asText(), nested, catalog)));
        });
        body.getChildren().addAll(OutcomeView.section("Calls", calls), selectedCall);
        return OutcomeView.section(run.name(), body);
    }
}
