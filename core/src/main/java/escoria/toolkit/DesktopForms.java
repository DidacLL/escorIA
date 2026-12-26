package escoria.toolkit;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.EventQueue;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GraphicsConfiguration;
import java.awt.GraphicsEnvironment;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

import javax.swing.AbstractButton;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.CellRendererPane;
import javax.swing.DefaultComboBoxModel;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.JSlider;
import javax.swing.JSpinner;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.JTree;
import javax.swing.JViewport;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.text.JTextComponent;

/**
 * Shows an independent desktop form without depending on Dashboard or Companion.
 * Callers can either build Swing controls directly via {@link Form} or compose typed
 * multi-value forms via {@link #builder()}.
 */
public final class DesktopForms {

    private static final Color ERROR_COLOR = new Color(180, 35, 24);
    private static final Color HINT_COLOR = new Color(95, 102, 110);
    private static final Color SUBTLE_BORDER = new Color(208, 213, 221);
    private static final String DEFAULT_ERROR_MESSAGE = "Check the form values.";

    /**
     * A caller-built Swing form panel paired with a supplier that reads and validates
     * the submitted value on the Swing event dispatch thread.
     *
     * @param <T> the answer type produced on submission
     * @param content the Swing component containing the form controls
     * @param answer supplier invoked on submit to read and validate the answer
     */
    public record Form<T>(JComponent content, Supplier<T> answer) {
        /** Creates a form after verifying that neither component nor supplier is null. */
        public Form {
            Objects.requireNonNull(content, "Form content must not be null.");
            Objects.requireNonNull(answer, "Form answer supplier must not be null.");
        }
    }

    /**
     * Typed handle representing a field declared on a {@link Builder}.
     *
     * @param <V> the value type produced by this field
     */
    public interface Field<V> {}

    /**
     * Immutable container holding the validated values produced by a built form.
     */
    public static final class Values {
        private final Map<Field<?>, Object> values;

        private Values(Map<Field<?>, Object> values) {
            this.values = Map.copyOf(values);
        }

        /**
         * Returns the validated value associated with the given field.
         *
         * @param <V> the expected value type
         * @param field the field handle belonging to this form
         * @return the validated field value
         * @throws IllegalArgumentException if {@code field} is null or does not belong to this form
         */
        @SuppressWarnings("unchecked")
        public <V> V get(Field<V> field) {
            if (field == null || !values.containsKey(field)) {
                throw new IllegalArgumentException("Field does not belong to this form.");
            }
            return (V) values.get(field);
        }

        /**
         * Returns whether this response contains a value for the given field.
         *
         * @param field the field handle to check
         * @return {@code true} if the field belongs to this form
         */
        public boolean contains(Field<?> field) {
            return field != null && values.containsKey(field);
        }

        /**
         * Returns the number of fields in this response.
         *
         * @return field count
         */
        public int size() {
            return values.size();
        }
    }

    private DesktopForms() {}

