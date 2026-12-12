# Ordinary Java feasibility probe — 12 December 2026

## Question

Can ordinary Java facilities demonstrate the basic mechanisms discussed in the product reconciliation without inventing an additional execution abstraction? This is a standalone feasibility exercise, not application code, a required test fixture or a technical specification. The regex is incidental.

## Primary technical sources

Java SE 25 documents [ToolProvider](https://docs.oracle.com/en/java/javase/25/docs/api/java.compiler/javax/tools/ToolProvider.html) and the [compiler module](https://docs.oracle.com/en/java/javase/25/docs/api/jdk.compiler/module-summary.html), [Class.getRecordComponents](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/lang/Class.html#getRecordComponents()) and [RecordComponent](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/lang/reflect/RecordComponent.html), [CompletableFuture](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/util/concurrent/CompletableFuture.html) and [Logger](https://docs.oracle.com/en/java/javase/25/docs/api/java.logging/java/util/logging/Logger.html). A compiler can be obtained when the compiler module is present. Record reflection supplies structural information and accessors; it does not supply domain semantics or a complete GUI mapping. Futures support separate waiting and completion. Logging supports ordinary records and handlers. These are documented facilities, not selected production mechanisms.

## Execution

Executed in a temporary directory on Linux x86_64 in the chat's local execution container, Debian OpenJDK Runtime Environment 21.0.12.1+1-1-deb13u1-Debian, javac 21.0.12.1. Java 25, JavaFX and the target Windows desktop were not available in that environment. No external dependencies.

Save the following as `OrdinaryJavaProbe.java` in an empty directory, then run `javac OrdinaryJavaProbe.java` and `java OrdinaryJavaProbe` three times. The probe writes and compiles `SavedRoutine.java` in that directory.

Executed source SHA-256: `28ecb46895f4a62e1640bec90d4e447d3402317b667d8fcf0e2a0a5df3cb78fe`.

```java
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.concurrent.*;
import java.util.logging.*;
import javax.tools.ToolProvider;

public class OrdinaryJavaProbe {
    public record Input(String text, String pattern) {}
    public static class Regex {
        public Boolean execute(Input input) {
            return input.text().matches(input.pattern());
        }
    }
    static void check(boolean condition) {
        if (!condition) throw new AssertionError();
    }
    public static void main(String[] args) throws Exception {
        // Compile an ordinary class that refers to an existing class by name.
        var source = Path.of("SavedRoutine.java");
        var compiler = ToolProvider.getSystemJavaCompiler();
        Files.writeString(source, "public class SavedRoutine { broken }");
        var diagnostics = new ByteArrayOutputStream();
        check(compiler.run(null, null, diagnostics, source.toString()) != 0);
        check(diagnostics.size() > 0);
        Files.writeString(source, """
            public class SavedRoutine {
                public Boolean execute(OrdinaryJavaProbe.Input input) {
                    return new OrdinaryJavaProbe.Regex().execute(input);
                }
            }
            """);
        check(compiler.run(null, null, null, source.toString()) == 0);
        try (var loader = new URLClassLoader(new URL[]{Path.of(".").toUri().toURL()})) {
            var type = loader.loadClass("SavedRoutine");
            var routine = type.getConstructor().newInstance();
            check(Boolean.TRUE.equals(type.getMethod("execute", Input.class)
                .invoke(routine, new Input("abc123", "[a-z]+[0-9]+"))));
        }
        System.out.println("saved source: invalid rejected; corrected compiled and called");
        var fields = Input.class.getRecordComponents();
        check(fields.length == 2 && fields[0].getName().equals("text")
            && fields[1].getType() == String.class);
        check(fields[0].getAccessor().invoke(new Input("abc", ".*")).equals("abc"));
        System.out.println("record: names, types and actual value available");

        // Ordinary waiting threads receive separate answers while another works.
        var a = new CompletableFuture<String>();
        var b = new CompletableFuture<String>();
        var entered = new CountDownLatch(2);
        try (var pool = Executors.newFixedThreadPool(3)) {
            var first = pool.submit(() -> { entered.countDown(); return a.get(); });
            var second = pool.submit(() -> { entered.countDown(); return b.get(); });
            check(entered.await(5, TimeUnit.SECONDS));
            check(pool.submit(() -> new Regex().execute(new Input("abc", "a.*")))
                .get(5, TimeUnit.SECONDS));
            check(!first.isDone() && !second.isDone());
            b.complete("second");
            check(second.get(5, TimeUnit.SECONDS).equals("second") && !first.isDone());
            a.complete("first");
            check(first.get(5, TimeUnit.SECONDS).equals("first"));
        }
        System.out.println("waiting: unrelated work completed; reverse-order replies correct");

        // Ordinary logging, with an explicit caller relation in the messages.
        var log = Logger.getLogger("probe");
        log.setUseParentHandlers(false);
        var bytes = new ByteArrayOutputStream();
        var handler = new StreamHandler(bytes, new SimpleFormatter());
        log.addHandler(handler);
        log.info("start call=1 input=abc");
        log.info("start call=2 parent=1 input=abc pattern=a.*");
        boolean result = new Regex().execute(new Input("abc", "a.*"));
        log.info("end call=2 output=" + result);
        log.info("end call=1 output=" + result);
        handler.flush();
        var recorded = bytes.toString();
        check(recorded.indexOf("start call=1") < recorded.indexOf("start call=2 parent=1"));
        check(recorded.contains("end call=2 output=true") && recorded.contains("end call=1 output=true"));
        handler.close();
        System.out.println("log: nested relation and actual results recorded");
    }
}
```

All three executions exited successfully and produced the same four output lines:

```text
saved source: invalid rejected; corrected compiled and called
record: names, types and actual value available
waiting: unrelated work completed; reverse-order replies correct
log: nested relation and actual results recorded
```

## Interpretation

An ordinary saved class can refer to an existing class by name. The invalid source was rejected with diagnostics; corrected source compiled and executed. The record provided component information and a value using standard reflection. Two separately waiting tasks received the right values in reverse completion order, and a third task completed before either answer was supplied. Ordinary logger messages recorded an explicit caller relationship and returned values.

The logging check is only a small sequential fixture; its substring checks are not a complete log reconstruction or validation. The thread fixture tests controlled in-process coordination, not transport, reattachment or concurrent logging. Reflection on one record does not verify general UI rendering or Java/JSON conversion. Compilation used a regular JDK, not a linked distributed runtime or the full Routine editor. No timings, resource budgets, general failure coverage or application acceptance follow. Actual product verification belongs to the new implementation.
