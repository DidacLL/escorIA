import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import javax.tools.ToolProvider;

/** Run on a full JDK 25. Arguments are a fresh working directory for generated files. */
public class GlossaryProbe {
    public record Entry(String key, String term, String definition) {}
    public interface Ask {
        Entry select(List<Entry> options) throws Exception;
    }
    public interface Lookup {
        Optional<Entry> find(String term, List<Entry> entries, Ask ask) throws Exception;
    }
    public interface Explain {
        String explain(String term, List<Entry> entries, Ask ask, Lookup lookup) throws Exception;
    }
    record Question(List<Entry> options, CompletableFuture<Entry> reply) {}

    static void compile(Path directory, String name, String signature, String body) throws Exception {
        Path saved = directory.resolve(name + ".body");
        Files.writeString(saved, body);
        String reopened = Files.readString(saved);
        Path source = directory.resolve(name + ".java");
        Files.writeString(source, signature + " {\n" + reopened + "\n}\n}\n");
        var compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) throw new IllegalStateException("Compiler unavailable");
        int status = compiler.run(null, null, null, "-proc:none", "-classpath",
                System.getProperty("java.class.path"), "-d", directory.toString(), source.toString());
        check(status == 0, "Compilation failed for " + name);
    }

    static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    public static void main(String[] args) throws Exception {
        Path directory = Files.createDirectory(Path.of(args[0]));
        compile(directory, "LookupRoutine", """
                public class LookupRoutine implements GlossaryProbe.Lookup {
                    public java.util.Optional<GlossaryProbe.Entry> find(String term,
                            java.util.List<GlossaryProbe.Entry> entries, GlossaryProbe.Ask ask)
                            throws Exception""", """
                var matches = entries.stream().filter(e -> e.term().equalsIgnoreCase(term)).toList();
                if (matches.size() > 1) return java.util.Optional.of(ask.select(matches));
                return matches.stream().findFirst();""");
        compile(directory, "ExplainRoutine", """
                public class ExplainRoutine implements GlossaryProbe.Explain {
                    public String explain(String term, java.util.List<GlossaryProbe.Entry> entries,
                            GlossaryProbe.Ask ask, GlossaryProbe.Lookup lookup) throws Exception""", """
                var selected = lookup.find(term, entries, ask);
                return selected.map(GlossaryProbe.Entry::definition).orElse("No saved definition");""");

        var entries = List.of(new Entry("net/as", "AS", "Autonomous system"),
                new Entry("chem/as", "As", "Arsenic"), new Entry("net/ip", "IP", "Internet Protocol"));
        BlockingQueue<Question> questions = new LinkedBlockingQueue<>();
        Ask ask = options -> {
            var reply = new CompletableFuture<Entry>();
            questions.add(new Question(options, reply));
            return reply.get(10, TimeUnit.SECONDS);
        };
        try (var loader = new URLClassLoader(new URL[] {directory.toUri().toURL()},
                     GlossaryProbe.class.getClassLoader());
             var workers = Executors.newVirtualThreadPerTaskExecutor()) {
            Lookup lookup = loader.loadClass("LookupRoutine").asSubclass(Lookup.class)
                    .getConstructor().newInstance();
            Explain explain = loader.loadClass("ExplainRoutine").asSubclass(Explain.class)
                    .getConstructor().newInstance();
            var nested = workers.submit(() -> explain.explain("as", entries, ask, lookup));
            var question = questions.poll(10, TimeUnit.SECONDS);
            check(question != null && question.options().size() == 2, "Missing ambiguous choice");
            var other = workers.submit(() -> lookup.find("ip", entries, ask));
            check(other.get(5, TimeUnit.SECONDS).orElseThrow() == entries.get(2), "Direct lookup failed");
            check(!nested.isDone(), "Nested lookup should still be waiting");
            Entry selected = question.options().stream().filter(e -> e.key().equals("chem/as"))
                    .findFirst().orElseThrow();
            check(question.reply().complete(selected), "First reply lost");
            check(!question.reply().complete(entries.get(0)), "Duplicate reply accepted");
            check(nested.get(5, TimeUnit.SECONDS).equals("Arsenic"), "Nested result lost identity");
            check(explain.explain("unknown", entries, ask, lookup).equals("No saved definition"),
                    "Missing value did not propagate");
            System.out.println("PASS: compiled saved bodies, direct and nested calls, independent work,"
                    + " selected identity, duplicate reply, absent result");
        }
    }
}