    /**
     * Creates a new fluent form builder for composing typed multi-value forms.
     *
     * @return a new {@link Builder}
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * Opens a form and waits only on the calling thread. The form factory and answer supplier run
     * on the desktop event thread. An {@link IllegalArgumentException} from the answer keeps the
     * form open and presents its message. Closing, cancelling, or timing out returns empty.
     *
     * @param <T> the answer type returned by the form
     * @param title window title (null is treated as empty)
     * @param timeout maximum duration to wait for submission
     * @param build factory invoked on the desktop event thread to create the {@link Form}
     * @return the submitted answer, or empty if cancelled, closed, or timed out
     * @throws InterruptedException if the calling thread is interrupted while waiting
     * @throws NullPointerException if {@code timeout} or {@code build} is null
     * @throws IllegalArgumentException if {@code timeout} is not at least one millisecond
     * @throws IllegalStateException if invoked on the desktop event thread
     * @throws UnsupportedOperationException if running in a headless environment
     */
    public static <T> Optional<T> prompt(String title, Duration timeout, Supplier<Form<T>> build)
        throws InterruptedException {
        Objects.requireNonNull(timeout, "Form timeout must not be null.");
        Objects.requireNonNull(build, "Form factory must not be null.");
        long millis = timeout.toMillis();
        if (millis <= 0) throw new IllegalArgumentException("Form timeout must be at least one millisecond.");
        if (EventQueue.isDispatchThread()) throw new IllegalStateException("Call prompt off the desktop event thread.");
        if (GraphicsEnvironment.isHeadless()) throw new UnsupportedOperationException("No interactive desktop.");

        String normalizedTitle = Objects.requireNonNullElse(title, "");
        var reply = new CompletableFuture<Optional<T>>();
        EventQueue.invokeLater(() -> {
            if (reply.isDone()) return;
            try {
                Form<T> form = Objects.requireNonNull(build.get(), "Form factory returned null.");
                open(normalizedTitle, form, reply);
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
        try {
            window.setTitle(title);
            window.setAlwaysOnTop(true);
            window.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
            window.addWindowListener(new WindowAdapter() {
                @Override
                public void windowClosed(WindowEvent event) {
                    reply.complete(Optional.empty());
                }
            });

            var contentHolder = new JPanel(new BorderLayout());
            contentHolder.setBorder(BorderFactory.createEmptyBorder(14, 16, 10, 16));
            contentHolder.add(form.content(), BorderLayout.CENTER);

            var scrollPane = new JScrollPane(contentHolder);
            scrollPane.setBorder(BorderFactory.createEmptyBorder());
            scrollPane.setViewportBorder(BorderFactory.createEmptyBorder());
            scrollPane.getVerticalScrollBar().setUnitIncrement(16);
            scrollPane.getHorizontalScrollBar().setUnitIncrement(16);

            var message = new JTextArea();
            message.setEditable(false);
            message.setFocusable(false);
            message.setOpaque(false);
            message.setLineWrap(true);
            message.setWrapStyleWord(true);
            Font labelFont = UIManager.getFont("Label.font");
            if (labelFont != null) message.setFont(labelFont);
            message.setForeground(ERROR_COLOR);
            message.setBorder(BorderFactory.createEmptyBorder(0, 0, 8, 0));
            message.setVisible(false);

            var submit = new JButton("Submit");
            var cancel = new JButton("Cancel");
            cancel.addActionListener(event -> reply.complete(Optional.empty()));
            window.getRootPane().setDefaultButton(submit);
            window.getRootPane().registerKeyboardAction(event -> reply.complete(Optional.empty()),
                KeyStroke.getKeyStroke("ESCAPE"), JComponent.WHEN_IN_FOCUSED_WINDOW);

            var buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
            buttons.add(submit);
            buttons.add(cancel);

            var footer = new JPanel(new BorderLayout());
            footer.setBorder(BorderFactory.createEmptyBorder(8, 16, 14, 16));
            footer.add(message, BorderLayout.NORTH);
            footer.add(buttons, BorderLayout.SOUTH);

            submit.addActionListener(event -> {
                try {
                    T answer = Objects.requireNonNull(form.answer().get(), "Form answer supplier returned null.");
                    reply.complete(Optional.of(answer));
                } catch (IllegalArgumentException invalid) {
                    showValidationError(window, footer, message, form.content(), invalid);
                } catch (RuntimeException | Error failure) {
                    reply.completeExceptionally(failure);
                }
            });

            window.add(scrollPane, BorderLayout.CENTER);
            window.add(footer, BorderLayout.SOUTH);

            Rectangle bounds = usableBounds(window.getGraphicsConfiguration());
            window.pack();
            Dimension initial = clampSize(window.getPreferredSize(), bounds);
            window.setSize(initial);
            centerWindow(window, bounds);

            if (!reply.isDone()) {
                window.setVisible(true);
                window.toFront();
                Component initialFocus = findFirstFocusable(form.content());
                if (initialFocus != null) initialFocus.requestFocusInWindow();
                else submit.requestFocusInWindow();
            }
        } catch (RuntimeException | Error failure) {
            window.dispose();
            throw failure;
        }
    }

    private static void showValidationError(JDialog window, JPanel footer, JTextArea message,
        JComponent formContent, IllegalArgumentException invalid) {
        String text = invalid.getMessage();
        if (text == null || text.isBlank()) text = DEFAULT_ERROR_MESSAGE;
        Rectangle bounds = usableBounds(window.getGraphicsConfiguration());
        Insets windowInsets = window.getInsets();
        Insets footerInsets = footer.getInsets();
        int currentWidth = Math.max(window.getWidth(), clampSize(window.getPreferredSize(), bounds).width);
        int targetWidth = Math.max(120,
            currentWidth - windowInsets.left - windowInsets.right - footerInsets.left - footerInsets.right);

        message.setPreferredSize(null);
        message.setText(text);
        message.setVisible(true);
        message.setSize(targetWidth, Short.MAX_VALUE);
        Dimension wrapped = message.getPreferredSize();
        message.setPreferredSize(new Dimension(targetWidth, wrapped.height));

        footer.revalidate();
        Dimension desired = clampSize(window.getPreferredSize(), bounds);
        int maxWidth = Math.max(1, Math.min(bounds.width, (int) Math.round(bounds.width * 0.85)));
        int maxHeight = Math.max(1, Math.min(bounds.height, (int) Math.round(bounds.height * 0.85)));
        int newWidth = Math.min(maxWidth, Math.max(window.getWidth(), desired.width));
        int newHeight = Math.min(maxHeight, Math.max(window.getHeight(), desired.height));
        if (newWidth != window.getWidth() || newHeight != window.getHeight()) {
            window.setSize(newWidth, newHeight);
            centerWindow(window, bounds);
        }
        window.revalidate();
        window.repaint();

        if (invalid instanceof FieldValidationException fieldInvalid && fieldInvalid.focusTarget() != null) {
            focusControl(fieldInvalid.focusTarget());
        } else {
            Component first = findFirstFocusable(formContent);
            if (first != null) first.requestFocusInWindow();
        }
    }

    private static void focusControl(JComponent control) {
        if (control instanceof JTextComponent || control instanceof AbstractButton
            || control instanceof JComboBox<?> || control instanceof JSpinner
            || control instanceof JSlider || control instanceof JList<?>
            || control instanceof JTable || control instanceof JTree) {
            control.scrollRectToVisible(new Rectangle(0, 0, control.getWidth(), control.getHeight()));
            control.requestFocusInWindow();
            return;
        }
        Component child = findFirstFocusable(control);
        if (child instanceof JComponent jc) {
            jc.scrollRectToVisible(new Rectangle(0, 0, jc.getWidth(), jc.getHeight()));
            jc.requestFocusInWindow();
        } else if (child != null) {
            child.requestFocusInWindow();
        } else if (control.isFocusable()) {
            control.requestFocusInWindow();
        }
    }

    private static Component findFirstFocusable(Container root) {
        for (Component child : root.getComponents()) {
            if (!child.isVisible() || !child.isEnabled()) continue;
            if (child instanceof JScrollBar || child instanceof JLabel || child instanceof Box.Filler) continue;
            if (child instanceof JTextComponent || child instanceof AbstractButton
                || child instanceof JComboBox<?> || child instanceof JSpinner
                || child instanceof JSlider || child instanceof JList<?>
                || child instanceof JTable || child instanceof JTree) {
                if (child.isFocusable()) return child;
                continue;
            }
            if (child instanceof Container nested) {
                Component found = findFirstFocusable(nested);
                if (found != null) return found;
            }
            if (!(child instanceof JPanel || child instanceof JScrollPane
                || child instanceof JViewport || child instanceof CellRendererPane)
                && child.isFocusable()) {
                return child;
            }
        }
        return null;
    }

    private static Rectangle usableBounds(GraphicsConfiguration config) {
        if (config == null) {
            config = GraphicsEnvironment.getLocalGraphicsEnvironment()
                .getDefaultScreenDevice().getDefaultConfiguration();
        }
        var bounds = config.getBounds();
        var insets = Toolkit.getDefaultToolkit().getScreenInsets(config);
        return new Rectangle(bounds.x + insets.left, bounds.y + insets.top,
            Math.max(1, bounds.width - insets.left - insets.right),
            Math.max(1, bounds.height - insets.top - insets.bottom));
    }

    static Dimension clampSize(Dimension preferred, Rectangle bounds) {
        Objects.requireNonNull(preferred, "Preferred size must not be null.");
        Objects.requireNonNull(bounds, "Bounds must not be null.");
        int maxWidth = Math.max(1, Math.min(bounds.width, (int) Math.round(bounds.width * 0.85)));
        int maxHeight = Math.max(1, Math.min(bounds.height, (int) Math.round(bounds.height * 0.85)));
        int minWidth = Math.min(360, maxWidth);
        int width = Math.clamp(preferred.width, minWidth, maxWidth);
        int height = Math.clamp(preferred.height, 1, maxHeight);
        return new Dimension(width, height);
    }

    private static void centerWindow(JDialog window, Rectangle bounds) {
        int x = bounds.x + Math.max(0, (bounds.width - window.getWidth()) / 2);
        int y = bounds.y + Math.max(0, (bounds.height - window.getHeight()) / 2);
        window.setLocation(x, y);
    }

    private static String displayLabel(String label) {
        return label.isBlank() ? "Field" : label.strip();
    }

    private static final class FieldValidationException extends IllegalArgumentException {
        private final JComponent focusTarget;

        FieldValidationException(String message, JComponent focusTarget) {
            super(message);
            this.focusTarget = focusTarget;
        }

        FieldValidationException(String message, JComponent focusTarget, Throwable cause) {
            super(message, cause);
            this.focusTarget = focusTarget;
        }

        JComponent focusTarget() {
            return focusTarget;
        }
    }

    private sealed interface FormItem permits FieldConfig, NoteItem, ComponentItem {
        ItemSnapshot snapshot();
    }

    private sealed interface FieldConfig extends FormItem
        permits TextField, NumberField, OptionalNumberField, FlagField,
                ChoiceField, MultiChoiceField, PathField, OptionalPathField, CustomField {}

    @FunctionalInterface
    private interface ItemSnapshot {
        BuiltField build(JPanel panel, GridBagConstraints gbc, int row);
    }

    private record BuiltField(Field<?> field, Supplier<Object> reader) {}

    private record ValidatorRule<V>(Predicate<V> predicate, String message) {
        void check(V value, JComponent focusTarget) {
            if (!predicate.test(value)) {
                throw new FieldValidationException(message, focusTarget);
            }
        }
    }

    private record ValidatorConsumer<V>(Consumer<V> consumer) {
        void check(V value, JComponent focusTarget) {
            try {
                consumer.accept(value);
            } catch (IllegalArgumentException invalid) {
                if (invalid instanceof FieldValidationException fve) throw fve;
                throw new FieldValidationException(invalid.getMessage(), focusTarget, invalid);
            }
        }
    }

    private sealed interface ValueRule<V> permits PredicateValueRule, ConsumerValueRule {
        void check(V value, JComponent focusTarget);
    }

    private record PredicateValueRule<V>(ValidatorRule<V> rule) implements ValueRule<V> {
        @Override
        public void check(V value, JComponent focusTarget) {
            rule.check(value, focusTarget);
        }
    }

    private record ConsumerValueRule<V>(ValidatorConsumer<V> consumer) implements ValueRule<V> {
        @Override
        public void check(V value, JComponent focusTarget) {
            consumer.check(value, focusTarget);
        }
    }

    private static void addLabeledRow(JPanel panel, GridBagConstraints base, int row,
        String label, JComponent control, String hint, boolean stretchVertically) {
        var labelComp = new JLabel(label);
        labelComp.setLabelFor(control);
        var lc = (GridBagConstraints) base.clone();
        lc.gridx = 0;
        lc.gridy = row;
        lc.gridwidth = 1;
        lc.weightx = 0.0;
        lc.weighty = 0.0;
        lc.fill = GridBagConstraints.NONE;
        lc.anchor = GridBagConstraints.NORTHWEST;
        lc.insets = new Insets(row == 0 ? 0 : 8, 0, 2, 12);
        panel.add(labelComp, lc);

        var cc = (GridBagConstraints) base.clone();
        cc.gridx = 1;
        cc.gridy = row;
        cc.gridwidth = 1;
        cc.weightx = 1.0;
        cc.weighty = stretchVertically ? 1.0 : 0.0;
        cc.fill = stretchVertically ? GridBagConstraints.BOTH : GridBagConstraints.HORIZONTAL;
        cc.anchor = GridBagConstraints.NORTHWEST;
        cc.insets = new Insets(row == 0 ? 0 : 8, 0, (hint != null && !hint.isBlank()) ? 2 : 2, 0);
        panel.add(control, cc);

        if (hint != null && !hint.isBlank()) {
            panel.add(createHintLabel(hint), hintConstraints(row + 1));
        }
    }

    private static GridBagConstraints hintConstraints(int row) {
        var hc = new GridBagConstraints();
        hc.gridx = 1;
        hc.gridy = row;
        hc.gridwidth = 1;
        hc.weightx = 1.0;
        hc.weighty = 0.0;
        hc.fill = GridBagConstraints.HORIZONTAL;
        hc.anchor = GridBagConstraints.NORTHWEST;
        hc.insets = new Insets(0, 0, 2, 0);
        return hc;
    }

    private static JLabel createHintLabel(String hint) {
        var label = new JLabel(hint);
        Font base = label.getFont();
        if (base != null) {
            label.setFont(base.deriveFont(Math.max(10f, base.getSize2D() - 2f)));
        }
        label.setForeground(HINT_COLOR);
        return label;
    }

    private enum TextMode { SINGLE, AREA, SECRET }

    /**
     * Configuration for a single-line, multi-line, or secret text field.
     */
    public static final class TextField implements Field<String>, FieldConfig {
        private final String label;
        private final String initialValue;
        private final TextMode mode;
        private final int rows;
        private boolean required;
        private boolean trimmed;
        private String hint;
        private final List<ValueRule<String>> rules = new ArrayList<>();

        private TextField(String label, String initialValue, TextMode mode, int rows) {
            this.label = label;
            this.initialValue = initialValue;
            this.mode = mode;
            this.rows = rows;
        }

        /**
         * Marks this field as required (non-blank after trimming if {@link #trimmed()} is enabled).
         *
         * @return {@code this} for chaining
         */
        public TextField required() {
            this.required = true;
            return this;
        }

        /**
         * Strips leading and trailing whitespace before running required and custom validations.
         *
         * @return {@code this} for chaining
         */
        public TextField trimmed() {
            this.trimmed = true;
            return this;
        }

        /**
         * Sets optional helper text displayed beneath this field.
         *
         * @param hint helper hint text (null clears the hint)
         * @return {@code this} for chaining
         */
        public TextField hint(String hint) {
            this.hint = hint;
            return this;
        }

        /**
         * Adds a predicate validation rule checked on submission.
         *
         * @param rule predicate that must return {@code true} for valid values
         * @param message error message presented if the predicate returns {@code false}
         * @return {@code this} for chaining
         * @throws NullPointerException if {@code rule} or {@code message} is null
         */
        public TextField validate(Predicate<String> rule, String message) {
            Objects.requireNonNull(rule, "Validation rule must not be null.");
            Objects.requireNonNull(message, "Validation message must not be null.");
            this.rules.add(new PredicateValueRule<>(new ValidatorRule<>(rule, message)));
            return this;
        }

        /**
         * Adds a custom consumer validator checked on submission.
         *
         * @param validator consumer that throws {@link IllegalArgumentException} when invalid
         * @return {@code this} for chaining
         * @throws NullPointerException if {@code validator} is null
         */
        public TextField validate(Consumer<String> validator) {
            Objects.requireNonNull(validator, "Validator must not be null.");
            this.rules.add(new ConsumerValueRule<>(new ValidatorConsumer<>(validator)));
            return this;
        }

        @Override
        public ItemSnapshot snapshot() {
            final TextField key = this;
            final String lbl = this.label;
            final String init = this.initialValue;
            final TextMode m = this.mode;
            final int r = this.rows;
            final boolean req = this.required;
            final boolean trim = this.trimmed;
            final String h = this.hint;
            final List<ValueRule<String>> snapshotRules = List.copyOf(this.rules);
            return (panel, gbc, row) -> {
                JComponent addedControl;
                JComponent focusControl;
                Supplier<String> rawReader;
                boolean stretchVertically = false;
                if (m == TextMode.AREA) {
                    var area = new JTextArea(init, r, 32);
                    area.setLineWrap(true);
                    area.setWrapStyleWord(true);
                    if (h != null && !h.isBlank()) area.setToolTipText(h);
                    var scroll = new JScrollPane(area);
                    scroll.getVerticalScrollBar().setUnitIncrement(16);
                    addedControl = scroll;
                    focusControl = area;
                    rawReader = area::getText;
                    stretchVertically = true;
                } else if (m == TextMode.SECRET) {
                    var password = new JPasswordField(init, 24);
                    if (h != null && !h.isBlank()) password.setToolTipText(h);
                    addedControl = password;
                    focusControl = password;
                    rawReader = () -> new String(password.getPassword());
                } else {
                    var field = new JTextField(init, 24);
                    if (h != null && !h.isBlank()) field.setToolTipText(h);
                    addedControl = field;
                    focusControl = field;
                    rawReader = field::getText;
                }
                addLabeledRow(panel, gbc, row, lbl, addedControl, h, stretchVertically);
                String errLabel = displayLabel(lbl);
                return new BuiltField(key, () -> {
                    String val = rawReader.get();
                    if (trim) val = val.strip();
                    if (req && val.isBlank()) {
                        throw new FieldValidationException(errLabel + " is required.", focusControl);
                    }
                    for (var rule : snapshotRules) {
                        rule.check(val, focusControl);
                    }
                    return val;
                });
            };
        }
    }

    /**
     * Configuration for a required numeric field.
     *
     * @param <N> numeric type ({@link Integer} or {@link Double})
     */
    public static final class NumberField<N extends Number & Comparable<N>> implements Field<N>, FieldConfig {
        private final String label;
        private final String initialText;
        private final boolean decimal;
        private N min;
        private N max;
        private String hint;
        private final List<ValueRule<N>> rules = new ArrayList<>();

        private NumberField(String label, String initialText, boolean decimal) {
            this.label = label;
            this.initialText = initialText;
            this.decimal = decimal;
        }

        /**
         * Sets an inclusive minimum bound for this field.
         *
         * @param min minimum allowed value
         * @return {@code this} for chaining
         * @throws NullPointerException if {@code min} is null
         * @throws IllegalArgumentException if {@code min} is non-finite or exceeds the configured maximum
         */
        public NumberField<N> min(N min) {
            validateBound(min, decimal);
            if (this.max != null && min.compareTo(this.max) > 0) {
                throw new IllegalArgumentException("Minimum bound cannot exceed maximum bound.");
            }
            this.min = min;
            return this;
        }

        /**
         * Sets an inclusive maximum bound for this field.
         *
         * @param max maximum allowed value
         * @return {@code this} for chaining
         * @throws NullPointerException if {@code max} is null
         * @throws IllegalArgumentException if {@code max} is non-finite or less than the configured minimum
         */
        public NumberField<N> max(N max) {
            validateBound(max, decimal);
            if (this.min != null && this.min.compareTo(max) > 0) {
                throw new IllegalArgumentException("Maximum bound cannot be less than minimum bound.");
            }
            this.max = max;
            return this;
        }

        /**
         * Sets inclusive minimum and maximum bounds for this field.
         *
         * @param min minimum allowed value
         * @param max maximum allowed value
         * @return {@code this} for chaining
         * @throws NullPointerException if {@code min} or {@code max} is null
         * @throws IllegalArgumentException if either bound is non-finite or {@code min} exceeds {@code max}
         */
        public NumberField<N> range(N min, N max) {
            validateBound(min, decimal);
            validateBound(max, decimal);
            if (min.compareTo(max) > 0) {
                throw new IllegalArgumentException("Minimum bound cannot exceed maximum bound.");
            }
            this.min = min;
            this.max = max;
            return this;
        }

        /**
         * Sets optional helper text displayed beneath this field.
         *
         * @param hint helper hint text (null clears the hint)
         * @return {@code this} for chaining
         */
        public NumberField<N> hint(String hint) {
            this.hint = hint;
            return this;
        }

        /**
         * Adds a predicate validation rule checked on submission.
         *
         * @param rule predicate that must return {@code true} for valid values
         * @param message error message presented if the predicate returns {@code false}
         * @return {@code this} for chaining
         * @throws NullPointerException if {@code rule} or {@code message} is null
         */
        public NumberField<N> validate(Predicate<N> rule, String message) {
            Objects.requireNonNull(rule, "Validation rule must not be null.");
            Objects.requireNonNull(message, "Validation message must not be null.");
            this.rules.add(new PredicateValueRule<>(new ValidatorRule<>(rule, message)));
            return this;
        }

        /**
         * Adds a custom consumer validator checked on submission.
         *
         * @param validator consumer that throws {@link IllegalArgumentException} when invalid
         * @return {@code this} for chaining
         * @throws NullPointerException if {@code validator} is null
         */
        public NumberField<N> validate(Consumer<N> validator) {
            Objects.requireNonNull(validator, "Validator must not be null.");
            this.rules.add(new ConsumerValueRule<>(new ValidatorConsumer<>(validator)));
            return this;
        }

        @Override
        @SuppressWarnings("unchecked")
        public ItemSnapshot snapshot() {
            final NumberField<N> key = this;
            final String lbl = this.label;
            final String init = this.initialText;
            final boolean isDecimal = this.decimal;
            final N minBound = this.min;
            final N maxBound = this.max;
            final String h = this.hint;
            final List<ValueRule<N>> snapshotRules = List.copyOf(this.rules);
            return (panel, gbc, row) -> {
                var field = new JTextField(init, 16);
                if (h != null && !h.isBlank()) field.setToolTipText(h);
                addLabeledRow(panel, gbc, row, lbl, field, h, false);
                String errLabel = displayLabel(lbl);
                return new BuiltField(key, () -> {
                    String raw = field.getText().strip();
                    if (raw.isEmpty()) {
                        throw new FieldValidationException(errLabel + " is required.", field);
                    }
                    N value = (N) parseNumber(raw, isDecimal, errLabel, field);
                    checkNumberBounds(value, minBound, maxBound, errLabel, field);
                    for (var rule : snapshotRules) {
                        rule.check(value, field);
                    }
                    return value;
                });
            };
        }
    }

    /**
     * Configuration for an optional numeric field yielding {@link Optional#empty()} when blank.
     *
     * @param <N> numeric type ({@link Integer} or {@link Double})
     */
    public static final class OptionalNumberField<N extends Number & Comparable<N>>
        implements Field<Optional<N>>, FieldConfig {
        private final String label;
        private final boolean decimal;
        private N min;
        private N max;
        private String hint;
        private final List<ValueRule<Optional<N>>> rules = new ArrayList<>();

        private OptionalNumberField(String label, boolean decimal) {
            this.label = label;
            this.decimal = decimal;
        }

        /**
         * Sets an inclusive minimum bound applied when a value is entered.
         *
         * @param min minimum allowed value
         * @return {@code this} for chaining
         * @throws NullPointerException if {@code min} is null
         * @throws IllegalArgumentException if {@code min} is non-finite or exceeds the configured maximum
         */
        public OptionalNumberField<N> min(N min) {
            validateBound(min, decimal);
            if (this.max != null && min.compareTo(this.max) > 0) {
                throw new IllegalArgumentException("Minimum bound cannot exceed maximum bound.");
            }
            this.min = min;
            return this;
        }

        /**
         * Sets an inclusive maximum bound applied when a value is entered.
         *
         * @param max maximum allowed value
         * @return {@code this} for chaining
         * @throws NullPointerException if {@code max} is null
         * @throws IllegalArgumentException if {@code max} is non-finite or less than the configured minimum
         */
        public OptionalNumberField<N> max(N max) {
            validateBound(max, decimal);
            if (this.min != null && this.min.compareTo(max) > 0) {
                throw new IllegalArgumentException("Maximum bound cannot be less than minimum bound.");
            }
            this.max = max;
            return this;
        }

        /**
         * Sets inclusive minimum and maximum bounds applied when a value is entered.
         *
         * @param min minimum allowed value
         * @param max maximum allowed value
         * @return {@code this} for chaining
         * @throws NullPointerException if {@code min} or {@code max} is null
         * @throws IllegalArgumentException if either bound is non-finite or {@code min} exceeds {@code max}
         */
        public OptionalNumberField<N> range(N min, N max) {
            validateBound(min, decimal);
            validateBound(max, decimal);
            if (min.compareTo(max) > 0) {
                throw new IllegalArgumentException("Minimum bound cannot exceed maximum bound.");
            }
            this.min = min;
            this.max = max;
            return this;
        }

        /**
         * Sets optional helper text displayed beneath this field.
         *
         * @param hint helper hint text (null clears the hint)
         * @return {@code this} for chaining
         */
        public OptionalNumberField<N> hint(String hint) {
            this.hint = hint;
            return this;
        }

        /**
         * Adds a predicate validation rule checked on submission.
         *
         * @param rule predicate that must return {@code true} for valid values
         * @param message error message presented if the predicate returns {@code false}
         * @return {@code this} for chaining
         * @throws NullPointerException if {@code rule} or {@code message} is null
         */
        public OptionalNumberField<N> validate(Predicate<Optional<N>> rule, String message) {
            Objects.requireNonNull(rule, "Validation rule must not be null.");
            Objects.requireNonNull(message, "Validation message must not be null.");
            this.rules.add(new PredicateValueRule<>(new ValidatorRule<>(rule, message)));
            return this;
        }

        /**
         * Adds a custom consumer validator checked on submission.
         *
         * @param validator consumer that throws {@link IllegalArgumentException} when invalid
         * @return {@code this} for chaining
         * @throws NullPointerException if {@code validator} is null
         */
        public OptionalNumberField<N> validate(Consumer<Optional<N>> validator) {
            Objects.requireNonNull(validator, "Validator must not be null.");
            this.rules.add(new ConsumerValueRule<>(new ValidatorConsumer<>(validator)));
            return this;
        }

        @Override
        @SuppressWarnings("unchecked")
        public ItemSnapshot snapshot() {
            final OptionalNumberField<N> key = this;
            final String lbl = this.label;
            final boolean isDecimal = this.decimal;
            final N minBound = this.min;
            final N maxBound = this.max;
            final String h = this.hint;
            final List<ValueRule<Optional<N>>> snapshotRules = List.copyOf(this.rules);
            return (panel, gbc, row) -> {
                var field = new JTextField("", 16);
                if (h != null && !h.isBlank()) field.setToolTipText(h);
                addLabeledRow(panel, gbc, row, lbl, field, h, false);
                String errLabel = displayLabel(lbl);
                return new BuiltField(key, () -> {
                    String raw = field.getText().strip();
                    Optional<N> value;
                    if (raw.isEmpty()) {
                        value = Optional.empty();
                    } else {
                        N parsed = (N) parseNumber(raw, isDecimal, errLabel, field);
                        checkNumberBounds(parsed, minBound, maxBound, errLabel, field);
                        value = Optional.of(parsed);
                    }
                    for (var rule : snapshotRules) {
                        rule.check(value, field);
                    }
                    return value;
                });
            };
        }
    }

    private static <N extends Number> void validateBound(N bound, boolean decimal) {
        Objects.requireNonNull(bound, "Numeric bound must not be null.");
        if (decimal && !Double.isFinite(bound.doubleValue())) {
            throw new IllegalArgumentException("Numeric bound must be finite.");
        }
    }

    private static Number parseNumber(String raw, boolean decimal, String errLabel, JComponent focusTarget) {
        if (decimal) {
            try {
                double parsed = Double.parseDouble(raw);
                if (!Double.isFinite(parsed)) {
                    throw new FieldValidationException(errLabel + " must be a finite number.", focusTarget);
                }
                return parsed;
            } catch (NumberFormatException invalid) {
                throw new FieldValidationException(errLabel + " must be a finite number.", focusTarget, invalid);
            }
        }
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException invalid) {
            throw new FieldValidationException(errLabel + " must be a whole number.", focusTarget, invalid);
        }
    }

    private static <N extends Number & Comparable<N>> void checkNumberBounds(
        N value, N min, N max, String errLabel, JComponent focusTarget) {
        if (min != null && value.compareTo(min) < 0) {
            throw new FieldValidationException(errLabel + " must be at least " + min + ".", focusTarget);
        }
        if (max != null && value.compareTo(max) > 0) {
            throw new FieldValidationException(errLabel + " must be at most " + max + ".", focusTarget);
        }
    }

    /**
     * Configuration for a boolean checkbox field.
     */
    public static final class FlagField implements Field<Boolean>, FieldConfig {
        private final String label;
        private final boolean initialValue;
        private String hint;
        private final List<ValueRule<Boolean>> rules = new ArrayList<>();

        private FlagField(String label, boolean initialValue) {
            this.label = label;
            this.initialValue = initialValue;
        }

        /**
         * Sets optional helper text displayed beneath this field.
         *
         * @param hint helper hint text (null clears the hint)
         * @return {@code this} for chaining
         */
        public FlagField hint(String hint) {
            this.hint = hint;
            return this;
        }

        /**
         * Adds a predicate validation rule checked on submission.
         *
         * @param rule predicate that must return {@code true} for valid values
         * @param message error message presented if the predicate returns {@code false}
         * @return {@code this} for chaining
         * @throws NullPointerException if {@code rule} or {@code message} is null
         */
        public FlagField validate(Predicate<Boolean> rule, String message) {
            Objects.requireNonNull(rule, "Validation rule must not be null.");
            Objects.requireNonNull(message, "Validation message must not be null.");
            this.rules.add(new PredicateValueRule<>(new ValidatorRule<>(rule, message)));
            return this;
        }

        /**
         * Adds a custom consumer validator checked on submission.
         *
         * @param validator consumer that throws {@link IllegalArgumentException} when invalid
         * @return {@code this} for chaining
         * @throws NullPointerException if {@code validator} is null
         */
        public FlagField validate(Consumer<Boolean> validator) {
            Objects.requireNonNull(validator, "Validator must not be null.");
            this.rules.add(new ConsumerValueRule<>(new ValidatorConsumer<>(validator)));
            return this;
        }

        @Override
        public ItemSnapshot snapshot() {
            final FlagField key = this;
            final String lbl = this.label;
            final boolean init = this.initialValue;
            final String h = this.hint;
            final List<ValueRule<Boolean>> snapshotRules = List.copyOf(this.rules);
            return (panel, gbc, row) -> {
                var checkBox = new JCheckBox(lbl, init);
                if (h != null && !h.isBlank()) checkBox.setToolTipText(h);
                var cc = (GridBagConstraints) gbc.clone();
                cc.gridx = 1;
                cc.gridy = row;
                cc.gridwidth = 1;
                cc.weightx = 1.0;
                cc.weighty = 0.0;
                cc.fill = GridBagConstraints.HORIZONTAL;
                cc.anchor = GridBagConstraints.NORTHWEST;
                cc.insets = new Insets(row == 0 ? 0 : 8, 0, 2, 0);
                panel.add(checkBox, cc);
                if (h != null && !h.isBlank()) {
                    panel.add(createHintLabel(h), hintConstraints(row + 1));
                }
                return new BuiltField(key, () -> {
                    Boolean value = checkBox.isSelected();
                    for (var rule : snapshotRules) {
                        rule.check(value, checkBox);
                    }
                    return value;
                });
            };
        }
    }

    /**
     * Configuration for a single-choice dropdown field.
     *
     * @param <T> option type
     */
    public static final class ChoiceField<T> implements Field<T>, FieldConfig {
        private final String label;
        private final List<T> options;
        private final T initialValue;
        private Function<T, String> formatter = Objects::toString;
        private String hint;
        private final List<ValueRule<T>> rules = new ArrayList<>();

        private ChoiceField(String label, List<T> options, T initialValue) {
            this.label = label;
            this.options = options;
            this.initialValue = initialValue;
        }

        /**
         * Configures how each option is rendered in the dropdown list.
         *
         * @param formatter display formatter mapping each option to label text
         * @return {@code this} for chaining
         * @throws NullPointerException if {@code formatter} is null
         */
        public ChoiceField<T> display(Function<T, String> formatter) {
            this.formatter = Objects.requireNonNull(formatter, "Display formatter must not be null.");
            return this;
        }

        /**
         * Sets optional helper text displayed beneath this field.
         *
         * @param hint helper hint text (null clears the hint)
         * @return {@code this} for chaining
         */
        public ChoiceField<T> hint(String hint) {
            this.hint = hint;
            return this;
        }

        /**
         * Adds a predicate validation rule checked on submission.
         *
         * @param rule predicate that must return {@code true} for valid values
         * @param message error message presented if the predicate returns {@code false}
         * @return {@code this} for chaining
         * @throws NullPointerException if {@code rule} or {@code message} is null
         */
        public ChoiceField<T> validate(Predicate<T> rule, String message) {
            Objects.requireNonNull(rule, "Validation rule must not be null.");
            Objects.requireNonNull(message, "Validation message must not be null.");
            this.rules.add(new PredicateValueRule<>(new ValidatorRule<>(rule, message)));
            return this;
        }

        /**
         * Adds a custom consumer validator checked on submission.
         *
         * @param validator consumer that throws {@link IllegalArgumentException} when invalid
         * @return {@code this} for chaining
         * @throws NullPointerException if {@code validator} is null
         */
        public ChoiceField<T> validate(Consumer<T> validator) {
            Objects.requireNonNull(validator, "Validator must not be null.");
            this.rules.add(new ConsumerValueRule<>(new ValidatorConsumer<>(validator)));
            return this;
        }

        @Override
        @SuppressWarnings("unchecked")
        public ItemSnapshot snapshot() {
            final ChoiceField<T> key = this;
            final String lbl = this.label;
            final List<T> opts = this.options;
            final T init = this.initialValue;
            final Function<T, String> fmt = this.formatter;
            final String h = this.hint;
            final List<ValueRule<T>> snapshotRules = List.copyOf(this.rules);
            return (panel, gbc, row) -> {
                var model = new DefaultComboBoxModel<T>();
                for (T option : opts) {
                    model.addElement(option);
                }
                var combo = new JComboBox<>(model);
                combo.setRenderer(new DefaultListCellRenderer() {
                    @Override
                    public Component getListCellRendererComponent(JList<?> list, Object value,
                        int index, boolean isSelected, boolean cellHasFocus) {
                        super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                        if (value != null) {
                            setText(Objects.requireNonNullElse(fmt.apply((T) value), ""));
                        }
                        return this;
                    }
                });
                combo.setSelectedItem(init);
                if (h != null && !h.isBlank()) combo.setToolTipText(h);
                addLabeledRow(panel, gbc, row, lbl, combo, h, false);
                String errLabel = displayLabel(lbl);
                return new BuiltField(key, () -> {
                    int idx = combo.getSelectedIndex();
                    if (idx < 0 || idx >= opts.size()) {
                        throw new FieldValidationException(errLabel + " is required.", combo);
                    }
                    T selected = opts.get(idx);
                    for (var rule : snapshotRules) {
                        rule.check(selected, combo);
                    }
                    return selected;
                });
            };
        }
    }

    /**
     * Configuration for a multi-choice checkbox group field yielding an immutable list in option order.
     *
     * @param <T> option type
     */
    public static final class MultiChoiceField<T> implements Field<List<T>>, FieldConfig {
        private final String label;
        private final List<T> options;
        private final List<T> initialSelection;
        private int minSelected;
        private Function<T, String> formatter = Objects::toString;
        private String hint;
        private final List<ValueRule<List<T>>> rules = new ArrayList<>();

        private MultiChoiceField(String label, List<T> options, List<T> initialSelection) {
            this.label = label;
            this.options = options;
            this.initialSelection = initialSelection;
        }

        /**
         * Requires at least one option to be selected on submission.
         *
         * @return {@code this} for chaining
         */
        public MultiChoiceField<T> required() {
            return minSelected(1);
        }

        /**
         * Requires at least {@code minimum} options to be selected on submission.
         *
         * @param minimum minimum number of selected options (between 0 and the number of options)
         * @return {@code this} for chaining
         * @throws IllegalArgumentException if {@code minimum} is negative or exceeds the option count
         */
        public MultiChoiceField<T> minSelected(int minimum) {
            if (minimum < 0 || minimum > options.size()) {
                throw new IllegalArgumentException(
                    "Minimum selection count must be between 0 and " + options.size() + ".");
            }
            this.minSelected = minimum;
            return this;
        }

        /**
         * Configures how each option checkbox is labeled.
         *
         * @param formatter display formatter mapping each option to label text
         * @return {@code this} for chaining
         * @throws NullPointerException if {@code formatter} is null
         */
        public MultiChoiceField<T> display(Function<T, String> formatter) {
            this.formatter = Objects.requireNonNull(formatter, "Display formatter must not be null.");
            return this;
        }

        /**
         * Sets optional helper text displayed beneath this field.
         *
         * @param hint helper hint text (null clears the hint)
         * @return {@code this} for chaining
         */
        public MultiChoiceField<T> hint(String hint) {
            this.hint = hint;
            return this;
        }

        /**
         * Adds a predicate validation rule checked on submission.
         *
         * @param rule predicate that must return {@code true} for valid selections
         * @param message error message presented if the predicate returns {@code false}
         * @return {@code this} for chaining
         * @throws NullPointerException if {@code rule} or {@code message} is null
         */
        public MultiChoiceField<T> validate(Predicate<List<T>> rule, String message) {
            Objects.requireNonNull(rule, "Validation rule must not be null.");
            Objects.requireNonNull(message, "Validation message must not be null.");
            this.rules.add(new PredicateValueRule<>(new ValidatorRule<>(rule, message)));
            return this;
        }

        /**
         * Adds a custom consumer validator checked on submission.
         *
         * @param validator consumer that throws {@link IllegalArgumentException} when invalid
         * @return {@code this} for chaining
         * @throws NullPointerException if {@code validator} is null
         */
        public MultiChoiceField<T> validate(Consumer<List<T>> validator) {
            Objects.requireNonNull(validator, "Validator must not be null.");
            this.rules.add(new ConsumerValueRule<>(new ValidatorConsumer<>(validator)));
            return this;
        }

        @Override
        public ItemSnapshot snapshot() {
            final MultiChoiceField<T> key = this;
            final String lbl = this.label;
            final List<T> opts = this.options;
            final List<T> init = this.initialSelection;
            final int minSel = this.minSelected;
            final Function<T, String> fmt = this.formatter;
            final String h = this.hint;
            final List<ValueRule<List<T>>> snapshotRules = List.copyOf(this.rules);
            return (panel, gbc, row) -> {
                var boxPanel = new JPanel();
                boxPanel.setLayout(new BoxLayout(boxPanel, BoxLayout.Y_AXIS));
                var boxes = new ArrayList<JCheckBox>(opts.size());
                for (T option : opts) {
                    String text = Objects.requireNonNullElse(fmt.apply(option), "");
                    var box = new JCheckBox(text, init.contains(option));
                    box.setAlignmentX(Component.LEFT_ALIGNMENT);
                    if (h != null && !h.isBlank()) box.setToolTipText(h);
                    boxes.add(box);
                    boxPanel.add(box);
                }
                JComponent control;
                if (opts.size() > 6) {
                    var scroll = new JScrollPane(boxPanel);
                    scroll.setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createLineBorder(SUBTLE_BORDER),
                        BorderFactory.createEmptyBorder(2, 2, 2, 2)));
                    scroll.getVerticalScrollBar().setUnitIncrement(16);
                    Dimension pref = boxPanel.getPreferredSize();
                    scroll.setPreferredSize(new Dimension(Math.max(240, pref.width + 24), Math.min(180, pref.height + 8)));
                    control = scroll;
                } else {
                    control = boxPanel;
                }
                addLabeledRow(panel, gbc, row, lbl, control, h, false);
                String errLabel = displayLabel(lbl);
                return new BuiltField(key, () -> {
                    var chosen = new ArrayList<T>();
                    for (int i = 0; i < opts.size(); i++) {
                        if (boxes.get(i).isSelected()) chosen.add(opts.get(i));
                    }
                    List<T> selected = List.copyOf(chosen);
                    if (selected.size() < minSel) {
                        String msg = minSel == 1
                            ? errLabel + " requires at least one selection."
                            : errLabel + " requires at least " + minSel + " selections.";
                        throw new FieldValidationException(msg, boxPanel);
                    }
                    for (var rule : snapshotRules) {
                        rule.check(selected, boxPanel);
                    }
                    return selected;
                });
            };
        }
    }

