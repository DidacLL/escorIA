package escoria.proofs.cp2;

import escoria.proofs.cp2.CallObservationNode.Status;
import javafx.animation.AnimationTimer;
import javafx.animation.PauseTransition;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.geometry.Insets;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeTableCell;
import javafx.scene.control.TreeTableColumn;
import javafx.scene.control.TreeTableView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.util.Duration;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

public class Cp2TreeTableProofApp extends Application {

    private static final int DETAIL_PREVIEW_CAP_CHARS = 4096;
    private static final double FIXED_CELL_HEIGHT = 28.0;

    public sealed interface BurstUpdate permits StatusUpdate, AddChildUpdate, AddUnboundUpdate {
    }

    public record StatusUpdate(String callId, Status status, long elapsedNanos, String newExitPayload, List<String> effects)
            implements BurstUpdate {
    }

    public record AddChildUpdate(String parentCallId, CallObservationNode childNode) implements BurstUpdate {
    }

    public record AddUnboundUpdate(CallObservationNode unboundNode) implements BurstUpdate {
    }

    @Override
    public void start(Stage stage) {
        AtomicReference<Throwable> uncaught = new AtomicReference<>();
        Thread.currentThread().setUncaughtExceptionHandler((t, e) -> uncaught.set(e));

        TreeItem<CallObservationNode> virtualRoot = new TreeItem<>(null);
        Map<String, TreeItem<CallObservationNode>> indexByCallId = new HashMap<>();
        List<String> updatableCallIds = new ArrayList<>();
        List<String> expandableParentIds = new ArrayList<>();

        String largePayload56KB = buildLargeJsonPayload(56_320);

        int initialTotal = populateInitialTree(virtualRoot, indexByCallId, updatableCallIds, expandableParentIds, largePayload56KB);

        TreeTableView<CallObservationNode> treeTable = new TreeTableView<>(virtualRoot);
        treeTable.setShowRoot(false);
        treeTable.setFixedCellSize(FIXED_CELL_HEIGHT);
        treeTable.setColumnResizePolicy(TreeTableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);

        TreeTableColumn<CallObservationNode, String> opCol = new TreeTableColumn<>("Operation / Implementation");
        opCol.setPrefWidth(360);
        opCol.setCellValueFactory(p -> {
            CallObservationNode n = p.getValue().getValue();
            return new ReadOnlyStringWrapper(n == null ? "" : n.displayOperationLabel());
        });
        opCol.setCellFactory(col -> singleLineCell());

        TreeTableColumn<CallObservationNode, String> statusCol = new TreeTableColumn<>("Status");
        statusCol.setPrefWidth(110);
        statusCol.setCellValueFactory(p -> {
            CallObservationNode n = p.getValue().getValue();
            return new ReadOnlyStringWrapper(n == null ? "" : n.getStatus().name());
        });
        statusCol.setCellFactory(col -> singleLineCell());

        TreeTableColumn<CallObservationNode, String> durCol = new TreeTableColumn<>("Duration");
        durCol.setPrefWidth(100);
        durCol.setCellValueFactory(p -> {
            CallObservationNode n = p.getValue().getValue();
            return new ReadOnlyStringWrapper(n == null ? "" : String.format("%.2f ms", n.getElapsedNanos() / 1_000_000.0));
        });
        durCol.setCellFactory(col -> singleLineCell());

        TreeTableColumn<CallObservationNode, String> metaCol = new TreeTableColumn<>("Payload & Effects");
        metaCol.setPrefWidth(220);
        metaCol.setCellValueFactory(p -> {
            CallObservationNode n = p.getValue().getValue();
            return new ReadOnlyStringWrapper(n == null ? "" : n.summaryPreview());
        });
        metaCol.setCellFactory(col -> singleLineCell());

        treeTable.getColumns().add(opCol);
        treeTable.getColumns().add(statusCol);
        treeTable.getColumns().add(durCol);
        treeTable.getColumns().add(metaCol);

        // Bounded Detail Inspector Pane
        Label detailIdentityLabel = new Label("Select a CallObservation node...");
        Label detailTruncationBanner = new Label("");
        detailTruncationBanner.setStyle("-fx-text-fill: #9a4d00; -fx-font-weight: bold;");
        TextArea detailPayloadArea = new TextArea();
        detailPayloadArea.setEditable(false);
        detailPayloadArea.setWrapText(true);
        detailPayloadArea.setPrefRowCount(8);
        Label detailEffectsLabel = new Label("Reported effects: (none)");

        VBox detailPane = new VBox(6,
                new Label("CallDetailInspectorPane (Bounded Preview)"),
                detailIdentityLabel,
                detailTruncationBanner,
                detailPayloadArea,
                detailEffectsLabel
        );
        detailPane.setPadding(new Insets(8));

        treeTable.getSelectionModel().selectedItemProperty().addListener((obs, oldItem, newItem) -> {
            if (newItem == null || newItem.getValue() == null) {
                return;
            }
            CallObservationNode node = newItem.getValue();
            detailIdentityLabel.setText(String.format(
                    "callId=%s | parent=%s | exec=%s | unbound=%s | thread=%s | elapsed=%.2f ms",
                    node.getCallId(),
                    node.getParentCallId(),
                    node.getExecutionId(),
                    node.isUnboundThread(),
                    node.getThreadName(),
                    node.getElapsedNanos() / 1_000_000.0
            ));
            String fullOut = node.getExitOutcomePayload() != null ? node.getExitOutcomePayload() : "";
            if (fullOut.length() > DETAIL_PREVIEW_CAP_CHARS) {
                detailTruncationBanner.setText(String.format(
                        "PARTIAL TEXT — showing %,d of %,d UTF-16 chars",
                        DETAIL_PREVIEW_CAP_CHARS, fullOut.length()
                ));
                detailPayloadArea.setText(fullOut.substring(0, DETAIL_PREVIEW_CAP_CHARS));
            } else {
                detailTruncationBanner.setText("EXACT — " + fullOut.length() + " chars");
                detailPayloadArea.setText(fullOut);
            }
            detailEffectsLabel.setText("Reported effects: " +
                    (node.getReportedEffects().isEmpty() ? "(none)" : String.join(", ", node.getReportedEffects())));
        });

        SplitPane split = new SplitPane(treeTable, detailPane);
        split.setOrientation(javafx.geometry.Orientation.VERTICAL);
        split.setDividerPositions(0.66);

        Label statusLabel = new Label("Initial nodes: " + initialTotal);
        HBox header = new HBox(12, new Label("CP-2: Virtualized TreeTableView + Coalesced FX Updates"), statusLabel);
        header.setPadding(new Insets(8));

        BorderPane root = new BorderPane(split);
        root.setTop(header);

        Scene scene = new Scene(root, 1000, 700);
        stage.setTitle("escorIA CP-2 Proof — TreeTableView & Coalesced Updates");
        stage.setScene(scene);
        stage.show();

        boolean interactive = getParameters().getRaw().contains("--interactive");

        PauseTransition startDelay = new PauseTransition(Duration.millis(150));
        startDelay.setOnFinished(e -> runBurstProof(
                stage, treeTable, virtualRoot, indexByCallId, updatableCallIds, expandableParentIds,
                largePayload56KB, detailTruncationBanner, detailPayloadArea, statusLabel,
                initialTotal, uncaught, interactive
        ));
        startDelay.play();
    }

