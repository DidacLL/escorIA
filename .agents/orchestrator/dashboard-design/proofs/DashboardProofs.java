package escoria;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import javax.tools.*;

import javafx.application.Platform;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.SortedList;
import javafx.scene.control.*;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.Scene;
import javafx.scene.layout.StackPane;
import javafx.event.Event;

/**
 * Targeted proofs for the dashboard integration (Plan #51):
 *  A  JavaFX TextArea fidelity for a Routine body (line endings, tabs, supplementary chars, selection offsets, paste)
 *  B  javac diagnostic positions -> offsets inside the saved body (CRLF, tabs, non-BMP)
 *  C  reload with a fresh class loader: in-flight call, swap, failed edit
 *  D  TableView sorting vs submitted collection order
 *  E  exact text handling outside the Routine editor: paste interception, control-picture display, escaped editing
 */
public class DashboardProofs {
    // ---- tiny callable API used by part C (shared parent loader) ----
    public interface Call { String call(String in) throws Exception; }
    public static volatile CountDownLatch gate = new CountDownLatch(1);
    public static volatile CountDownLatch entered = new CountDownLatch(1);

    static int failures = 0;
    static void check(boolean ok, String what) {
        System.out.println((ok ? "PASS " : "FAIL ") + what);
        if (!ok) failures++;
    }
    static String esc(String s) {
        StringBuilder b = new StringBuilder();
        s.codePoints().forEach(cp -> {
            if (cp == '\r') b.append("\\r"); else if (cp == '\n') b.append("\\n"); else if (cp == '\t') b.append("\\t");
            else if (cp < 0x20 || cp > 0x7e) b.append(String.format("\\u{%X}", cp)); else b.appendCodePoint(cp);
        });
        return b.toString();
    }

    static <T> T onFx(java.util.concurrent.Callable<T> c) throws Exception {
        CompletableFuture<T> f = new CompletableFuture<>();
        Platform.runLater(() -> { try { f.complete(c.call()); } catch (Throwable t) { f.completeExceptionally(t); } });
        return f.get(30, TimeUnit.SECONDS);
    }

    public static void main(String[] args) throws Exception {
        Path work = Files.createTempDirectory("escoria-dashboard-proof");
        System.out.println("work dir " + work + " ; java " + Runtime.version() + " ; javafx " + System.getProperty("javafx.runtime.version"));
        CountDownLatch up = new CountDownLatch(1);
        Platform.startup(up::countDown);
        Platform.setImplicitExit(false);
        up.await();
        partA();
        partB(work);
        partC(work);
        partD();
        partE();
        Platform.exit();
        System.out.println(failures == 0 ? "ALL CHECKS PASSED" : failures + " CHECK(S) FAILED");
        System.exit(failures == 0 ? 0 : 1);
    }