    private enum PathMode { ANY, FILES_ONLY, DIRECTORIES_ONLY }

    /**
     * Configuration for a required local filesystem {@link Path} field with a lazy browse button.
     */
    public static final class PathField implements Field<Path>, FieldConfig {
        private final String label;
        private final String initialText;
        private PathMode mode = PathMode.ANY;
        private boolean existing;
        private String hint;
        private final List<ValueRule<Path>> rules = new ArrayList<>();

        private PathField(String label, String initialText) {
            this.label = label;
            this.initialText = initialText;
        }

        /**
         * Restricts the path to a file rather than a directory.
         *
         * @return {@code this} for chaining
         */
        public PathField filesOnly() {
            this.mode = PathMode.FILES_ONLY;
            return this;
        }

        /**
         * Restricts the path to a directory rather than a regular file.
         *
         * @return {@code this} for chaining
         */
        public PathField directoriesOnly() {
            this.mode = PathMode.DIRECTORIES_ONLY;
            return this;
        }

        /**
         * Requires the entered path to exist on disk when submitted.
         *
         * @return {@code this} for chaining
         */
        public PathField existing() {
            this.existing = true;
            return this;
        }

        /**
         * Sets optional helper text displayed beneath this field.
         *
         * @param hint helper hint text (null clears the hint)
         * @return {@code this} for chaining
         */
        public PathField hint(String hint) {
            this.hint = hint;
            return this;
        }

