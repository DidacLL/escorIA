package escoria.dashboard;

import escoria.protocol.FrontendActivation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class FrontendActivationTest {
    @TempDir Path temp;

    @Test
    void activatesExistingFrontendAndAwaitsAcceptedExit() throws Exception {
        Path directory = temp.resolve("frontend");
        var current = new AtomicReference<FrontendActivation>();
        var shown = new AtomicInteger();
        var allowExit = new AtomicBoolean();
        current.set(FrontendActivation.open(directory, false, exit -> {
            if (!exit) shown.incrementAndGet();
            return CompletableFuture.completedFuture(!exit || allowExit.get());
        }, () -> {
            try {
                current.getAndSet(null).close();
            } catch (Exception failure) {
                throw new IllegalStateException(failure);
            }
        }));
        try {
            assertNull(FrontendActivation.open(directory, false, ignored -> fail(), () -> fail()));
            assertEquals(1, shown.get());

            assertThrows(FrontendActivation.ActivationDeclined.class,
                () -> FrontendActivation.open(directory, true, ignored -> fail(), () -> fail()));
            assertNotNull(current.get());

            allowExit.set(true);
            assertNull(FrontendActivation.open(directory, true, ignored -> fail(), () -> fail()));
            assertNull(current.get());

            try (var next = FrontendActivation.open(directory, false,
                    ignored -> CompletableFuture.completedFuture(true), () -> {})) {
                assertNotNull(next);
            }
        } finally {
            var remaining = current.getAndSet(null);
            if (remaining != null) remaining.close();
        }
    }
}