    // ------------------------------------------------------------------ A
    static void partA() throws Exception {
        System.out.println("\n=== A: TextArea fidelity ===");
        String[][] cases = {
            {"LF only", "int a = 1;\n\treturn \"x\";\n"},
            {"CRLF", "int a = 1;\r\n\treturn \"x\";\r\n"},
            {"lone CR", "int a = 1;\rreturn \"x\";\r"},
            {"mixed", "a\r\nb\nc\rd"},
            {"tabs + non-ASCII + emoji", "\tString s = \"\u00dcn\u00ef\ud83d\ude00 \u00e7\u00e0r\u00e0\";\n"},
            {"U+2028/U+0085", "a\u2028b\u0085c"},
            {"form feed / NUL / BEL", "a\fb\u0000c\u0007d"},
            {"trailing spaces + no final newline", "x  \n  y  "},
        };
        for (String[] c : cases) {
            String in = c[1];
            String viaSet = onFx(() -> { TextArea t = new TextArea(); t.setText(in); return t.getText(); });
            String viaInsert = onFx(() -> { TextArea t = new TextArea(); t.replaceText(0, 0, in); return t.getText(); });
            String viaPaste = onFx(() -> {
                ClipboardContent cc = new ClipboardContent(); cc.putString(in);
                Clipboard.getSystemClipboard().setContent(cc);
                TextArea t = new TextArea(); t.paste(); return t.getText();
            });
            System.out.printf("  %-34s setText %-5s replaceText %-5s paste %-5s%n", c[0],
                    in.equals(viaSet) ? "exact" : "DIFF", in.equals(viaInsert) ? "exact" : "DIFF", in.equals(viaPaste) ? "exact" : "DIFF");
            if (!in.equals(viaSet)) System.out.println("      in : " + esc(in) + "\n      set: " + esc(viaSet));
            if (!in.equals(viaInsert)) System.out.println("      ins: " + esc(viaInsert));
            if (!in.equals(viaPaste)) System.out.println("      pst: " + esc(viaPaste));
        }
        // Normal authored text (LF, tabs, Unicode incl. non-BMP) must be exact by every path.
        String authored = "\tString s = \"\u00dcn\u00ef\ud83d\ude00\";\n\treturn s;\n";
        String r = onFx(() -> { TextArea t = new TextArea(); t.setText(authored); return t.getText(); });
        check(authored.equals(r), "A1 LF/tab/Unicode/non-BMP body round-trips exactly through TextArea");

        // selectRange and caret positions are UTF-16 offsets, matching javac char positions
        String sel = "x\ud83d\ude00yz";
        String[] res = onFx(() -> {
            TextArea t = new TextArea(sel);
            t.selectRange(3, 4); // 'y' is char index 3 (emoji occupies 1..2)
            return new String[]{t.getSelectedText(), String.valueOf(t.getLength())};
        });
        check("y".equals(res[0]) && Integer.parseInt(res[1]) == sel.length(), "A2 selectRange/getLength use UTF-16 offsets (selected \"" + res[0] + "\", length " + res[1] + " = String.length)");

        // undo/redo exist
        String undone = onFx(() -> {
            TextArea t = new TextArea(); t.setText("one"); t.appendText("two"); t.undo(); return t.getText(); });
        System.out.println("  undo after appendText -> " + esc(undone));
    }

    // ------------------------------------------------------------------ B
    static final String HEADER =
            "package gen;\n"
          + "public final class Routine_42 implements escoria.DashboardProofs.Call {\n"
          + "    @Override public String call(String input) throws Exception {\n";
    static final String FOOTER = "\n    }\n}\n";

    record Diag(String kind, String msg, long pos, long start, long end, long line, long col) {}

    static List<Diag> compile(Path out, String body, Path cpDir) throws IOException {
        String src = HEADER + body + FOOTER;
        JavaCompiler jc = ToolProvider.getSystemJavaCompiler();
        DiagnosticCollector<JavaFileObject> dc = new DiagnosticCollector<>();
        try (StandardJavaFileManager fm = jc.getStandardFileManager(dc, null, StandardCharsets.UTF_8)) {
            JavaFileObject unit = new javax.tools.SimpleJavaFileObject(java.net.URI.create("string:///gen/Routine_42.java"), JavaFileObject.Kind.SOURCE) {
                @Override public CharSequence getCharContent(boolean b) { return src; }
            };
            Files.createDirectories(out);
            boolean ok = jc.getTask(null, fm, dc, List.of("-d", out.toString(), "-classpath", cpDir.toString(), "--release", "25"), null, List.of(unit)).call();
            List<Diag> ds = new ArrayList<>();
            for (Diagnostic<? extends JavaFileObject> d : dc.getDiagnostics())
                ds.add(new Diag(d.getKind().name(), d.getMessage(Locale.ROOT), d.getPosition(), d.getStartPosition(), d.getEndPosition(), d.getLineNumber(), d.getColumnNumber()));
            if (ok == ds.stream().anyMatch(d -> d.kind.equals("ERROR"))) throw new AssertionError("javac result and ERROR diagnostics disagree");
            return ds;
        }
    }