        /**
         * Adds a predicate validation rule checked on submission.
         *
         * @param rule predicate that must return {@code true} for valid paths
         * @param message error message presented if the predicate returns {@code false}
         * @return {@code this} for chaining
         * @throws NullPointerException if {@code rule} or {@code message} is null
         */
        public PathField validate(Predicate<Path> rule, String message) {
            Objects.requireNonNull(rule, "Validation rule must not be null.");
            Objects.requireNonNull(message, "Validation message must not be null.");
            this.rules.add(new PredicateValueRule<>(new ValidatorRule<>(rule, message)));
            return this;
        }

        /**
         * Adds a custom consumer validator checked on submission.
         *
         * @param validator consumer that throws {@link IllegalArgumentException} when invalid
         * @return {@code this} for chaining
         * @throws NullPointerException if {@code validator} is null
         */
        public PathField validate(Consumer<Path> validator) {
            Objects.requireNonNull(validator, "Validator must not be null.");
            this.rules.add(new ConsumerValueRule<>(new ValidatorConsumer<>(validator)));
            return this;
        }

        @Override
        public ItemSnapshot snapshot() {
            final PathField key = this;
            final String lbl = this.label;
            final String init = this.initialText;
            final PathMode m = this.mode;
            final boolean reqExisting = this.existing;
            final String h = this.hint;
            final List<ValueRule<Path>> snapshotRules = List.copyOf(this.rules);
            return (panel, gbc, row) -> {
                var textField = new JTextField(init, 22);
                var container = buildPathControl(textField, m, h);
                addLabeledRow(panel, gbc, row, lbl, container, h, false);
                String errLabel = displayLabel(lbl);
                return new BuiltField(key, () -> {
                    String raw = textField.getText().strip();
                    if (raw.isEmpty()) {
                        throw new FieldValidationException(errLabel + " is required.", textField);
                    }
                    Path path = parseAndValidatePath(raw, m, reqExisting, errLabel, textField);
                    for (var rule : snapshotRules) {
                        rule.check(path, textField);
                    }
                    return path;
                });
            };
        }
    }

