package org.escoria.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class RoutineLoaderTest {
    @TempDir Path home;

    @Test void brokenSourceIsReportedWithoutHidingIndependentWorkingRoutine() throws Exception {
        Path routines = Files.createDirectories(home.resolve("routines"));
        Files.writeString(routines.resolve("Valid.java"), """
                import org.escoria.core.Operation;
                public class Valid extends Operation<String, String> {
                    public String execute(String value) { return value.toUpperCase(); }
                }
                """);
        Files.writeString(routines.resolve("Broken.java"), "public class Broken { syntax error }");

        var operations = RoutineLoader.load(home);
        assertTrue(operations.stream().anyMatch(op -> op.getClass().getName().equals("Valid")));
        assertTrue(Files.readString(home.resolve("routine-diagnostics.txt")).contains("ERROR"));
        assertTrue(Files.exists(routines.resolve("Broken.java")), "invalid source remains editable");
    }

    @Test void savedRoutinesCanCompileTogetherAndCompose() throws Exception {
        Path routines = Files.createDirectories(home.resolve("routines"));
        Files.writeString(routines.resolve("First.java"), """
                import org.escoria.core.Operation;
                public class First extends Operation<String, String> {
                    public String execute(String value) { return value + "!"; }
                }
                """);
        Files.writeString(routines.resolve("Second.java"), """
                import org.escoria.core.Operation;
                public class Second extends Operation<String, String> {
                    public String execute(String value) { return new First().execute(value); }
                }
                """);
        var operations = RoutineLoader.load(home);
        var second = operations.stream().filter(op -> op.getClass().getName().equals("Second")).findFirst().orElseThrow();
        @SuppressWarnings("unchecked") var callable = (Operation<String, String>) second;
        assertEquals("hello!", callable.execute("hello"));
        assertEquals("", Files.readString(home.resolve("routine-diagnostics.txt")));
    }
}