    private void runBurstProof(
            Stage stage,
            TreeTableView<CallObservationNode> treeTable,
            TreeItem<CallObservationNode> virtualRoot,
            Map<String, TreeItem<CallObservationNode>> indexByCallId,
            List<String> updatableCallIds,
            List<String> expandableParentIds,
            String largePayload56KB,
            Label detailTruncationBanner,
            TextArea detailPayloadArea,
            Label statusLabel,
            int initialTotal,
            AtomicReference<Throwable> uncaught,
            boolean interactive
    ) {
        AtomicInteger pulseCount = new AtomicInteger();
        AtomicLong lastPulseNanos = new AtomicLong(System.nanoTime());
        AtomicLong maxPulseGapNanos = new AtomicLong(0);

        AnimationTimer pulseMonitor = new AnimationTimer() {
            @Override
            public void handle(long now) {
                long prev = lastPulseNanos.getAndSet(now);
                long gap = now - prev;
                maxPulseGapNanos.accumulateAndGet(gap, Math::max);
                pulseCount.incrementAndGet();
            }
        };
        pulseMonitor.start();

        UpdateCoalescer<BurstUpdate> coalescer = new UpdateCoalescer<>(60, batch -> {
            boolean needRefresh = false;
            for (BurstUpdate u : batch) {
                switch (u) {
                    case StatusUpdate su -> {
                        TreeItem<CallObservationNode> item = indexByCallId.get(su.callId());
                        if (item != null && item.getValue() != null) {
                            item.getValue().updateOutcome(su.status(), su.elapsedNanos(), su.newExitPayload(), su.effects());
                            needRefresh = true;
                        }
                    }
                    case AddChildUpdate cu -> {
                        TreeItem<CallObservationNode> parent = indexByCallId.get(cu.parentCallId());
                        if (parent != null) {
                            TreeItem<CallObservationNode> childItem = new TreeItem<>(cu.childNode());
                            parent.getChildren().add(childItem);
                            indexByCallId.put(cu.childNode().getCallId(), childItem);
                        }
                    }
                    case AddUnboundUpdate uu -> {
                        TreeItem<CallObservationNode> item = new TreeItem<>(uu.unboundNode());
                        virtualRoot.getChildren().add(item);
                        indexByCallId.put(uu.unboundNode().getCallId(), item);
                    }
                }
            }
            if (needRefresh) {
                treeTable.refresh();
            }
        });

        long burstStartNanos = System.nanoTime();
        int totalBurstUpdates = 600;
        int workerThreads = 4;
        CountDownLatch producersDone = new CountDownLatch(workerThreads);

        for (int w = 0; w < workerThreads; w++) {
            final int workerId = w;
            Thread.ofPlatform().name("cp2-burst-worker-" + w).daemon(true).start(() -> {
                try {
                    int perWorker = totalBurstUpdates / workerThreads; // 150 each
                    for (int i = 0; i < perWorker; i++) {
                        int globalIdx = workerId * perWorker + i;
                        if (globalIdx < 400) {
                            String targetId = updatableCallIds.get(globalIdx % updatableCallIds.size());
                            Status st = (globalIdx % 10 == 0) ? Status.THROWN : Status.RETURNED;
                            String payload = (globalIdx % 25 == 0)
                                    ? largePayload56KB
                                    : "{\"status\":\"ok\",\"seq\":" + globalIdx + "}";
                            coalescer.submit(new StatusUpdate(
                                    targetId,
                                    st,
                                    1_500_000L + globalIdx * 10_000L,
                                    payload,
                                    List.of("files.write-text#" + globalIdx)
                            ));
                        } else if (globalIdx < 580) {
                            String parentId = expandableParentIds.get(globalIdx % expandableParentIds.size());
                            String newCallId = "c-burst-" + globalIdx;
                            CallObservationNode child = new CallObservationNode(
                                    "exec-1",
                                    newCallId,
                                    parentId,
                                    false,
                                    "core-exec-pool-" + workerId,
                                    "text.summarize.extractive",
                                    "text.summarize.extractive",
                                    Status.RETURNED,
                                    4_200_000L,
                                    "{\"text\":\"chunk-" + globalIdx + "\"}",
                                    largePayload56KB,
                                    List.of("summary.produced")
                            );
                            coalescer.submit(new AddChildUpdate(parentId, child));
                        } else {
                            String unboundId = "c-unbound-burst-" + globalIdx;
                            CallObservationNode unbound = new CallObservationNode(
                                    "<unbound-thread>",
                                    unboundId,
                                    null,
                                    true,
                                    "owner-thread-" + workerId,
                                    "files.read-text",
                                    "files.read-text",
                                    Status.RETURNED,
                                    900_000L,
                                    "{\"path\":\"C:\\\\data\\\\note.txt\"}",
                                    "{\"content\":\"unbound call " + globalIdx + "\"}",
                                    List.of()
                            );
                            coalescer.submit(new AddUnboundUpdate(unbound));
                        }

                        if (i % 5 == 0) {
                            Thread.sleep(10);
                        }
                    }
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                } finally {
                    producersDone.countDown();
                }
            });
        }

        // Wait off-FX-thread for producers, then flush and assert on FX thread
        Thread.ofVirtual().name("cp2-coordinator").start(() -> {
            try {
                producersDone.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            coalescer.flushNowOnFxThread(() -> {
                long burstElapsedMs = (System.nanoTime() - burstStartNanos) / 1_000_000L;
                pulseMonitor.stop();
                coalescer.close();

                try {
                    int finalNodeCount = countNodes(virtualRoot);
                    long unboundCount = virtualRoot.getChildren().stream()
                            .filter(ti -> ti.getValue() != null && ti.getValue().isUnboundThread())
                            .count();

                    // Scroll & select a 56 KB node to verify virtualization + bounded detail pane
                    TreeItem<CallObservationNode> largeItem = indexByCallId.get(updatableCallIds.get(0));
                    treeTable.scrollTo(650);
                    treeTable.getSelectionModel().select(largeItem);

                    assertTrue(initialTotal >= 1000, "Initial nodes must be >= 1000, got " + initialTotal);
                    assertTrue(finalNodeCount >= 1200, "Final nodes must be >= 1200, got " + finalNodeCount);
                    assertTrue(unboundCount >= 6, "Expected >= 6 <unbound-thread> top-level nodes, got " + unboundCount);
                    assertTrue(coalescer.getSubmittedCount() == totalBurstUpdates,
                            "Expected submitted=" + totalBurstUpdates + ", got " + coalescer.getSubmittedCount());
                    assertTrue(coalescer.getDrainedItemCount() == totalBurstUpdates,
                            "Expected drained=" + totalBurstUpdates + ", got " + coalescer.getDrainedItemCount());
                    assertTrue(coalescer.getFxRunnableCount() > 0 && coalescer.getFxRunnableCount() < 40,
                            "Expected coalesced FX runnables << 600, got " + coalescer.getFxRunnableCount());
                    assertTrue(treeTable.getFixedCellSize() == FIXED_CELL_HEIGHT, "Fixed cell size must remain 28.0");
                    assertTrue(detailTruncationBanner.getText().startsWith("PARTIAL TEXT"),
                            "Expected bounded detail truncation banner, got: " + detailTruncationBanner.getText());
                    assertTrue(detailPayloadArea.getText().length() == DETAIL_PREVIEW_CAP_CHARS,
                            "Expected detail preview capped at " + DETAIL_PREVIEW_CAP_CHARS + ", got " + detailPayloadArea.getText().length());
                    assertTrue(uncaught.get() == null, "Unexpected uncaught exception: " + uncaught.get());

                    double ratio = (double) coalescer.getSubmittedCount() / coalescer.getFxRunnableCount();
                    double fxApplyMs = coalescer.getTotalFxApplyNanos() / 1_000_000.0;
                    double maxPulseGapMs = maxPulseGapNanos.get() / 1_000_000.0;

                    System.out.println("CP2_INITIAL_NODES=" + initialTotal);
                    System.out.println("CP2_FINAL_NODES=" + finalNodeCount);
                    System.out.println("CP2_UNBOUND_TOP_LEVEL_NODES=" + unboundCount);
                    System.out.println("CP2_LARGE_PAYLOAD_CHARS=" + largePayload56KB.length());
                    System.out.println("CP2_DETAIL_PREVIEW_CHARS=" + detailPayloadArea.getText().length());
                    System.out.println("CP2_UPDATES_SUBMITTED=" + coalescer.getSubmittedCount());
                    System.out.println("CP2_UPDATES_DRAINED=" + coalescer.getDrainedItemCount());
                    System.out.println("CP2_FX_RUNNABLES=" + coalescer.getFxRunnableCount());
                    System.out.println(String.format(Locale.ROOT, "CP2_COALESCING_RATIO=%.2fx", ratio));
                    System.out.println("CP2_BURST_ELAPSED_MS=" + burstElapsedMs);
                    System.out.println(String.format(Locale.ROOT, "CP2_TOTAL_FX_APPLY_MS=%.2f", fxApplyMs));
                    System.out.println("CP2_FX_PULSES_OBSERVED=" + pulseCount.get());
                    System.out.println(String.format(Locale.ROOT, "CP2_MAX_FX_PULSE_GAP_MS=%.2f", maxPulseGapMs));
                    System.out.println("CP2_FIXED_CELL_SIZE=" + treeTable.getFixedCellSize());
                    System.out.println("CP2_ALL_PASSED=true");

                    statusLabel.setText(String.format(Locale.ROOT,
                            "PASSED: %d nodes | %d updates -> %d FX batches (%.1fx)",
                            finalNodeCount, coalescer.getSubmittedCount(), coalescer.getFxRunnableCount(), ratio
                    ));

                    if (!interactive) {
                        PauseTransition exitDelay = new PauseTransition(Duration.millis(250));
                        exitDelay.setOnFinished(ev -> {
                            stage.close();
                            Platform.exit();
                        });
                        exitDelay.play();
                    }
                } catch (Throwable t) {
                    t.printStackTrace();
                    System.err.println("CP2_FAILED=" + t);
                    if (!interactive) {
                        stage.close();
                        Platform.exit();
                        System.exit(1);
                    }
                }
            });
        });
    }

    private static int populateInitialTree(
            TreeItem<CallObservationNode> virtualRoot,
            Map<String, TreeItem<CallObservationNode>> indexByCallId,
            List<String> updatableCallIds,
            List<String> expandableParentIds,
            String largePayload56KB
    ) {
        int count = 0;
        // 4 top-level executions, each with 5 branches * 5 sub-branches * 9 leaves = 4 * (1 + 5 + 25 + 225) = 1,024 nodes
        for (int e = 0; e < 4; e++) {
            String execId = "exec-" + (e + 1);
            String rootCallId = "c-root-" + e;
            CallObservationNode rootNode = new CallObservationNode(
                    execId, rootCallId, null, false, "core-exec-" + e,
                    "routine.batch-pipeline", "routine.batch-pipeline",
                    Status.IN_PROGRESS, 0L,
                    "{\"batch\":\"" + execId + "\"}",
                    largePayload56KB,
                    List.of("pipeline.started")
            );
            TreeItem<CallObservationNode> rootItem = new TreeItem<>(rootNode);
            rootItem.setExpanded(true);
            virtualRoot.getChildren().add(rootItem);
            indexByCallId.put(rootCallId, rootItem);
            count++;

            for (int b = 0; b < 5; b++) {
                String bId = rootCallId + "-b" + b;
                CallObservationNode bNode = new CallObservationNode(
                        execId, bId, rootCallId, false, "core-exec-" + e,
                        "documents.text", "documents.text.pdf",
                        Status.RETURNED, 12_300_000L,
                        "{\"page\":" + b + "}", largePayload56KB, List.of()
                );
                TreeItem<CallObservationNode> bItem = new TreeItem<>(bNode);
                bItem.setExpanded(e == 0 && b == 0);
                rootItem.getChildren().add(bItem);
                indexByCallId.put(bId, bItem);
                expandableParentIds.add(bId);
                count++;

                for (int s = 0; s < 5; s++) {
                    String sId = bId + "-s" + s;
                    CallObservationNode sNode = new CallObservationNode(
                            execId, sId, bId, false, "core-exec-" + e,
                            "recognition.ocr.tesseract", "recognition.ocr.tesseract",
                            Status.IN_PROGRESS, 5_000_000L,
                            "{\"dpi\":200}", largePayload56KB, List.of()
                    );
                    TreeItem<CallObservationNode> sItem = new TreeItem<>(sNode);
                    bItem.getChildren().add(sItem);
                    indexByCallId.put(sId, sItem);
                    updatableCallIds.add(sId);
                    count++;

                    for (int l = 0; l < 9; l++) {
                        String lId = sId + "-l" + l;
                        CallObservationNode lNode = new CallObservationNode(
                                execId, lId, sId, false, "core-exec-" + e,
                                "choose.ranked.lexical", "choose.ranked.lexical",
                                Status.IN_PROGRESS, 850_000L,
                                "{\"candidate\":" + l + "}",
                                (l == 0) ? largePayload56KB : "{\"choice\":\"ok-" + l + "\"}",
                                List.of()
                        );
                        TreeItem<CallObservationNode> lItem = new TreeItem<>(lNode);
                        sItem.getChildren().add(lItem);
                        indexByCallId.put(lId, lItem);
                        updatableCallIds.add(lId);
                        count++;
                    }
                }
            }
        }

        // 6 explicit <unbound-thread> top-level nodes (parentCallId == null, unboundThread == true)
        for (int u = 0; u < 6; u++) {
            String uId = "c-unbound-init-" + u;
            CallObservationNode uNode = new CallObservationNode(
                    "<unbound-thread>", uId, null, true, "owner-spawned-" + u,
                    "files.write-text", "files.write-text",
                    Status.RETURNED, 2_100_000L,
                    "{\"path\":\"C:\\\\escoria\\\\out-" + u + ".txt\"}",
                    "{\"bytesWritten\":128}",
                    List.of("files.write-text")
            );
            TreeItem<CallObservationNode> uItem = new TreeItem<>(uNode);
            virtualRoot.getChildren().add(uItem);
            indexByCallId.put(uId, uItem);
            count++;
        }
        return count;
    }

    private static int countNodes(TreeItem<?> root) {
        int sum = 0;
        for (TreeItem<?> child : root.getChildren()) {
            sum += 1 + countNodes(child);
        }
        return sum;
    }

    private static TreeTableCell<CallObservationNode, String> singleLineCell() {
        return new TreeTableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setGraphic(null);
                } else {
                    setText(item);
                    setGraphic(null);
                }
            }
        };
    }

    private static String buildLargeJsonPayload(int targetChars) {
        String chunk = "{\"token\":\"escoria_ocr_word\",\"confidence\":0.987,\"bbox\":[120,240,64,22]},";
        StringBuilder sb = new StringBuilder(targetChars + 128);
        sb.append("{\"items\":[");
        while (sb.length() < targetChars) {
            sb.append(chunk);
        }
        sb.append("{\"end\":true}]}");
        return sb.toString();
    }

    private static void assertTrue(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    public static void main(String[] args) {
        launch(args);
    }
}