    /**
     * Configuration for an optional local filesystem {@link Path} field yielding {@link Optional#empty()}
     * when blank.
     */
    public static final class OptionalPathField implements Field<Optional<Path>>, FieldConfig {
        private final String label;
        private PathMode mode = PathMode.ANY;
        private boolean existing;
        private String hint;
        private final List<ValueRule<Optional<Path>>> rules = new ArrayList<>();

        private OptionalPathField(String label) {
            this.label = label;
        }

        /**
         * Restricts non-empty paths to a file rather than a directory.
         *
         * @return {@code this} for chaining
         */
        public OptionalPathField filesOnly() {
            this.mode = PathMode.FILES_ONLY;
            return this;
        }

        /**
         * Restricts non-empty paths to a directory rather than a regular file.
         *
         * @return {@code this} for chaining
         */
        public OptionalPathField directoriesOnly() {
            this.mode = PathMode.DIRECTORIES_ONLY;
            return this;
        }

        /**
         * Requires a non-empty path to exist on disk when submitted.
         *
         * @return {@code this} for chaining
         */
        public OptionalPathField existing() {
            this.existing = true;
            return this;
        }

        /**
         * Sets optional helper text displayed beneath this field.
         *
         * @param hint helper hint text (null clears the hint)
         * @return {@code this} for chaining
         */
        public OptionalPathField hint(String hint) {
            this.hint = hint;
            return this;
        }

        /**
         * Adds a predicate validation rule checked on submission.
         *
         * @param rule predicate that must return {@code true} for valid values
         * @param message error message presented if the predicate returns {@code false}
         * @return {@code this} for chaining
         * @throws NullPointerException if {@code rule} or {@code message} is null
         */
        public OptionalPathField validate(Predicate<Optional<Path>> rule, String message) {
            Objects.requireNonNull(rule, "Validation rule must not be null.");
            Objects.requireNonNull(message, "Validation message must not be null.");
            this.rules.add(new PredicateValueRule<>(new ValidatorRule<>(rule, message)));
            return this;
        }

