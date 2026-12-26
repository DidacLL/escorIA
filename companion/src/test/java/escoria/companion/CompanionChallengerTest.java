package escoria.companion;

import escoria.companion.CompanionMorphology.PupilShape;
import escoria.companion.UnfoldGeometry.StageBounds;
import escoria.companion.UnfoldGeometry.UnfoldFrame;
import escoria.protocol.LocalProtocol;
import escoria.protocol.Notification;
import escoria.protocol.NotificationResponse;
import escoria.protocol.Request;
import escoria.protocol.Response;
import java.io.EOFException;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import javafx.application.Platform;
import javafx.geometry.Rectangle2D;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuItem;
import javafx.scene.control.TextField;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.PickResult;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.util.Duration;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CompanionChallengerTest {

    @BeforeAll
    static void initJavaFx() {
        try {
            Platform.startup(() -> {});
        } catch (IllegalStateException alreadyStarted) {
            // Already running.
        } catch (UnsupportedOperationException noDisplay) {
            Assumptions.abort("JavaFX display unavailable: " + noDisplay.getMessage());
        }
        Platform.setImplicitExit(false);
    }

    private static <T> T onFxThread(Supplier<T> action) {
        if (Platform.isFxApplicationThread()) {
            return action.get();
        }
        var future = new CompletableFuture<T>();
        Platform.runLater(() -> {
            try {
                future.complete(action.get());
            } catch (Throwable t) {
                future.completeExceptionally(t);
            }
        });
        try {
            return future.get(15, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException(e);
        } catch (java.util.concurrent.ExecutionException e) {
            throw new RuntimeException(e.getCause());
        } catch (java.util.concurrent.TimeoutException e) {
            throw new RuntimeException("Timed out waiting for FX thread", e);
        }
    }

    // -------------------------------------------------------------------------
    // Probe 2: Companion.java App Lifecycle & Loopback CoreServer E2E
    // -------------------------------------------------------------------------

    @Test
    void companionLifecyclePollingDragPreferencePreservationPersistenceAndShutdown(
        @TempDir Path tempDir
    ) throws Exception {
        ServerSocket serverSocket;
        try {
            serverSocket = new ServerSocket(LocalProtocol.PORT, 16, InetAddress.getLoopbackAddress());
        } catch (IOException portBusy) {
            Assumptions.abort("Loopback port " + LocalProtocol.PORT + " is already in use: " + portBusy.getMessage());
            return;
        }

        var mapper = JsonMapper.builder().build();
        var pending = new CopyOnWriteArrayList<Notification>();
        var noticeId = UUID.randomUUID();
        var questionId = UUID.randomUUID();
        pending.add(new Notification(noticeId, UUID.randomUUID(), "Run finished", false, Instant.now()));
        pending.add(new Notification(questionId, UUID.randomUUID(), "Confirm step?", true, Instant.now()));

        var pollCount = new AtomicInteger();
        var responsesReceived = new CopyOnWriteArrayList<NotificationResponse>();
        var serverRunning = new AtomicBoolean(true);

        Thread serverThread = new Thread(() -> {
            while (serverRunning.get()) {
                try (Socket client = serverSocket.accept()) {
                    while (serverRunning.get()) {
                        Request req;
                        try {
                            req = LocalProtocol.read(client.getInputStream(), Request.class);
                        } catch (EOFException eof) {
                            break;
                        }
                        if ("getNotifications".equals(req.method())) {
                            pollCount.incrementAndGet();
                            LocalProtocol.write(client.getOutputStream(),
                                new Response(mapper.valueToTree(List.copyOf(pending)), null));
                        } else if ("respondNotification".equals(req.method())) {
                            NotificationResponse nr = mapper.treeToValue(req.arguments(), NotificationResponse.class);
                            responsesReceived.add(nr);
                            pending.removeIf(n -> n.id().equals(nr.id()));
                            LocalProtocol.write(client.getOutputStream(), new Response(null, null));
                        } else {
                            LocalProtocol.write(client.getOutputStream(), new Response(null, "Unknown method"));
                        }
                    }
                } catch (IOException ignored) {
                    if (!serverRunning.get()) {
                        break;
                    }
                }
            }
        }, "mock-core-server");
        serverThread.setDaemon(true);
        serverThread.start();

        Path settingsPath = tempDir.resolve("companion.properties");
        var initialProps = new Properties();
        initialProps.setProperty("custom.preserved", "still-here");
        initialProps.setProperty(CompanionSettings.KEY_ALWAYS_ON_TOP, "false");
        initialProps.setProperty(CompanionSettings.KEY_OPACITY, "0.75");
        initialProps.setProperty(CompanionSettings.KEY_SURFACE_MODE, "FRAMING");
        try (var writer = Files.newBufferedWriter(settingsPath, StandardCharsets.UTF_8)) {
            initialProps.store(writer, "Seed");
        }

        var companionRef = new AtomicReference<Companion>();
        var stageRef = new AtomicReference<Stage>();

        try {
            onFxThread(() -> {
                var companion = new Companion(new CoreNoticeGateway(), settingsPath);
                var stage = new Stage();
                companionRef.set(companion);
                stageRef.set(stage);
                companion.start(stage);

                assertFalse(stage.isAlwaysOnTop());
                assertEquals(0.75, stage.getOpacity(), 1e-3);
                assertEquals(SurfaceMode.FRAMING, companion.view().getSurfaceMode());
                assertEquals(SurfaceMode.FRAMING, companion.settings().surfaceMode());
                return null;
            });

            // Wait for initial poll AND at least one 1s Timeline poll tick
            long deadline = System.currentTimeMillis() + 6000;
            while (System.currentTimeMillis() < deadline && pollCount.get() < 2) {
                Thread.sleep(50);
            }
            assertTrue(pollCount.get() >= 2, "Expected >=2 polls via 1s Timeline, got " + pollCount.get());

            onFxThread(() -> {
                Companion companion = companionRef.get();
                assertEquals("Core connected", companion.surfaceContent().statusLabel().getText());
                assertEquals(2, companion.surfaceContent().messageCount());
                assertTrue(companion.messageBadge().isVisible());
                assertEquals("2 messages", companion.messageBadge().getText());

                // Badge sits within Stage bounds
                double bx = companion.messageBadge().getLayoutX();
                double by = companion.messageBadge().getLayoutY();
                assertTrue(bx >= 0 && bx <= companion.stage().getWidth());
                assertTrue(by >= 0 && by <= companion.stage().getHeight());

                // Click messageBadge -> opens FILLED without overwriting FRAMING preference
                companion.messageBadge().fire();
                assertTrue(companion.animator().isTargetUnfolded());
                assertEquals(SurfaceMode.FILLED, companion.view().getSurfaceMode());
                assertEquals(SurfaceMode.FRAMING, companion.settings().surfaceMode());
                return null;
            });

            // Wait for unfold animation to finish
            waitUntilFx(() -> companionRef.get().animator().isUnfolded(), 3000);

            onFxThread(() -> {
                Companion companion = companionRef.get();
                assertFalse(companion.messageBadge().isVisible(), "Badge must hide when unfolded");
                assertTrue(companion.surfaceContent().isVisible());
                assertFalse(companion.surfaceContent().isMouseTransparent());

                // Drag while unfolded: anchor shifts cleanly, quadrant stays locked, stage follows anchor
                double startAnchorX = companion.anchorScreenX();
                double startAnchorY = companion.anchorScreenY();
                UnfoldQuadrant lockedQuadrant = companion.quadrant();
                Rectangle2D vb = Companion.resolveScreenBounds(startAnchorX, startAnchorY);
                double r = companion.view().getMorphology().radius();
                double dx = (startAnchorX - 60.0 >= vb.getMinX() + r) ? -40.0 : 40.0;
                double dy = (startAnchorY - 60.0 >= vb.getMinY() + r) ? -30.0 : 30.0;

                Node hit = companion.view().getCreatureHitNode();
                fireMouse(hit, MouseEvent.MOUSE_PRESSED, startAnchorX, startAnchorY, 1);
                fireMouse(hit, MouseEvent.MOUSE_DRAGGED, startAnchorX + dx, startAnchorY + dy, 1);
                fireMouse(hit, MouseEvent.MOUSE_RELEASED, startAnchorX + dx, startAnchorY + dy, 1);

                assertEquals(startAnchorX + dx, companion.anchorScreenX(), 1e-4);
                assertEquals(startAnchorY + dy, companion.anchorScreenY(), 1e-4);
                assertEquals(lockedQuadrant, companion.quadrant(), "Quadrant must remain locked while unfolded");
                UnfoldFrame frame = companion.view().getCurrentFrame();
                assertEquals(companion.anchorScreenX(), companion.stage().getX() + frame.centerX(), 1.5);
                assertEquals(companion.anchorScreenY(), companion.stage().getY() + frame.centerY(), 1.5);

                // Reply to question and dismiss notice over real loopback TCP
                List<TextField> fields = findAll(companion.surfaceContent().noticesBox(), TextField.class);
                assertEquals(1, fields.size());
                fields.getFirst().setText("approved-e2e");

                List<Button> buttons = findAll(companion.surfaceContent().noticesBox(), Button.class);
                buttons.stream().filter(b -> "Send".equals(b.getText())).findFirst().orElseThrow().fire();
                buttons.stream().filter(b -> "Dismiss".equals(b.getText())).findFirst().orElseThrow().fire();
                return null;
            });

            // Wait for responses & poll clear
            deadline = System.currentTimeMillis() + 5000;
            while (System.currentTimeMillis() < deadline
                && (responsesReceived.size() < 2 || !pending.isEmpty())) {
                Thread.sleep(50);
            }
            assertEquals(2, responsesReceived.size());
            assertTrue(pending.isEmpty());
            waitUntilFx(() -> companionRef.get().surfaceContent().messageCount() == 0, 3000);

            // Retract -> must restore FRAMING view mode without touching settings
            onFxThread(() -> {
                companionRef.get().surfaceContent().retractButton().fire();
                return null;
            });
            waitUntilFx(() -> companionRef.get().animator().isRetracted(), 3000);

            onFxThread(() -> {
                Companion companion = companionRef.get();
                assertEquals(SurfaceMode.FRAMING, companion.view().getSurfaceMode());
                assertEquals(SurfaceMode.FRAMING, companion.settings().surfaceMode());
                assertFalse(companion.messageBadge().isVisible(), "No pending messages -> badge stays hidden");

                // Double-click creature while retracted -> opens FILLED while keeping FRAMING preference
                Node hit = companion.view().getCreatureHitNode();
                fireMouse(hit, MouseEvent.MOUSE_PRESSED, companion.anchorScreenX(), companion.anchorScreenY(), 1);
                fireMouse(hit, MouseEvent.MOUSE_RELEASED, companion.anchorScreenX(), companion.anchorScreenY(), 1);
                fireMouse(hit, MouseEvent.MOUSE_CLICKED, companion.anchorScreenX(), companion.anchorScreenY(), 2);
                assertTrue(companion.animator().isTargetUnfolded());
                assertEquals(SurfaceMode.FILLED, companion.view().getSurfaceMode());
                assertEquals(SurfaceMode.FRAMING, companion.settings().surfaceMode());

                // Double-click again -> retracts back
                fireMouse(hit, MouseEvent.MOUSE_PRESSED, companion.anchorScreenX(), companion.anchorScreenY(), 1);
                fireMouse(hit, MouseEvent.MOUSE_RELEASED, companion.anchorScreenX(), companion.anchorScreenY(), 1);
                fireMouse(hit, MouseEvent.MOUSE_CLICKED, companion.anchorScreenX(), companion.anchorScreenY(), 2);
                assertFalse(companion.animator().isTargetUnfolded());
                return null;
            });
            waitUntilFx(() -> companionRef.get().animator().isRetracted(), 3000);

            // Drag while retracted to opposite corner -> updates anchor & flips quadrant
            onFxThread(() -> {
                Companion companion = companionRef.get();
                Rectangle2D vb = Screen.getPrimary().getVisualBounds();
                double r = companion.view().getMorphology().radius();
                double startX = companion.anchorScreenX();
                double startY = companion.anchorScreenY();
                double targetX = vb.getMinX() + r + 12.0;
                double targetY = vb.getMinY() + r + 12.0;

                Node hit = companion.view().getCreatureHitNode();
                fireMouse(hit, MouseEvent.MOUSE_PRESSED, startX, startY, 1);
                fireMouse(hit, MouseEvent.MOUSE_DRAGGED, targetX, targetY, 1);
                fireMouse(hit, MouseEvent.MOUSE_RELEASED, targetX, targetY, 1);

                assertEquals(targetX, companion.anchorScreenX(), 1.0);
                assertEquals(targetY, companion.anchorScreenY(), 1.0);
                assertEquals(UnfoldQuadrant.DOWN_RIGHT, companion.quadrant());

                // Persist alwaysOnTop, opacity via surface controls and SurfaceMode.STRIP via right-click menu
                assertTrue(findAll(companion.surfaceContent(), ComboBox.class).isEmpty(),
                    "Unfolded everyday surface must not expose appearance/expression dropdowns");
                assertNull(findSubMenu(companion.contextMenu(), "Expression"),
                    "Right-click menu must not expose unbacked Expression submenu");
                assertNotNull(findSubMenu(companion.contextMenu(), "Palette"));
                assertNotNull(findSubMenu(companion.contextMenu(), "Pupil"));

                companion.surfaceContent().alwaysOnTopCheckBox().setSelected(true);
                companion.surfaceContent().opacitySlider().setValue(0.62);
                findMenuItem(findSubMenu(companion.contextMenu(), "Surface Mode"), "Strip").fire();
                return null;
            });

            waitUntilFx(() -> companionRef.get().animator().isUnfolded(), 3000);
            onFxThread(() -> {
                Companion companion = companionRef.get();
                assertTrue(companion.stage().isAlwaysOnTop());
                assertEquals(0.62, companion.stage().getOpacity(), 1e-3);
                assertEquals(SurfaceMode.STRIP, companion.view().getSurfaceMode());
                return null;
            });

            // Verify companion.properties persisted all changes + custom.preserved key
            var savedProps = new Properties();
            try (var reader = Files.newBufferedReader(settingsPath, StandardCharsets.UTF_8)) {
                savedProps.load(reader);
            }
            assertEquals("still-here", savedProps.getProperty("custom.preserved"));
            assertEquals("true", savedProps.getProperty(CompanionSettings.KEY_ALWAYS_ON_TOP));
            assertEquals(0.62, Double.parseDouble(savedProps.getProperty(CompanionSettings.KEY_OPACITY)), 1e-3);
            assertEquals("STRIP", savedProps.getProperty(CompanionSettings.KEY_SURFACE_MODE));

            // Close stage -> clean shutdown stops polling & executor
            onFxThread(() -> {
                stageRef.get().close();
                return null;
            });

            int pollsAtClose = pollCount.get();
            Thread.sleep(1300);
            assertEquals(pollsAtClose, pollCount.get(), "Polling must stop after stage.close()");
        } finally {
            serverRunning.set(false);
            try {
                serverSocket.close();
            } catch (IOException ignored) {
            }
            Stage s = stageRef.get();
            if (s != null) {
                onFxThread(() -> {
                    if (s.isShowing()) {
                        s.close();
                    }
                    return null;
                });
            }
        }
    }

    // -------------------------------------------------------------------------
    // Probe 3: Boundary & Stress Probes
    // -------------------------------------------------------------------------

    @Test
    void screenEdgeAndExtremeAnchorClampingAlwaysStaysWithinBounds(@TempDir Path tempDir) throws Exception {
        var stageRef = new AtomicReference<Stage>();
        try {
            Path settingsPath = tempDir.resolve("edge.properties");
            // Seed off-screen negative anchor coordinates
            CompanionSettings.save(settingsPath, CompanionSettings.DEFAULT.withAnchor(-5000.0, -5000.0));

            onFxThread(() -> {
                var gateway = new CoreNoticeGateway(() -> new escoria.protocol.CoreClient() {
                    @Override
                    public void connect() throws IOException {
                        throw new IOException("offline");
                    }
                });
                var companion = new Companion(gateway, settingsPath);
                var stage = new Stage();
                stageRef.set(stage);
                companion.start(stage);

                Rectangle2D vb = Companion.resolveScreenBounds(companion.anchorScreenX(), companion.anchorScreenY());
                double r = companion.view().getMorphology().radius();
                assertEquals(vb.getMinX() + r, companion.anchorScreenX(), 1e-6);
                assertEquals(vb.getMinY() + r, companion.anchorScreenY(), 1e-6);
                assertEquals(UnfoldQuadrant.DOWN_RIGHT, companion.quadrant());

                // Drag way past maxX/maxY -> clamped cleanly to maxX - r, maxY - r and flips to UP_LEFT
                Node hit = companion.view().getCreatureHitNode();
                double startX = companion.anchorScreenX();
                double startY = companion.anchorScreenY();
                fireMouse(hit, MouseEvent.MOUSE_PRESSED, startX, startY, 1);
                fireMouse(hit, MouseEvent.MOUSE_DRAGGED, vb.getMaxX() + 9999.0, vb.getMaxY() + 9999.0, 1);
                fireMouse(hit, MouseEvent.MOUSE_RELEASED, vb.getMaxX() + 9999.0, vb.getMaxY() + 9999.0, 1);

                assertEquals(vb.getMaxX() - r, companion.anchorScreenX(), 1e-6);
                assertEquals(vb.getMaxY() - r, companion.anchorScreenY(), 1e-6);
                assertEquals(UnfoldQuadrant.UP_LEFT, companion.quadrant());

                // Corner quadrant selection checks
                assertEquals(UnfoldQuadrant.UP_RIGHT,
                    UnfoldQuadrant.forScreenPoint(vb.getMinX(), vb.getMaxY(), vb));
                assertEquals(UnfoldQuadrant.DOWN_LEFT,
                    UnfoldQuadrant.forScreenPoint(vb.getMaxX(), vb.getMinY(), vb));

                stage.close();
                return null;
            });
        } finally {
            Stage s = stageRef.get();
            if (s != null) {
                onFxThread(() -> {
                    if (s.isShowing()) {
                        s.close();
                    }
                    return null;
                });
            }
        }
    }

    @Test
    void animatorRapidMidFlightTogglesSettleCleanly() throws Exception {
        var viewRef = new AtomicReference<CompanionCreatureView>();
        var animatorRef = new AtomicReference<CompanionAnimator>();

        onFxThread(() -> {
            var view = new CompanionCreatureView();
            var animator = new CompanionAnimator(Duration.millis(80));
            view.bind(animator);
            viewRef.set(view);
            animatorRef.set(animator);
            return null;
        });

        try {
            // Rapidly toggle every 12ms
            for (int i = 0; i < 18; i++) {
                onFxThread(() -> {
                    animatorRef.get().toggle();
                    return null;
                });
                Thread.sleep(12);
            }

            // Force final unfold, then wait to settle
            onFxThread(() -> {
                animatorRef.get().unfold();
                return null;
            });
            waitUntilFx(() -> animatorRef.get().isUnfolded(), 2000);

            onFxThread(() -> {
                CompanionAnimator anim = animatorRef.get();
                assertTrue(anim.isUnfolded());
                assertTrue(viewRef.get().getBodyArc().isVisible());
                return null;
            });

            // Now rapidly toggle again and settle retracted
            for (int i = 0; i < 7; i++) {
                onFxThread(() -> {
                    animatorRef.get().toggle();
                    return null;
                });
                Thread.sleep(10);
            }
            onFxThread(() -> {
                animatorRef.get().retract();
                return null;
            });
            waitUntilFx(() -> animatorRef.get().isRetracted(), 2000);

            onFxThread(() -> {
                assertTrue(animatorRef.get().isRetracted());
                assertTrue(viewRef.get().getBodyCircle().isVisible());
                return null;
            });
        } finally {
            onFxThread(() -> {
                if (animatorRef.get() != null) {
                    animatorRef.get().stop();
                }
                return null;
            });
        }
    }

    @Test
    void coreNoticeGatewaySurvivesConcurrentPollRespondAndShutdownStorm() throws Exception {
        for (int round = 0; round < 10; round++) {
            var counter = new AtomicInteger();
            var errors = new CopyOnWriteArrayList<Throwable>();
            var gateway = new CoreNoticeGateway(() -> new escoria.protocol.CoreClient() {
                @Override
                public void connect() throws IOException {
                    if (counter.incrementAndGet() % 7 == 0) {
                        throw new IOException("simulated transient failure");
                    }
                }

                @Override
                public void disconnect() {
                }

                @Override
                public List<Notification> getNotifications() {
                    try {
                        Thread.sleep(1);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    return List.of();
                }

                @Override
                public void respondNotification(UUID id, String answer) {
                }
            });

            int threads = 8;
            ExecutorService storm = Executors.newFixedThreadPool(threads);
            var startGate = new CountDownLatch(1);
            var doneGate = new CountDownLatch(threads);

            for (int t = 0; t < threads; t++) {
                final int worker = t;
                storm.submit(() -> {
                    try {
                        startGate.await();
                        for (int i = 0; i < 60; i++) {
                            if (worker == 0 && i == 25) {
                                gateway.shutdown();
                            }
                            if ((i + worker) % 2 == 0) {
                                gateway.submitPoll(list -> {}, err -> {});
                            } else {
                                gateway.submitResponse(UUID.randomUUID(), "r" + i, () -> {}, err -> {});
                            }
                        }
                    } catch (Throwable failure) {
                        errors.add(failure);
                    } finally {
                        doneGate.countDown();
                    }
                });
            }

            startGate.countDown();
            assertTrue(doneGate.await(10, TimeUnit.SECONDS));
            storm.shutdownNow();
            gateway.shutdown();

            // Wait briefly for any in-flight worker task to exit its finally block
            long deadline = System.currentTimeMillis() + 2000;
            while (gateway.isPolling() && System.currentTimeMillis() < deadline) {
                Thread.sleep(10);
            }

            assertTrue(errors.isEmpty(), "Storm threw unexpected errors: " + errors);
            assertTrue(gateway.isShutdown());
            assertFalse(gateway.isPolling(), "polling flag leaked after shutdown storm on round " + round);
        }
    }

    @Test
    void framingAndStripUnfoldedModesRetractOnCreatureClickAndContextMenu(@TempDir Path tempDir) throws Exception {
        var stageRef = new AtomicReference<Stage>();
        var companionRef = new AtomicReference<Companion>();
        try {
            Path settingsPath = tempDir.resolve("retract.properties");
            onFxThread(() -> {
                var gateway = new CoreNoticeGateway(() -> new escoria.protocol.CoreClient() {
                    @Override
                    public void connect() throws IOException {
                        throw new IOException("offline");
                    }
                });
                var companion = new Companion(gateway, settingsPath);
                var stage = new Stage();
                companionRef.set(companion);
                stageRef.set(stage);
                companion.start(stage);

                MenuItem toggleItem = companion.contextMenu().getItems().getFirst();
                assertEquals("Unfold", toggleItem.getText());

                // Select FRAMING via context menu -> unfolds without surfaceContent
                findMenuItem(findSubMenu(companion.contextMenu(), "Surface Mode"), "Framing").fire();
                assertTrue(companion.animator().isTargetUnfolded());
                assertEquals(SurfaceMode.FRAMING, companion.view().getSurfaceMode());
                assertEquals("Retract", toggleItem.getText());
                return null;
            });

            waitUntilFx(() -> companionRef.get().animator().isUnfolded(), 3000);

            onFxThread(() -> {
                Companion companion = companionRef.get();
                assertFalse(companion.surfaceContent().isVisible());

                // Single-click creature body retracts FRAMING cleanly
                Node hit = companion.view().getCreatureHitNode();
                fireMouse(hit, MouseEvent.MOUSE_PRESSED, companion.anchorScreenX(), companion.anchorScreenY(), 1);
                fireMouse(hit, MouseEvent.MOUSE_RELEASED, companion.anchorScreenX(), companion.anchorScreenY(), 1);
                fireMouse(hit, MouseEvent.MOUSE_CLICKED, companion.anchorScreenX(), companion.anchorScreenY(), 1);
                assertFalse(companion.animator().isTargetUnfolded());
                assertEquals("Unfold", companion.contextMenu().getItems().getFirst().getText());
                return null;
            });

            waitUntilFx(() -> companionRef.get().animator().isRetracted(), 3000);

            // Select STRIP via context menu -> unfolds in STRIP, then retract via context menu
            onFxThread(() -> {
                Companion companion = companionRef.get();
                findMenuItem(findSubMenu(companion.contextMenu(), "Surface Mode"), "Strip").fire();
                assertTrue(companion.animator().isTargetUnfolded());
                assertEquals(SurfaceMode.STRIP, companion.view().getSurfaceMode());
                assertEquals("Retract", companion.contextMenu().getItems().getFirst().getText());
                return null;
            });

            waitUntilFx(() -> companionRef.get().animator().isUnfolded(), 3000);

            onFxThread(() -> {
                Companion companion = companionRef.get();
                assertFalse(companion.surfaceContent().isVisible());
                companion.contextMenu().getItems().getFirst().fire();
                assertFalse(companion.animator().isTargetUnfolded());
                assertEquals("Unfold", companion.contextMenu().getItems().getFirst().getText());
                stageRef.get().close();
                return null;
            });
        } finally {
            Stage s = stageRef.get();
            if (s != null) {
                onFxThread(() -> {
                    if (s.isShowing()) {
                        s.close();
                    }
                    return null;
                });
            }
        }
    }

    @Test
    void malformedPropertiesEscapeSequenceFallsBackToDefaultsAndStopShutsDownGateway(@TempDir Path tempDir)
        throws Exception {
        var stageRef = new AtomicReference<Stage>();
        var gatewayRef = new AtomicReference<CoreNoticeGateway>();
        try {
            Path settingsPath = tempDir.resolve("malformed.properties");
            Files.writeString(settingsPath, "alwaysOnTop=\\uZZZZ\n", StandardCharsets.UTF_8);

            onFxThread(() -> {
                var gateway = new CoreNoticeGateway(() -> new escoria.protocol.CoreClient() {
                    @Override
                    public void connect() throws IOException {
                        throw new IOException("offline");
                    }
                });
                gatewayRef.set(gateway);
                var companion = new Companion(gateway, settingsPath);
                var stage = new Stage();
                stageRef.set(stage);
                companion.start(stage);

                assertEquals(CompanionSettings.DEFAULT, companion.settings());
                assertEquals("Could not read Companion settings", companion.surfaceContent().statusLabel().getText());

                // Updating a preference saves cleanly and repairs the malformed file
                findMenuItem(findSubMenu(companion.contextMenu(), "Palette"), "Mist").fire();
                assertEquals(CompanionPalette.MIST, companion.settings().palette());

                companion.stop();
                assertTrue(gateway.isShutdown());
                stage.close();
                return null;
            });

            assertEquals(CompanionPalette.MIST, CompanionSettings.load(settingsPath).palette());
        } finally {
            Stage s = stageRef.get();
            if (s != null) {
                onFxThread(() -> {
                    if (s.isShowing()) {
                        s.close();
                    }
                    return null;
                });
            }
            CoreNoticeGateway gw = gatewayRef.get();
            if (gw != null) {
                gw.shutdown();
            }
        }
    }

    @Test
    void messageBadgeStaysVisibleInFramingAndStripModesAndClearsCreatureWhenRetracted(@TempDir Path tempDir)
        throws Exception {
        var stageRef = new AtomicReference<Stage>();
        var companionRef = new AtomicReference<Companion>();
        var pendingNotice = new Notification(UUID.randomUUID(), UUID.randomUUID(), "Need approval?", true, Instant.now());

        try {
            Path settingsPath = tempDir.resolve("badge.properties");
            CompanionSettings.save(settingsPath, CompanionSettings.DEFAULT.withSurfaceMode(SurfaceMode.FRAMING));

            onFxThread(() -> {
                var gateway = new CoreNoticeGateway(() -> new escoria.protocol.CoreClient() {
                    @Override
                    public void connect() {
                    }

                    @Override
                    public void disconnect() {
                    }

                    @Override
                    public List<Notification> getNotifications() {
                        return List.of(pendingNotice);
                    }
                });
                var companion = new Companion(gateway, settingsPath);
                var stage = new Stage();
                companionRef.set(companion);
                stageRef.set(stage);
                companion.start(stage);
                return null;
            });

            waitUntilFx(() -> companionRef.get().messageBadge().isVisible(), 3000);

            onFxThread(() -> {
                Companion companion = companionRef.get();
                Button badge = companion.messageBadge();
                UnfoldFrame retractedFrame = companion.view().getCurrentFrame();
                double r = retractedFrame.radius();
                double bx = badge.getLayoutX();
                double by = badge.getLayoutY();
                double bw = Math.max(badge.getWidth(), badge.prefWidth(-1));
                double bh = Math.max(badge.getHeight(), badge.prefHeight(-1));

                // Retracted badge sits inside the Stage and completely clear of the creature body/eye circle
                assertTrue(bx >= 0.0 && bx + bw <= companion.stage().getWidth() + 0.5);
                assertTrue(by >= 0.0 && by + bh <= companion.stage().getHeight() + 0.5);
                boolean strictlyBelow = by >= retractedFrame.centerY() + r;
                boolean strictlyAbove = (by + bh) <= retractedFrame.centerY() - r;
                assertTrue(strictlyBelow || strictlyAbove,
                    "Retracted messageBadge must not overlap creature body/eye (badgeY=" + by
                        + ", badgeBottom=" + (by + bh) + ", centerY=" + retractedFrame.centerY() + ", r=" + r + ")");

                // Unfold in FRAMING mode: surfaceContent is hidden, so messageBadge must remain visible
                companion.selectSurfaceMode(SurfaceMode.FRAMING);
                companion.animator().setProgressImmediate(1.0);
                assertFalse(companion.surfaceContent().isVisible());
                assertTrue(badge.isVisible(), "messageBadge must remain visible when unfolded in FRAMING mode");

                // Unfold in STRIP mode: messageBadge must also remain visible
                companion.selectSurfaceMode(SurfaceMode.STRIP);
                assertFalse(companion.surfaceContent().isVisible());
                assertTrue(badge.isVisible(), "messageBadge must remain visible when unfolded in STRIP mode");

                // Clicking messageBadge in STRIP mode opens FILLED surface without overwriting STRIP preference
                badge.fire();
                assertEquals(SurfaceMode.FILLED, companion.view().getSurfaceMode());
                assertEquals(SurfaceMode.STRIP, companion.settings().surfaceMode());
                assertTrue(companion.surfaceContent().isVisible());
                assertFalse(badge.isVisible(), "messageBadge must hide once FILLED surface is open");

                // Animation frames with unchanged anchor rebuild CompanionCreatureView geometry exactly once
                companion.animator().setProgressImmediate(0.4);
                int beforeVisibleFrame = companion.view().geometryUpdateCount();
                companion.animator().setProgressImmediate(0.6);
                assertEquals(beforeVisibleFrame + 1, companion.view().geometryUpdateCount(),
                    "Single animation progress update must rebuild view geometry only once");

                companion.animator().setProgressImmediate(0.85);
                int beforeHiddenFrame = companion.view().geometryUpdateCount();
                companion.animator().setProgressImmediate(0.95);
                assertEquals(beforeHiddenFrame + 1, companion.view().geometryUpdateCount(),
                    "Single animation progress update must rebuild view geometry only once when badge is hidden");

                stageRef.get().close();
                return null;
            });
        } finally {
            Stage s = stageRef.get();
            if (s != null) {
                onFxThread(() -> {
                    if (s.isShowing()) {
                        s.close();
                    }
                    return null;
                });
            }
        }
    }

    private static Menu findSubMenu(javafx.scene.control.ContextMenu menu, String text) {
        for (MenuItem item : menu.getItems()) {
            if (item instanceof Menu subMenu && text.equals(subMenu.getText())) {
                return subMenu;
            }
        }
        return null;
    }

    private static MenuItem findMenuItem(Menu menu, String text) {
        assertNotNull(menu, "Expected submenu to exist");
        for (MenuItem item : menu.getItems()) {
            if (text.equals(item.getText())) {
                return item;
            }
        }
        throw new AssertionError("MenuItem not found: " + text);
    }

    private static void waitUntilFx(Supplier<Boolean> condition, long timeoutMs) throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            if (Boolean.TRUE.equals(onFxThread(condition))) {
                return;
            }
            Thread.sleep(20);
        }
        assertTrue(Boolean.TRUE.equals(onFxThread(condition)), "Timed out waiting for FX condition");
    }

    private static void fireMouse(
        Node target,
        javafx.event.EventType<MouseEvent> type,
        double screenX,
        double screenY,
        int clickCount
    ) {
        var event = new MouseEvent(
            type,
            0.0, 0.0,
            screenX, screenY,
            MouseButton.PRIMARY,
            clickCount,
            false, false, false, false,
            type != MouseEvent.MOUSE_RELEASED && type != MouseEvent.MOUSE_CLICKED,
            false, false,
            true, false, false,
            new PickResult(target, 0.0, 0.0)
        );
        target.fireEvent(event);
    }

    private static <T extends Node> List<T> findAll(Parent root, Class<T> type) {
        var found = new ArrayList<T>();
        for (Node child : root.getChildrenUnmodifiable()) {
            if (type.isInstance(child)) {
                found.add(type.cast(child));
            }
            if (child instanceof Parent nested) {
                found.addAll(findAll(nested, type));
            }
        }
        return found;
    }
}
