package escoria.application;

import escoria.core.Core;
import escoria.protocol.ApplicationPaths;

import java.awt.Color;
import java.awt.EventQueue;
import java.awt.Graphics2D;
import java.awt.MenuItem;
import java.awt.PopupMenu;
import java.awt.RenderingHints;
import java.awt.SystemTray;
import java.awt.TrayIcon;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.nio.file.Path;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Installed application presence. Core owns computation independently of this desktop facility. */
final class ResidentTray implements AutoCloseable {

    private static final Logger LOG = Logger.getLogger(ResidentTray.class.getName());
    private volatile TrayIcon icon;
    private volatile Thread exitThread;
    private boolean exiting;

    static ResidentTray install(Core core) {
        var tray = new ResidentTray();
        Path directory = ApplicationPaths.launcherDirectory();
        Path dashboard = ApplicationPaths.findExecutable(directory, ApplicationPaths.DASHBOARD_LAUNCHER);
        if (dashboard == null || !SystemTray.isSupported()) {
            return tray;
        }
        Path companion = ApplicationPaths.findExecutable(directory, ApplicationPaths.COMPANION_LAUNCHER);
        try {
            EventQueue.invokeAndWait(() -> tray.add(core, dashboard, companion));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (InvocationTargetException failure) {
            LOG.log(Level.WARNING, "Could not add the escorIA tray icon", failure.getCause());
        }
        return tray;
    }

    private void add(Core core, Path dashboard, Path companion) {
        var menu = new PopupMenu();
        var open = new MenuItem("Open escorIA");
        open.addActionListener(event -> launch(dashboard, core.getRoot(), ApplicationPaths.TRAY_ARGUMENT));
        menu.add(open);
        var showCompanion = new MenuItem("Open Companion");
        if (companion != null) {
            showCompanion.addActionListener(event -> launch(companion, core.getRoot()));
            menu.add(showCompanion);
        }
        menu.addSeparator();
        var exit = new MenuItem("Exit escorIA");
        exit.addActionListener(event -> {
            if (exiting) return;
            exiting = true;
            exit.setEnabled(false);
            open.setEnabled(false);
            showCompanion.setEnabled(false);
            exitThread = Thread.ofPlatform().daemon().name("escoria-tray-exit").start(() -> exitApplication(core, dashboard, companion, () -> {
                exiting = false;
                exit.setEnabled(true);
                open.setEnabled(true);
                showCompanion.setEnabled(true);
            }));
        });
        menu.add(exit);

        var candidate = new TrayIcon(emblem(), "escorIA", menu);
        candidate.setImageAutoSize(true);
        candidate.addActionListener(event -> launch(dashboard, core.getRoot(), ApplicationPaths.TRAY_ARGUMENT));
        try {
            SystemTray.getSystemTray().add(candidate);
            icon = candidate;
        } catch (java.awt.AWTException failure) {
            LOG.log(Level.WARNING, "Could not add the escorIA tray icon", failure);
        }
    }

    private void launch(Path executable, Path root, String... arguments) {
        if (exiting) return;
        // AWT event handlers must not wait on process creation or activation.
        Thread.ofPlatform().daemon().name("escoria-tray-open").start(() -> {
            try {
                Launcher.startDetached(executable, root, arguments);
            } catch (IOException failure) {
                LOG.log(Level.WARNING, "Could not open " + executable.getFileName(), failure);
                EventQueue.invokeLater(() -> {
                    if (icon != null) {
                        icon.displayMessage("escorIA", "Could not open " + executable.getFileName(),
                            TrayIcon.MessageType.ERROR);
                    }
                });
            }
        });
    }

    private void exitApplication(Core core, Path dashboard, Path companion, Runnable reset) {
        try {
            // Dashboard may ask the owner how to handle an unsaved draft. An explicit decline
            // leaves the resident application running. Companion's stop event precedes Core stop.
            if (closeFrontend(dashboard, core.getRoot()) && closeFrontend(companion, core.getRoot())) {
                core.stop();
            }
        } catch (IOException failure) {
            LOG.log(Level.WARNING, "Could not close the escorIA frontends", failure);
            EventQueue.invokeLater(() -> {
                if (icon != null) icon.displayMessage("escorIA", "Could not close a frontend.", TrayIcon.MessageType.ERROR);
            });
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } finally {
            exitThread = null;
            EventQueue.invokeLater(reset);
        }
    }

    private static boolean closeFrontend(Path executable, Path root) throws IOException, InterruptedException {
        return executable == null || Launcher.startDetached(executable, root, ApplicationPaths.EXIT_ARGUMENT).waitFor() == 0;
    }

    /** The same single-eye mark used by the Dashboard's brand header. */
    private static BufferedImage emblem() {
        var image = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            graphics.setColor(Color.decode("#e6e2d5"));
            graphics.fillOval(1, 1, 30, 30);
            graphics.setColor(Color.decode("#292e2d"));
            graphics.fillOval(4, 4, 20, 20);
            graphics.setColor(Color.decode("#c46547"));
            graphics.fillOval(6, 6, 8, 8);
        } finally {
            graphics.dispose();
        }
        return image;
    }

    @Override
    public void close() {
        Thread activeExit = exitThread;
        if (activeExit != null && activeExit != Thread.currentThread()) {
            activeExit.interrupt();
        }
        if (icon == null) return;
        try {
            EventQueue.invokeAndWait(() -> {
                if (icon != null) {
                    SystemTray.getSystemTray().remove(icon);
                    icon = null;
                }
            });
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (InvocationTargetException failure) {
            LOG.log(Level.WARNING, "Could not remove the escorIA tray icon", failure.getCause());
        }
    }
}