        /**
         * Adds a custom consumer validator checked on submission.
         *
         * @param validator consumer that throws {@link IllegalArgumentException} when invalid
         * @return {@code this} for chaining
         * @throws NullPointerException if {@code validator} is null
         */
        public OptionalPathField validate(Consumer<Optional<Path>> validator) {
            Objects.requireNonNull(validator, "Validator must not be null.");
            this.rules.add(new ConsumerValueRule<>(new ValidatorConsumer<>(validator)));
            return this;
        }

        @Override
        public ItemSnapshot snapshot() {
            final OptionalPathField key = this;
            final String lbl = this.label;
            final PathMode m = this.mode;
            final boolean reqExisting = this.existing;
            final String h = this.hint;
            final List<ValueRule<Optional<Path>>> snapshotRules = List.copyOf(this.rules);
            return (panel, gbc, row) -> {
                var textField = new JTextField("", 22);
                var container = buildPathControl(textField, m, h);
                addLabeledRow(panel, gbc, row, lbl, container, h, false);
                String errLabel = displayLabel(lbl);
                return new BuiltField(key, () -> {
                    String raw = textField.getText().strip();
                    Optional<Path> value;
                    if (raw.isEmpty()) {
                        value = Optional.empty();
                    } else {
                        value = Optional.of(parseAndValidatePath(raw, m, reqExisting, errLabel, textField));
                    }
                    for (var rule : snapshotRules) {
                        rule.check(value, textField);
                    }
                    return value;
                });
            };
        }
    }

    private static JPanel buildPathControl(JTextField textField, PathMode mode, String hint) {
        if (hint != null && !hint.isBlank()) textField.setToolTipText(hint);
        var browse = new JButton("Browse...");
        browse.addActionListener(event -> {
            var chooser = new JFileChooser();
            if (mode == PathMode.FILES_ONLY) {
                chooser.setFileSelectionMode(JFileChooser.FILES_ONLY);
            } else if (mode == PathMode.DIRECTORIES_ONLY) {
                chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
            } else {
                chooser.setFileSelectionMode(JFileChooser.FILES_AND_DIRECTORIES);
            }
            String current = textField.getText().strip();
            if (!current.isEmpty()) {
                try {
                    Path candidate = Path.of(current);
                    if (Files.isDirectory(candidate)) {
                        chooser.setCurrentDirectory(candidate.toFile());
                    } else if (candidate.getParent() != null && Files.isDirectory(candidate.getParent())) {
                        chooser.setCurrentDirectory(candidate.getParent().toFile());
                        chooser.setSelectedFile(candidate.toFile());
                    }
                } catch (InvalidPathException ignored) {
                    // Keep the chooser default directory when the text is not a valid path.
                }
            }
            Window owner = SwingUtilities.getWindowAncestor(browse);
            boolean wasAlwaysOnTop = owner != null && owner.isAlwaysOnTop();
            if (owner != null && wasAlwaysOnTop) {
                owner.setAlwaysOnTop(false);
            }
            try {
                if (chooser.showOpenDialog(owner) == JFileChooser.APPROVE_OPTION
                    && chooser.getSelectedFile() != null) {
                    textField.setText(chooser.getSelectedFile().toPath().toString());
                }
            } finally {
                if (owner != null && wasAlwaysOnTop) {
                    owner.setAlwaysOnTop(true);
                }
            }
        });
        var rowPanel = new JPanel(new BorderLayout(6, 0));
        rowPanel.add(textField, BorderLayout.CENTER);
        rowPanel.add(browse, BorderLayout.EAST);
        return rowPanel;
    }

    private static Path parseAndValidatePath(String raw, PathMode mode, boolean existing,
        String errLabel, JComponent focusTarget) {
        Path path;
        try {
            path = Path.of(raw);
        } catch (InvalidPathException invalid) {
            throw new FieldValidationException(errLabel + " must be a valid path.", focusTarget, invalid);
        }
        if (mode == PathMode.FILES_ONLY) {
            if (existing) {
                if (!Files.isRegularFile(path)) {
                    throw new FieldValidationException(errLabel + " must be an existing file.", focusTarget);
                }
            } else if (Files.isDirectory(path)) {
                throw new FieldValidationException(errLabel + " must be a file path, not a directory.", focusTarget);
            }
        } else if (mode == PathMode.DIRECTORIES_ONLY) {
            if (existing) {
                if (!Files.isDirectory(path)) {
                    throw new FieldValidationException(errLabel + " must be an existing directory.", focusTarget);
                }
            } else if (Files.exists(path) && !Files.isDirectory(path)) {
                throw new FieldValidationException(errLabel + " must be a directory path, not a file.", focusTarget);
            }
        } else if (existing && !Files.exists(path)) {
            throw new FieldValidationException(errLabel + " must exist.", focusTarget);
        }
        return path;
    }

    /**
     * Configuration for a caller-supplied Swing component exposed as a typed {@link Field}.
     *
     * @param <V> value type read from the custom component
     */
    public static final class CustomField<V> implements Field<V>, FieldConfig {
        private final String label;
        private final Supplier<? extends JComponent> factory;
        private final Function<JComponent, V> reader;
        private String hint;
        private final List<ValueRule<V>> rules = new ArrayList<>();

        @SuppressWarnings("unchecked")
        private <C extends JComponent> CustomField(String label, Supplier<C> factory, Function<C, V> reader) {
            this.label = label;
            this.factory = factory;
            this.reader = component -> reader.apply((C) component);
        }

        /**
         * Sets optional helper text displayed beneath this field.
         *
         * @param hint helper hint text (null clears the hint)
         * @return {@code this} for chaining
         */
        public CustomField<V> hint(String hint) {
            this.hint = hint;
            return this;
        }

        /**
         * Adds a predicate validation rule checked on submission.
         *
         * @param rule predicate that must return {@code true} for valid values
         * @param message error message presented if the predicate returns {@code false}
         * @return {@code this} for chaining
         * @throws NullPointerException if {@code rule} or {@code message} is null
         */
        public CustomField<V> validate(Predicate<V> rule, String message) {
            Objects.requireNonNull(rule, "Validation rule must not be null.");
            Objects.requireNonNull(message, "Validation message must not be null.");
            this.rules.add(new PredicateValueRule<>(new ValidatorRule<>(rule, message)));
            return this;
        }

        /**
         * Adds a custom consumer validator checked on submission.
         *
         * @param validator consumer that throws {@link IllegalArgumentException} when invalid
         * @return {@code this} for chaining
         * @throws NullPointerException if {@code validator} is null
         */
        public CustomField<V> validate(Consumer<V> validator) {
            Objects.requireNonNull(validator, "Validator must not be null.");
            this.rules.add(new ConsumerValueRule<>(new ValidatorConsumer<>(validator)));
            return this;
        }

        @Override
        public ItemSnapshot snapshot() {
            final CustomField<V> key = this;
            final String lbl = this.label;
            final Supplier<? extends JComponent> compFactory = this.factory;
            final Function<JComponent, V> valueReader = this.reader;
            final String h = this.hint;
            final List<ValueRule<V>> snapshotRules = List.copyOf(this.rules);
            return (panel, gbc, row) -> {
                JComponent control = Objects.requireNonNull(
                    compFactory.get(), "Custom component factory returned null.");
                if (h != null && !h.isBlank() && control.getToolTipText() == null) {
                    control.setToolTipText(h);
                }
                addLabeledRow(panel, gbc, row, lbl, control, h, false);
                String errLabel = displayLabel(lbl);
                return new BuiltField(key, () -> {
                    V value;
                    try {
                        value = valueReader.apply(control);
                    } catch (IllegalArgumentException invalid) {
                        if (invalid instanceof FieldValidationException fve) throw fve;
                        throw new FieldValidationException(invalid.getMessage(), control, invalid);
                    }
                    if (value == null) {
                        throw new FieldValidationException(errLabel + " is required.", control);
                    }
                    for (var rule : snapshotRules) {
                        rule.check(value, control);
                    }
                    return value;
                });
            };
        }
    }

    private record NoteItem(String text) implements FormItem {
        @Override
        public ItemSnapshot snapshot() {
            final String noteText = this.text;
            return (panel, gbc, row) -> {
                var area = new JTextArea(noteText);
                area.setEditable(false);
                area.setFocusable(false);
                area.setOpaque(false);
                area.setLineWrap(true);
                area.setWrapStyleWord(true);
                Font labelFont = UIManager.getFont("Label.font");
                if (labelFont != null) area.setFont(labelFont);
                area.setSize(360, Short.MAX_VALUE);
                area.setPreferredSize(new Dimension(360, area.getPreferredSize().height));

                var nc = (GridBagConstraints) gbc.clone();
                nc.gridx = 0;
                nc.gridy = row;
                nc.gridwidth = 2;
                nc.weightx = 1.0;
                nc.weighty = 0.0;
                nc.fill = GridBagConstraints.HORIZONTAL;
                nc.anchor = GridBagConstraints.NORTHWEST;
                nc.insets = new Insets(row == 0 ? 0 : 8, 0, 4, 0);
                panel.add(area, nc);
                return null;
            };
        }
    }

    private record ComponentItem(String label, Supplier<? extends JComponent> factory) implements FormItem {
        @Override
        public ItemSnapshot snapshot() {
            final String lbl = this.label;
            final Supplier<? extends JComponent> compFactory = this.factory;
            return (panel, gbc, row) -> {
                JComponent control = Objects.requireNonNull(
                    compFactory.get(), "Component factory returned null.");
                if (lbl == null) {
                    var cc = (GridBagConstraints) gbc.clone();
                    cc.gridx = 0;
                    cc.gridy = row;
                    cc.gridwidth = 2;
                    cc.weightx = 1.0;
                    cc.weighty = 0.0;
                    cc.fill = GridBagConstraints.HORIZONTAL;
                    cc.anchor = GridBagConstraints.NORTHWEST;
                    cc.insets = new Insets(row == 0 ? 0 : 8, 0, 2, 0);
                    panel.add(control, cc);
                } else {
                    addLabeledRow(panel, gbc, row, lbl, control, null, false);
                }
                return null;
            };
        }
    }

    /**
     * Fluent builder for composing EDT-safe Swing forms with typed fields, validations,
     * read-only notes, and custom Swing components.
     */
    public static final class Builder {
        private final List<FormItem> items = new ArrayList<>();
        private final List<Consumer<Values>> validators = new ArrayList<>();

