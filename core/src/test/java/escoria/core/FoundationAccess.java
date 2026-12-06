package escoria.core;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import escoria.callable.RuntimeBindings;
import escoria.core.semantic.E5Encoder;
import escoria.core.text.QwenLocalGenerator;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Collection;
import java.util.function.Consumer;

/** Package bridge allowing foundation tests under escoria.core.foundation to exercise package-private core APIs. */
public final class FoundationAccess {
    private FoundationAccess() {}

    public static Settings newSettings(Path directory) {
        return new Settings(directory);
    }

    public static ObjectNode getSettings(Settings settings, ObjectNode params) {
        return settings.get(params);
    }

    public static ObjectNode saveSettings(Settings settings, ObjectNode params) throws IOException {
        return settings.save(params);
    }

    public static JsonNode preferencesForListing(Settings settings) {
        return settings.preferencesForListing();
    }

    public static CoreRuntimeHandle newRuntime(Path applicationData, Consumer<ObjectNode> events) throws IOException {
        return new CoreRuntimeHandle(new CoreRuntime(applicationData, events));
    }

    public static Operations newOperations(
            RuntimeBindings bindings, Settings settings, E5Encoder e5, QwenLocalGenerator qwen) {
        var trace = new ExecutionTrace(null, node -> {});
        var interactions = new OwnerInteractions(trace);
        return new Operations(bindings, settings, interactions, e5, qwen);
    }

    public static Collection<Operations.Entry<?, ?>> entries(Operations operations) {
        return operations.entries();
    }

    public static final class CoreRuntimeHandle implements AutoCloseable {
        private final CoreRuntime runtime;

        private CoreRuntimeHandle(CoreRuntime runtime) {
            this.runtime = runtime;
        }

        public ObjectNode request(String method, ObjectNode params) throws IOException {
            return runtime.request(method, params);
        }

        public void invoke(ObjectNode params) throws IOException {
            runtime.prepare(params).run();
        }

        public RuntimeBindings bindings() {
            return runtime;
        }

        public E5Encoder e5Encoder() {
            return runtime.e5Encoder();
        }

        @Override
        public void close() throws IOException {
            runtime.close();
        }
    }
}