    static void partB(Path work) throws Exception {
        System.out.println("\n=== B: diagnostic position mapping ===");
        Path cp = Path.of(DashboardProofs.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        int bodyStart = HEADER.length();
        String[][] cases = {
            {"LF, ASCII", "\tint x = undefinedSymbol;\n\treturn \"\";", "undefinedSymbol"},
            {"CRLF + tabs + non-BMP before error", "\tString s = \"\u00dcn\u00ef\ud83d\ude00\";\r\n\tint x = \tundefinedSymbol;\r\n\treturn s;", "undefinedSymbol"},
            {"lone CR separators", "\tString s = \"a\";\r\tint y = unknown2;\r\treturn s;", "unknown2"},
            {"missing semicolon", "\tString s = \"a\"\n\treturn s;", null},
        };
        for (String[] c : cases) {
            String body = c[1];
            List<Diag> ds = compile(work.resolve("b-" + Math.abs(c[0].hashCode())), body, cp);
            Diag d = ds.stream().filter(x -> x.kind.equals("ERROR")).findFirst().orElse(null);
            if (d == null) { check(false, "B " + c[0] + ": expected a compile error"); continue; }
            long s = d.start - bodyStart, e = d.end - bodyStart, p = d.pos - bodyStart;
            boolean inBody = s >= 0 && e <= body.length();
            String marked = inBody ? body.substring((int) s, (int) e) : "<outside body>";
            // body line/col derived from offsets (what the dashboard can do against its own text)
            int line = 1, col = 1;
            for (int i = 0; i < p; i++) {
                char ch = body.charAt(i);
                if (ch == '\n' || (ch == '\r' && !(i + 1 < body.length() && body.charAt(i + 1) == '\n'))) { line++; col = 1; }
                else if (ch != '\r') col++;
            }
            long javacLineInBody = d.line - 3; // header has 3 lines
            System.out.printf("  %-36s msg='%s'%n      offsets start=%d end=%d pos=%d (unit) -> body %d..%d '%s'; derived line:col=%d:%d ; javac line(body-relative)=%d javac col=%d%n",
                    c[0], d.msg, d.start, d.end, d.pos, s, e, esc(marked), line, col, javacLineInBody, d.col);
            if (c[2] != null) check(inBody && c[2].equals(marked), "B " + c[0] + ": [start,end) maps to exact offending token in saved body");
            else check(inBody, "B " + c[0] + ": diagnostic position lies inside the body (pos " + p + ")");
            check(javacLineInBody == line, "B " + c[0] + ": javac line number minus header lines equals line derived from offsets");
        }
        // columns with tabs
        String body = "\t\t\tint x = undefinedSymbol;";
        Diag d = compile(work.resolve("b-tabs"), body, cp).stream().filter(x -> x.kind.equals("ERROR")).findFirst().get();
        int charCol = (int) (d.pos - bodyStart) + 1;
        System.out.println("  tab case: char column in body line = " + charCol + " ; javac getColumnNumber = " + d.col);
        check(d.col != charCol, "B5 javac getColumnNumber expands tabs (" + d.col + " != char column " + charCol + "): offsets, not javac columns, must drive editor navigation");
        // Unbalanced bodies: where do the errors land?
        String[][] wrap = {
            {"B7 unclosed brace", "\tif (input != null) {\n\t\treturn input;"},
            {"B8 extra closing brace", "\treturn input;\n\t}\n}"},
        };
        for (String[] w : wrap) {
            List<Diag> ds = compile(work.resolve("b-" + w[0].substring(0, 2)), w[1], cp);
            Diag x = ds.stream().filter(q -> q.kind.equals("ERROR")).findFirst().orElse(null);
            if (x == null) { check(false, w[0] + ": expected an error"); continue; }
            long s = x.pos - bodyStart;
            System.out.printf("  %s: '%s' pos-in-body=%d body length %d%n", w[0], x.msg.lines().findFirst().get(), s, w[1].length());
            check(s < 0 || s > w[1].length(), w[0] + ": error position falls outside the body range -> report as 'generated wrapper' origin, no body highlight");
        }
        // NOPOS handling for a header-level problem
        String badBody = "\treturn input;\n    }\n    void extra() {"; // closes execute early, leaves a dangling method: error beyond body end
        {
            List<Diag> ds = compile(work.resolve("b-wrap"), badBody, cp);

            for (Diag x : ds) {
                if (!x.kind.equals("ERROR")) continue;
                long s = x.pos - bodyStart;
                System.out.printf("  wrapper-escape case: '%s' pos-in-body=%d (body length %d)%n", x.msg, s, badBody.length());

            }
            check(ds.stream().noneMatch(x -> x.kind.equals("ERROR")), "B6 a body that closes execute() and declares another member compiles with no ERROR diagnostics: the generated wrapper is not enforced (owner-trust model); only genuinely unbalanced bodies produce wrapper-origin errors");
        }
    }

    // ------------------------------------------------------------------ C
    public static class Registry {
        final Map<String, AtomicReference<Call>> m = new ConcurrentHashMap<>();
        Call lookup(String id) { return m.get(id).get(); }
    }

    static Call load(Path classes, Path cpDir) throws Exception {
        URLClassLoader l = new URLClassLoader(new URL[]{classes.toUri().toURL()}, DashboardProofs.class.getClassLoader());
        Object o = l.loadClass("gen.Routine_42").getDeclaredConstructor().newInstance();
        return (Call) o;
    }

    static void partC(Path work) throws Exception {
        System.out.println("\n=== C: reload with fresh class loader ===");
        Path cp = Path.of(DashboardProofs.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        Registry reg = new Registry();
        long t0 = System.nanoTime();
        compile(work.resolve("c1"), "\tescoria.DashboardProofs.entered.countDown();\n\tescoria.DashboardProofs.gate.await();\n\treturn \"v1:\" + input;", cp);
        Call v1 = load(work.resolve("c1"), cp);
        long ms1 = (System.nanoTime() - t0) / 1_000_000;
        reg.m.put("routine-42", new AtomicReference<>(v1));

        ExecutorService ex = Executors.newCachedThreadPool();
        Future<String> inflight = ex.submit(() -> reg.lookup("routine-42").call("a"));
        entered.await();

        t0 = System.nanoTime();
        compile(work.resolve("c2"), "\treturn \"v2:\" + input;", cp);
        Call v2 = load(work.resolve("c2"), cp);
        reg.m.get("routine-42").set(v2);
        long ms2 = (System.nanoTime() - t0) / 1_000_000;
        String fresh = reg.lookup("routine-42").call("b");
        check(fresh.equals("v2:b"), "C1 call started after reload resolves the new definition (" + fresh + ") while the old call is still blocked");
        gate.countDown();
        String old = inflight.get(10, TimeUnit.SECONDS);
        check(old.equals("v1:a"), "C2 call already running during reload completes with the old definition (" + old + ")");
        check(v1.getClass() != v2.getClass() && v1.getClass().getName().equals(v2.getClass().getName()), "C3 same generated class name loaded by two loaders gives distinct classes");

        // failed edit: previous remains installed, caller sees diagnostics
        List<Diag> bad = compile(work.resolve("c3"), "\treturn undefinedThing;", cp);
        check(bad.stream().anyMatch(x -> x.kind.equals("ERROR")), "C4 invalid body yields an ERROR diagnostic and no class output");
        check(reg.lookup("routine-42").call("c").equals("v2:c"), "C5 failed edit leaves previously loaded definition callable (registry untouched until a load succeeds)");
        System.out.printf("  timings (single routine, includes javac warm-up on first): compile+load v1 %d ms, compile+load v2 %d ms%n", ms1, ms2);
        ex.shutdown();
    }

    // ------------------------------------------------------------------ D
    public record Row(String id, String text) {}
    static void partD() throws Exception {
        System.out.println("\n=== D: TableView sort vs submitted order ===");
        String[] r = onFx(() -> {
            ObservableList<Row> items = FXCollections.observableArrayList(new Row("c", "x"), new Row("a", "y"), new Row("b", "z"));
            TableView<Row> tv = new TableView<>(items);
            TableColumn<Row, String> col = new TableColumn<>("id");
            col.setCellValueFactory(cd -> new SimpleStringProperty(cd.getValue().id()));
            tv.getColumns().add(col);
            tv.getSortOrder().add(col);
            tv.sort();
            String direct = items.stream().map(Row::id).reduce("", String::concat);

            ObservableList<Row> items2 = FXCollections.observableArrayList(new Row("c", "x"), new Row("a", "y"), new Row("b", "z"));
            SortedList<Row> sorted = new SortedList<>(items2);
            TableView<Row> tv2 = new TableView<>(sorted);
            sorted.comparatorProperty().bind(tv2.comparatorProperty());
            TableColumn<Row, String> col2 = new TableColumn<>("id");
            col2.setCellValueFactory(cd -> new SimpleStringProperty(cd.getValue().id()));
            tv2.getColumns().add(col2);
            tv2.getSortOrder().add(col2);
            tv2.sort();
            return new String[]{direct, items2.stream().map(Row::id).reduce("", String::concat), sorted.stream().map(Row::id).reduce("", String::concat)};
        });
        System.out.println("  plain items after sort: " + r[0] + " ; with SortedList: backing=" + r[1] + " displayed=" + r[2]);
        check(!r[0].equals("cab"), "D1 default TableView sort reorders the backing list in place (" + r[0] + ")");
        check(r[1].equals("cab") && r[2].equals("abc"), "D2 SortedList wrapper keeps the submitted order (backing " + r[1] + ") while displaying sorted (" + r[2] + ")");
    }

    // ------------------------------------------------------------------ E
    static final class PasteProbe extends TextArea {
        volatile String intercepted;
        @Override public void paste() {
            Clipboard cb = Clipboard.getSystemClipboard();
            if (cb.hasString()) {
                String s = cb.getString();
                if (s.chars().anyMatch(c -> c == '\r' || (c < 0x20 && c != '\n' && c != '\t'))) { intercepted = s; return; }
            }
            super.paste();
        }
    }

    /** Offset-preserving display: every control character except TAB and LF becomes its Control Pictures symbol. */
    static String display(String exact) {
        StringBuilder b = new StringBuilder(exact.length());
        for (int i = 0; i < exact.length(); i++) {
            char c = exact.charAt(i);
            if (c == 0x7f) b.append('\u2421');
            else if (c < 0x20 && c != '\n' && c != '\t') b.append((char) (0x2400 + c));
            else b.append(c);
        }
        return b.toString();
    }

    /** Escaped editing form: backslash and control characters (not LF/TAB) as JSON-style escapes. Returns escaped text and offset map exact->escaped. */
    static String escape(String exact, int[] map) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < exact.length(); i++) {
            map[i] = b.length();
            char c = exact.charAt(i);
            if (c == '\\') b.append("\\\\");
            else if (c == '\r') b.append("\\r");
            else if (c == 0x7f || (c < 0x20 && c != '\n' && c != '\t')) b.append(String.format("\\u%04x", (int) c));
            else b.append(c);
        }
        map[exact.length()] = b.length();
        return b.toString();
    }
    static String unescape(String s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c != '\\') { b.append(c); continue; }
            char n = s.charAt(++i);
            switch (n) {
                case '\\' -> b.append('\\');
                case 'r' -> b.append('\r');
                case 'u' -> { b.append((char) Integer.parseInt(s.substring(i + 1, i + 5), 16)); i += 4; }
                default -> throw new IllegalArgumentException("bad escape \\" + n);
            }
        }
        return b.toString();
    }

    static void partE() throws Exception {
        System.out.println("\n=== E: exact text outside the Routine editor ===");
        // E1: Ctrl+V reaches an overridden paste(), so CR/control content can be diverted before TextArea drops it
        String crlf = "a\r\nb\u0000c";
        Object[] r1 = onFx(() -> {
            ClipboardContent cc = new ClipboardContent(); cc.putString(crlf);
            Clipboard.getSystemClipboard().setContent(cc);
            PasteProbe t = new PasteProbe();
            Scene sc = new Scene(new StackPane(t), 200, 100);
            javafx.stage.Stage st = new javafx.stage.Stage(); st.setScene(sc); st.show(); t.requestFocus();
            Event.fireEvent(t, new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.V, false, true, false, false));
            Object[] out = {t.intercepted, t.getText()};
            st.close();
            return out;
        });
        check(crlf.equals(r1[0]) && "".equals(r1[1]), "E1 Ctrl+V on a TextArea subclass reaches paste(); CRLF/NUL clipboard text was intercepted exactly and not inserted (text now \"" + esc((String) r1[1]) + "\")");
        // plain text still pastes normally through the same path
        String plain = onFx(() -> {
            ClipboardContent cc = new ClipboardContent(); cc.putString("plain\tline\nnext");
            Clipboard.getSystemClipboard().setContent(cc);
            PasteProbe t = new PasteProbe();
            Scene sc = new Scene(new StackPane(t), 200, 100);
            javafx.stage.Stage st = new javafx.stage.Stage(); st.setScene(sc); st.show(); t.requestFocus();
            Event.fireEvent(t, new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.V, false, true, false, false));
            String s = t.getText(); st.close(); return s;
        });
        check("plain\tline\nnext".equals(plain), "E2 plain LF/tab clipboard text still pastes unchanged through the same override");

        // E3: display substitution is one-to-one, so exact UTF-16 offsets apply unchanged to the displayed text
        String exact = "a\r\nb\rc\u0000d\u007f\uD83D\uDE00e";
        String disp = display(exact);
        String[] r3 = onFx(() -> {
            TextArea t = new TextArea(); t.setText(disp);
            int idx = exact.indexOf('e');
            t.selectRange(idx, idx + 1);
            return new String[]{t.getText(), t.getSelectedText()};
        });
        check(disp.length() == exact.length() && disp.equals(r3[0]), "E3 control-picture display is length-preserving and TextArea holds it exactly (" + esc(r3[0]) + ")");
        check("e".equals(r3[1]), "E4 selecting the exact UTF-16 range of a character after CR, NUL, DEL and a non-BMP pair selects that character in the display");

        // E5: escaped editing form is lossless through TextArea and round-trips to the exact string
        String[] cases = {exact, "a\r\nb", "back\\slash \\r literal", "\r", "\u0000\u0007\f", ""};
        boolean allOk = true;
        for (String c : cases) {
            int[] map = new int[c.length() + 1];
            String esc = escape(c, map);
            String viaTa = onFx(() -> { TextArea t = new TextArea(); t.setText(esc); return t.getText(); });
            allOk &= viaTa.equals(esc) && unescape(viaTa).equals(c);
        }
        check(allOk, "E5 escaped form survives TextArea unchanged and unescapes to the exact original for CRLF, lone CR, NUL/BEL/FF, backslashes and empty text");
        int[] m = new int[exact.length() + 1];
        String esc = escape(exact, m);
        int ei = exact.indexOf('e');
        check(esc.charAt(m[ei]) == 'e', "E6 exact-to-escaped offset map points at the same character (exact " + ei + " -> escaped " + m[ei] + "), so highlights can be mapped into the escaped view");

        // E7: viewer display for ordinary Windows text: CR of a CRLF pair is not shown; offsets are mapped by counting removed CRs
        String win = "line1\r\nline2: due 2026\r\nline3\rx\u0000y";
        StringBuilder vb = new StringBuilder(); int[] toDisp = new int[win.length() + 1]; int removed = 0;
        for (int i = 0; i < win.length(); i++) {
            char c = win.charAt(i);
            boolean crOfPair = c == '\r' && i + 1 < win.length() && win.charAt(i + 1) == '\n';
            toDisp[i] = i - removed;
            if (crOfPair) { removed++; continue; }
            if (c == 0x7f) vb.append('\u2421'); else if (c < 0x20 && c != '\n' && c != '\t') vb.append((char) (0x2400 + c)); else vb.append(c);
        }
        toDisp[win.length()] = win.length() - removed;
        String shown = vb.toString();
        int s0 = win.indexOf("2026"), e0 = s0 + 4;
        String[] r7 = onFx(() -> {
            TextArea t = new TextArea(); t.setText(shown);
            t.selectRange(toDisp[s0], toDisp[e0]);
            int x = win.indexOf('y'); String sel2; t.selectRange(toDisp[x], toDisp[x + 1]); sel2 = t.getSelectedText();
            t.selectRange(toDisp[s0], toDisp[e0]);
            return new String[]{t.getSelectedText(), sel2, t.getText()};
        });
        check("2026".equals(r7[0]) && "y".equals(r7[1]), "E7 CRLF text shown without the CR of each pair: exact spans mapped by removed-CR count select '2026' and 'y' correctly after two CRLFs, a lone CR and NUL (display " + esc(r7[2]) + ")");
    }
}