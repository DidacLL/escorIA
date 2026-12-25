package escoria.toolkit;

import java.awt.BorderLayout;
import java.awt.EventQueue;
import java.awt.GraphicsEnvironment;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.time.Duration;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.KeyStroke;

/** Shows a caller-built Java form without depending on Dashboard or Companion. */
public final class DesktopForms {

    /** The caller builds ordinary Swing controls and reads a typed answer on submission. */
    public record Form<T>(JComponent content, Supplier<T> answer) {
        public Form {
            Objects.requireNonNull(content);
            Objects.requireNonNull(answer);
        }
    }

    private DesktopForms() {}

    /**
     * Opens a form and waits only on the calling thread. The form factory and answer supplier run
     * on the desktop event thread. An IllegalArgumentException from the answer keeps the form open
     * and presents its message. Closing, cancelling, or timing out returns empty.
     */
    public static <T> Optional<T> prompt(String title, Duration timeout, Supplier<Form<T>> build)
        throws InterruptedException {
        long millis = timeout.toMillis();
        if (millis <= 0) throw new IllegalArgumentException("Form timeout must be at least one millisecond.");
        if (EventQueue.isDispatchThread()) throw new IllegalStateException("Call prompt off the desktop event thread.");
        if (GraphicsEnvironment.isHeadless()) throw new UnsupportedOperationException("No interactive desktop.");

        var reply = new CompletableFuture<Optional<T>>();
        EventQueue.invokeLater(() -> {
            if (reply.isDone()) return;
            try {
                open(title, build.get(), reply);
            } catch (RuntimeException | Error failure) {
                reply.completeExceptionally(failure);
            }
        });
        try {
            return reply.get(millis, TimeUnit.MILLISECONDS);
        } catch (TimeoutException expired) {
            return Optional.empty();
        } catch (ExecutionException failed) {
            if (failed.getCause() instanceof RuntimeException failure) throw failure;
            throw (Error) failed.getCause();
        } finally {
            reply.complete(Optional.empty());
        }
    }

    private static <T> void open(String title, Form<T> form, CompletableFuture<Optional<T>> reply) {
        var window = new JDialog();
        reply.whenComplete((answer, failure) -> EventQueue.invokeLater(window::dispose));
        window.setTitle(title);
        window.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        window.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent event) {
                reply.complete(Optional.empty());
            }
        });

        var message = new JLabel();
        var submit = new JButton("Submit");
        submit.addActionListener(event -> {
            try {
                reply.complete(Optional.of(form.answer().get()));
            } catch (IllegalArgumentException invalid) {
                message.setText(Objects.toString(invalid.getMessage(), "Check the form values."));
            } catch (RuntimeException | Error failure) {
                reply.completeExceptionally(failure);
            }
        });
        var cancel = new JButton("Cancel");
        cancel.addActionListener(event -> reply.complete(Optional.empty()));
        window.getRootPane().setDefaultButton(submit);
        window.getRootPane().registerKeyboardAction(event -> reply.complete(Optional.empty()),
            KeyStroke.getKeyStroke("ESCAPE"), JComponent.WHEN_IN_FOCUSED_WINDOW);

        var buttons = new JPanel();
        buttons.add(submit);
        buttons.add(cancel);
        var footer = new JPanel(new BorderLayout());
        footer.add(message, BorderLayout.CENTER);
        footer.add(buttons, BorderLayout.EAST);
        window.add(new JScrollPane(form.content()), BorderLayout.CENTER);
        window.add(footer, BorderLayout.SOUTH);
        window.pack();
        window.setLocationRelativeTo(null);
        if (!reply.isDone()) window.setVisible(true);
    }
}