        private Builder() {}

        /**
         * Adds a single-line text field with an empty initial value.
         *
         * @param label field label shown beside the input
         * @return a typed {@link TextField} configurer and handle
         * @throws NullPointerException if {@code label} is null
         */
        public TextField text(String label) {
            return text(label, "");
        }

        /**
         * Adds a single-line text field with an initial value.
         *
         * @param label field label shown beside the input
         * @param initialValue initial text (null is treated as empty)
         * @return a typed {@link TextField} configurer and handle
         * @throws NullPointerException if {@code label} is null
         */
        public TextField text(String label, String initialValue) {
            Objects.requireNonNull(label, "Field label must not be null.");
            var field = new TextField(label, Objects.requireNonNullElse(initialValue, ""), TextMode.SINGLE, 1);
            items.add(field);
            return field;
        }

        /**
         * Adds a multi-line text area with 4 visible rows and an empty initial value.
         *
         * @param label field label shown beside the input
         * @return a typed {@link TextField} configurer and handle
         * @throws NullPointerException if {@code label} is null
         */
        public TextField textArea(String label) {
            return textArea(label, "", 4);
        }

        /**
         * Adds a multi-line text area with the specified number of visible rows.
         *
         * @param label field label shown beside the input
         * @param rows positive number of visible rows
         * @return a typed {@link TextField} configurer and handle
         * @throws NullPointerException if {@code label} is null
         * @throws IllegalArgumentException if {@code rows} is not positive
         */
        public TextField textArea(String label, int rows) {
            return textArea(label, "", rows);
        }

        /**
         * Adds a multi-line text area with an initial value and visible row count.
         *
         * @param label field label shown beside the input
         * @param initialValue initial text (null is treated as empty)
         * @param rows positive number of visible rows
         * @return a typed {@link TextField} configurer and handle
         * @throws NullPointerException if {@code label} is null
         * @throws IllegalArgumentException if {@code rows} is not positive
         */
        public TextField textArea(String label, String initialValue, int rows) {
            Objects.requireNonNull(label, "Field label must not be null.");
            if (rows <= 0) throw new IllegalArgumentException("Text area rows must be positive.");
            var field = new TextField(label, Objects.requireNonNullElse(initialValue, ""), TextMode.AREA, rows);
            items.add(field);
            return field;
        }

        /**
         * Adds a masked password/secret text field.
         *
         * @param label field label shown beside the input
         * @return a typed {@link TextField} configurer and handle
         * @throws NullPointerException if {@code label} is null
         */
        public TextField secret(String label) {
            Objects.requireNonNull(label, "Field label must not be null.");
            var field = new TextField(label, "", TextMode.SECRET, 1);
            items.add(field);
            return field;
        }

        /**
         * Adds a required whole-number field with an empty initial value.
         *
         * @param label field label shown beside the input
         * @return a typed {@link NumberField} configurer and handle
         * @throws NullPointerException if {@code label} is null
         */
        public NumberField<Integer> integer(String label) {
            Objects.requireNonNull(label, "Field label must not be null.");
            var field = new NumberField<Integer>(label, "", false);
            items.add(field);
            return field;
        }

        /**
         * Adds a required whole-number field pre-populated with an initial value.
         *
         * @param label field label shown beside the input
         * @param initialValue initial integer value
         * @return a typed {@link NumberField} configurer and handle
         * @throws NullPointerException if {@code label} is null
         */
        public NumberField<Integer> integer(String label, int initialValue) {
            Objects.requireNonNull(label, "Field label must not be null.");
            var field = new NumberField<Integer>(label, Integer.toString(initialValue), false);
            items.add(field);
            return field;
        }

        /**
         * Adds an optional whole-number field returning {@link Optional#empty()} when blank.
         *
         * @param label field label shown beside the input
         * @return a typed {@link OptionalNumberField} configurer and handle
         * @throws NullPointerException if {@code label} is null
         */
        public OptionalNumberField<Integer> optionalInteger(String label) {
            Objects.requireNonNull(label, "Field label must not be null.");
            var field = new OptionalNumberField<Integer>(label, false);
            items.add(field);
            return field;
        }

        /**
         * Adds a required finite floating-point number field with an empty initial value.
         *
         * @param label field label shown beside the input
         * @return a typed {@link NumberField} configurer and handle
         * @throws NullPointerException if {@code label} is null
         */
        public NumberField<Double> decimal(String label) {
            Objects.requireNonNull(label, "Field label must not be null.");
            var field = new NumberField<Double>(label, "", true);
            items.add(field);
            return field;
        }

        /**
         * Adds a required finite floating-point number field pre-populated with an initial value.
         *
         * @param label field label shown beside the input
         * @param initialValue finite initial decimal value
         * @return a typed {@link NumberField} configurer and handle
         * @throws NullPointerException if {@code label} is null
         * @throws IllegalArgumentException if {@code initialValue} is not finite
         */
        public NumberField<Double> decimal(String label, double initialValue) {
            Objects.requireNonNull(label, "Field label must not be null.");
            if (!Double.isFinite(initialValue)) {
                throw new IllegalArgumentException("Initial decimal value must be finite.");
            }
            var field = new NumberField<Double>(label, Double.toString(initialValue), true);
            items.add(field);
            return field;
        }

        /**
         * Adds an optional finite floating-point number field returning {@link Optional#empty()} when blank.
         *
         * @param label field label shown beside the input
         * @return a typed {@link OptionalNumberField} configurer and handle
         * @throws NullPointerException if {@code label} is null
         */
        public OptionalNumberField<Double> optionalDecimal(String label) {
            Objects.requireNonNull(label, "Field label must not be null.");
            var field = new OptionalNumberField<Double>(label, true);
            items.add(field);
            return field;
        }

        /**
         * Adds an unchecked boolean checkbox field.
         *
         * @param label checkbox label
         * @return a typed {@link FlagField} configurer and handle
         * @throws NullPointerException if {@code label} is null
         */
        public FlagField flag(String label) {
            return flag(label, false);
        }

        /**
         * Adds a boolean checkbox field with an initial checked state.
         *
         * @param label checkbox label
         * @param initialValue initial checked state
         * @return a typed {@link FlagField} configurer and handle
         * @throws NullPointerException if {@code label} is null
         */
        public FlagField flag(String label, boolean initialValue) {
            Objects.requireNonNull(label, "Field label must not be null.");
            var field = new FlagField(label, initialValue);
            items.add(field);
            return field;
        }

        /**
         * Adds a single-choice dropdown initialized to the first option.
         *
         * @param <T> option type
         * @param label field label shown beside the dropdown
         * @param options non-null, non-empty list of non-null options
         * @return a typed {@link ChoiceField} configurer and handle
         * @throws NullPointerException if {@code label}, {@code options}, or any option element is null
         * @throws IllegalArgumentException if {@code options} is empty
         */
        public <T> ChoiceField<T> choice(String label, List<T> options) {
            Objects.requireNonNull(label, "Field label must not be null.");
            Objects.requireNonNull(options, "Choice options must not be null.");
            List<T> copy = List.copyOf(options);
            if (copy.isEmpty()) throw new IllegalArgumentException("Choice options must not be empty.");
            var field = new ChoiceField<>(label, copy, copy.getFirst());
            items.add(field);
            return field;
        }

        /**
         * Adds a single-choice dropdown initialized to {@code initialValue}.
         *
         * @param <T> option type
         * @param label field label shown beside the dropdown
         * @param options non-null, non-empty list of non-null options
         * @param initialValue option initially selected
         * @return a typed {@link ChoiceField} configurer and handle
         * @throws NullPointerException if {@code label}, {@code options}, {@code initialValue}, or any option is null
         * @throws IllegalArgumentException if {@code options} is empty or does not contain {@code initialValue}
         */
        public <T> ChoiceField<T> choice(String label, List<T> options, T initialValue) {
            Objects.requireNonNull(label, "Field label must not be null.");
            Objects.requireNonNull(options, "Choice options must not be null.");
            Objects.requireNonNull(initialValue, "Initial choice must not be null.");
            List<T> copy = List.copyOf(options);
            if (copy.isEmpty()) throw new IllegalArgumentException("Choice options must not be empty.");
            if (!copy.contains(initialValue)) {
                throw new IllegalArgumentException("Initial choice must be one of the available options.");
            }
            var field = new ChoiceField<>(label, copy, initialValue);
            items.add(field);
            return field;
        }

        /**
         * Adds a single-choice dropdown over all constants of an enum type.
         *
         * @param <E> enum type
         * @param label field label shown beside the dropdown
         * @param enumType enum class supplying the options
         * @return a typed {@link ChoiceField} configurer and handle
         * @throws NullPointerException if {@code label} or {@code enumType} is null
         * @throws IllegalArgumentException if the enum defines no constants
         */
        public <E extends Enum<E>> ChoiceField<E> choice(String label, Class<E> enumType) {
            Objects.requireNonNull(enumType, "Enum type must not be null.");
            E[] constants = enumType.getEnumConstants();
            if (constants == null || constants.length == 0) {
                throw new IllegalArgumentException("Enum type must define at least one constant.");
            }
            return choice(label, List.of(constants));
        }

        /**
         * Adds a single-choice dropdown over an enum type initialized to {@code initialValue}.
         *
         * @param <E> enum type
         * @param label field label shown beside the dropdown
         * @param enumType enum class supplying the options
         * @param initialValue initially selected enum constant
         * @return a typed {@link ChoiceField} configurer and handle
         * @throws NullPointerException if {@code label}, {@code enumType}, or {@code initialValue} is null
         * @throws IllegalArgumentException if the enum defines no constants
         */
        public <E extends Enum<E>> ChoiceField<E> choice(String label, Class<E> enumType, E initialValue) {
            Objects.requireNonNull(enumType, "Enum type must not be null.");
            Objects.requireNonNull(initialValue, "Initial choice must not be null.");
            E[] constants = enumType.getEnumConstants();
            if (constants == null || constants.length == 0) {
                throw new IllegalArgumentException("Enum type must define at least one constant.");
            }
            return choice(label, List.of(constants), initialValue);
        }

