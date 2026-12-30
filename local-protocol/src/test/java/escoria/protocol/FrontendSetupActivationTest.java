package escoria.protocol;

import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class FrontendSetupActivationTest {
    @TempDir Path temp;

    @Test
    void selectedOperationSurvivesActivationOfAnExistingDashboard() throws Exception {
        var received = new AtomicReference<FrontendActivation.Request>();
        var selection = new FrontendActivation.Request(FrontendActivation.Command.SHOW_OPERATION, "owner.Revisió$Draft");
        try (var owner = FrontendActivation.open(temp, selection, request -> {
            received.set(request);
            return CompletableFuture.completedFuture(true);
        }, () -> fail())) {
            assertNotNull(owner);
            assertNull(FrontendActivation.open(temp, selection, ignored -> fail(), () -> fail()));
            assertEquals(selection, received.get());
        }
    }

    @Test
    void explicitSetupActivatesResidentFrontendWithItsOwnCommand() throws Exception {
        var received = new AtomicReference<FrontendActivation.Command>();
        try (var owner = FrontendActivation.open(temp, FrontendActivation.Command.OPEN, command -> {
            received.set(command);
            return CompletableFuture.completedFuture(true);
        }, () -> fail("Setup must not exit the frontend"))) {
            assertNotNull(owner);
            assertNull(FrontendActivation.open(temp, FrontendActivation.Command.SETUP,
                command -> { throw new AssertionError("Existing endpoint owns activation"); }, () -> fail()));
            assertEquals(FrontendActivation.Command.SETUP, received.get());
            assertNull(FrontendActivation.open(temp, false,
                command -> { throw new AssertionError("Existing endpoint owns activation"); }, () -> fail()));
            assertEquals(FrontendActivation.Command.OPEN, received.get());
        }
    }
}