        /**
         * Adds a multi-choice checkbox list with nothing initially selected.
         *
         * @param <T> option type
         * @param label field label shown beside the options
         * @param options non-null, non-empty list of non-null options
         * @return a typed {@link MultiChoiceField} configurer and handle
         * @throws NullPointerException if {@code label}, {@code options}, or any option is null
         * @throws IllegalArgumentException if {@code options} is empty
         */
        public <T> MultiChoiceField<T> multiChoice(String label, List<T> options) {
            return multiChoice(label, options, List.of());
        }

        /**
         * Adds a multi-choice checkbox list with an initial selection.
         *
         * @param <T> option type
         * @param label field label shown beside the options
         * @param options non-null, non-empty list of non-null options
         * @param initialSelection non-null list of initially checked options
         * @return a typed {@link MultiChoiceField} configurer and handle
         * @throws NullPointerException if {@code label}, {@code options}, {@code initialSelection}, or any element is null
         * @throws IllegalArgumentException if {@code options} is empty or {@code initialSelection} contains an unknown option
         */
        public <T> MultiChoiceField<T> multiChoice(String label, List<T> options, List<T> initialSelection) {
            Objects.requireNonNull(label, "Field label must not be null.");
            Objects.requireNonNull(options, "Multi-choice options must not be null.");
            Objects.requireNonNull(initialSelection, "Initial selection must not be null.");
            List<T> optsCopy = List.copyOf(options);
            if (optsCopy.isEmpty()) throw new IllegalArgumentException("Multi-choice options must not be empty.");
            List<T> initCopy = List.copyOf(initialSelection);
            for (T selected : initCopy) {
                if (!optsCopy.contains(selected)) {
                    throw new IllegalArgumentException("Initial selection must be contained in options.");
                }
            }
            var field = new MultiChoiceField<>(label, optsCopy, initCopy);
            items.add(field);
            return field;
        }

        /**
         * Adds a required filesystem path field with an empty initial value and a lazy browse button.
         *
         * @param label field label shown beside the input
         * @return a typed {@link PathField} configurer and handle
         * @throws NullPointerException if {@code label} is null
         */
        public PathField path(String label) {
            Objects.requireNonNull(label, "Field label must not be null.");
            var field = new PathField(label, "");
            items.add(field);
            return field;
        }

        /**
         * Adds a required filesystem path field pre-populated with an initial path.
         *
         * @param label field label shown beside the input
         * @param initialValue initial path value
         * @return a typed {@link PathField} configurer and handle
         * @throws NullPointerException if {@code label} or {@code initialValue} is null
         */
        public PathField path(String label, Path initialValue) {
            Objects.requireNonNull(label, "Field label must not be null.");
            Objects.requireNonNull(initialValue, "Initial path must not be null.");
            var field = new PathField(label, initialValue.toString());
            items.add(field);
            return field;
        }

        /**
         * Adds an optional filesystem path field returning {@link Optional#empty()} when blank.
         *
         * @param label field label shown beside the input
         * @return a typed {@link OptionalPathField} configurer and handle
         * @throws NullPointerException if {@code label} is null
         */
        public OptionalPathField optionalPath(String label) {
            Objects.requireNonNull(label, "Field label must not be null.");
            var field = new OptionalPathField(label);
            items.add(field);
            return field;
        }

        /**
         * Adds a non-focusable, word-wrapping read-only explanatory note block.
         *
         * @param text note content
         * @return {@code this} for chaining
         * @throws NullPointerException if {@code text} is null
         */
        public Builder note(String text) {
            Objects.requireNonNull(text, "Note text must not be null.");
            items.add(new NoteItem(text));
            return this;
        }

        /**
         * Adds an auxiliary Swing component built on the desktop event thread spanning the form width.
         *
         * @param factory Swing component factory invoked on the desktop event thread
         * @return {@code this} for chaining
         * @throws NullPointerException if {@code factory} is null
         */
        public Builder component(Supplier<? extends JComponent> factory) {
            Objects.requireNonNull(factory, "Component factory must not be null.");
            items.add(new ComponentItem(null, factory));
            return this;
        }

        /**
         * Adds a labeled auxiliary Swing component built on the desktop event thread.
         *
         * @param label field label shown beside the component
         * @param factory Swing component factory invoked on the desktop event thread
         * @return {@code this} for chaining
         * @throws NullPointerException if {@code label} or {@code factory} is null
         */
        public Builder component(String label, Supplier<? extends JComponent> factory) {
            Objects.requireNonNull(label, "Component label must not be null.");
            Objects.requireNonNull(factory, "Component factory must not be null.");
            items.add(new ComponentItem(label, factory));
            return this;
        }

        /**
         * Adds a custom Swing input component built on the desktop event thread whose value is
         * validated and returned through {@link Values}.
         *
         * @param <C> Swing component type
         * @param <V> value type read from the component
         * @param label field label shown beside the control
         * @param factory Swing component factory invoked on the desktop event thread
         * @param reader function reading and optionally validating the component's current value (must not return null)
         * @return a typed {@link CustomField} configurer and handle
         * @throws NullPointerException if {@code label}, {@code factory}, or {@code reader} is null
         */
        public <C extends JComponent, V> CustomField<V> custom(
            String label, Supplier<C> factory, Function<C, V> reader) {
            Objects.requireNonNull(label, "Field label must not be null.");
            Objects.requireNonNull(factory, "Component factory must not be null.");
            Objects.requireNonNull(reader, "Value reader must not be null.");
            var field = new CustomField<>(label, factory, reader);
            items.add(field);
            return field;
        }

        /**
         * Registers a cross-field validator executed on submission after all individual fields pass.
         *
         * @param validator consumer that throws {@link IllegalArgumentException} when cross-field state is invalid
         * @return {@code this} for chaining
         * @throws NullPointerException if {@code validator} is null
         */
        public Builder validate(Consumer<Values> validator) {
            Objects.requireNonNull(validator, "Cross-field validator must not be null.");
            validators.add(validator);
            return this;
        }

        /**
         * Builds the Swing {@link Form} on the desktop event thread, returning {@link Values} on submit.
         *
         * @return a {@link Form} yielding {@link Values}
         * @throws IllegalStateException if not invoked on the desktop event thread
         */
        public Form<Values> build() {
            return build(Function.identity());
        }

        /**
         * Builds the Swing {@link Form} on the desktop event thread and maps submitted {@link Values}
         * with {@code mapper}.
         *
         * @param <T> mapped result type
         * @param mapper mapping function invoked after field and cross-field validations succeed
         * @return a {@link Form} yielding the mapped result
         * @throws NullPointerException if {@code mapper} is null
         * @throws IllegalStateException if not invoked on the desktop event thread
         */
        public <T> Form<T> build(Function<Values, T> mapper) {
            Objects.requireNonNull(mapper, "Form mapper must not be null.");
            if (!EventQueue.isDispatchThread()) {
                throw new IllegalStateException("Build forms on the desktop event thread.");
            }
            return buildFromSnapshot(snapshotItems(), List.copyOf(validators), mapper);
        }

        /**
         * Opens the form and waits up to {@code timeout} for submission, returning {@link Values}.
         *
         * @param title window title (null is treated as empty)
         * @param timeout maximum duration to wait for submission
         * @return submitted {@link Values}, or empty if cancelled, closed, or timed out
         * @throws InterruptedException if the calling thread is interrupted while waiting
         * @throws NullPointerException if {@code timeout} is null
         * @throws IllegalArgumentException if {@code timeout} is not at least one millisecond
         * @throws IllegalStateException if invoked on the desktop event thread
         * @throws UnsupportedOperationException if running in a headless environment
         */
        public Optional<Values> prompt(String title, Duration timeout) throws InterruptedException {
            return prompt(title, timeout, Function.identity());
        }

        /**
         * Opens the form, waits up to {@code timeout} for submission, and transforms submitted
         * {@link Values} using {@code mapper}.
         *
         * @param <T> mapped result type
         * @param title window title (null is treated as empty)
         * @param timeout maximum duration to wait for submission
         * @param mapper mapping function invoked on the desktop event thread after validation succeeds
         * @return mapped answer, or empty if cancelled, closed, or timed out
         * @throws InterruptedException if the calling thread is interrupted while waiting
         * @throws NullPointerException if {@code timeout} or {@code mapper} is null
         * @throws IllegalArgumentException if {@code timeout} is not at least one millisecond
         * @throws IllegalStateException if invoked on the desktop event thread
         * @throws UnsupportedOperationException if running in a headless environment
         */
        public <T> Optional<T> prompt(String title, Duration timeout, Function<Values, T> mapper)
            throws InterruptedException {
            Objects.requireNonNull(timeout, "Form timeout must not be null.");
            Objects.requireNonNull(mapper, "Form mapper must not be null.");
            List<ItemSnapshot> itemSnapshots = snapshotItems();
            List<Consumer<Values>> validatorSnapshots = List.copyOf(validators);
            return DesktopForms.prompt(title, timeout,
                () -> buildFromSnapshot(itemSnapshots, validatorSnapshots, mapper));
        }

        private List<ItemSnapshot> snapshotItems() {
            var snapshots = new ArrayList<ItemSnapshot>(items.size());
            for (FormItem item : items) {
                snapshots.add(item.snapshot());
            }
            return List.copyOf(snapshots);
        }

        private static <T> Form<T> buildFromSnapshot(List<ItemSnapshot> itemSnapshots,
            List<Consumer<Values>> validatorSnapshots, Function<Values, T> mapper) {
            var panel = new JPanel(new GridBagLayout());
            var gbc = new GridBagConstraints();
            var builtFields = new ArrayList<BuiltField>();
            int row = 0;
            for (ItemSnapshot item : itemSnapshots) {
                BuiltField built = item.build(panel, gbc, row);
                if (built != null) builtFields.add(built);
                row += 2;
            }
            return new Form<>(panel, () -> {
                var collected = new LinkedHashMap<Field<?>, Object>();
                for (BuiltField built : builtFields) {
                    Object value = built.reader().get();
                    collected.put(built.field(), value);
                }
                var values = new Values(collected);
                for (Consumer<Values> validator : validatorSnapshots) {
                    validator.accept(values);
                }
                return Objects.requireNonNull(mapper.apply(values), "Form mapper returned null.");
            });
        }
    }
}
