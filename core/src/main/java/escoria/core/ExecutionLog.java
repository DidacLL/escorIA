package escoria.core;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.ser.std.StdSerializer;
import com.fasterxml.jackson.datatype.jdk8.Jdk8Module;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;
import java.util.List;
import java.util.UUID;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static java.nio.file.StandardOpenOption.APPEND;
import static java.nio.file.StandardOpenOption.CREATE;

final class ExecutionLog {
    private static final String LOG_SUFFIX = ".jsonl";
    private final Path directory;
    private final Path images;
    private final JsonMapper json;
    private final Logger sink = Logger.getAnonymousLogger();

    ExecutionLog(Path applicationData) {
        directory = applicationData.resolve("logs");
        images = directory.resolve("images");
        var presentation = new SimpleModule()
                .addSerializer(Path.class, new StdSerializer<Path>(Path.class) {
                    @Override
                    public void serialize(Path path, JsonGenerator output, SerializerProvider provider)
                            throws IOException {
                        output.writeString(path.toString());
                    }
                })
                .addSerializer(BigDecimal.class, new StdSerializer<BigDecimal>(BigDecimal.class) {
                    @Override
                    public void serialize(BigDecimal decimal, JsonGenerator output, SerializerProvider provider)
                            throws IOException {
                        output.writeString(decimal.toPlainString());
                    }
                })
                .addSerializer(BufferedImage.class, new StdSerializer<BufferedImage>(BufferedImage.class) {
                    @Override
                    public void serialize(BufferedImage image, JsonGenerator output, SerializerProvider provider)
                            throws IOException {
                        Files.createDirectories(images);
                        var file = images.resolve(UUID.randomUUID() + ".png");
                        if (!ImageIO.write(image, "png", file.toFile())) throw new IOException("No PNG writer");
                        output.writeStartObject();
                        output.writeStringField("imagePath", file.toString());
                        output.writeNumberField("width", image.getWidth());
                        output.writeNumberField("height", image.getHeight());
                        output.writeEndObject();
                    }
                });
        var jsonFactory = JsonFactory.builder()
                .streamReadConstraints(StreamReadConstraints.builder().maxStringLength(Integer.MAX_VALUE).build())
                .build();
        json = JsonMapper.builder(jsonFactory)
                .addModule(new Jdk8Module())
                .addModule(new JavaTimeModule())
                .addModule(presentation)
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS, SerializationFeature.WRITE_DURATIONS_AS_TIMESTAMPS)
                .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                .build();

        sink.setUseParentHandlers(false);
        sink.setLevel(Level.ALL);
        sink.addHandler(new Handler() {
            @Override
            public void publish(LogRecord record) {
                try {
                    Files.createDirectories(directory);
                    Files.writeString(file(((Line) record).executionId), record.getMessage() + "\n", CREATE, APPEND);
                } catch (IOException failure) {
                    throw new UncheckedIOException(failure);
                }
            }

            @Override public void flush() {}
            @Override public void close() {}
        });
    }

    private static final class Line extends LogRecord {
        private final String executionId;

        Line(String executionId, ObjectNode entry) {
            super(Level.INFO, entry.toString());
            this.executionId = executionId;
        }
    }

    JsonNode present(Object value) {
        return json.valueToTree(value);
    }

    void append(String executionId, ObjectNode entry) {
        sink.log(new Line(executionId, entry));
    }

    void scan(String executionId, Consumer<ObjectNode> accept) throws IOException {
        var file = file(executionId);
        if (!Files.exists(file)) return;

        // A crash can split a UTF-8 character in the last line. Preserve the earlier complete lines.
        try (var reader = new BufferedReader(new InputStreamReader(Files.newInputStream(file), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                try {
                    if (json.readTree(line) instanceof ObjectNode record) accept.accept(record);
                } catch (IOException failure) {
                    // A reader can encounter the last line while it is being written or after a crash.
                    if (reader.ready()) System.err.println("Cannot read an escorIA record in " + file + ": " + failure);
                }
            }
        }
    }
    List<String> recordedIds() throws IOException {
        if (!Files.exists(directory)) return List.of();
        try (var files = Files.list(directory)) {
            return files.map(path -> path.getFileName().toString()).filter(name -> name.endsWith(LOG_SUFFIX))
                    .map(name -> name.substring(0, name.length() - LOG_SUFFIX.length()))
                    .filter(ExecutionLog::isId).toList();
        }
    }

    static boolean isId(String id) {
        try {
            return UUID.fromString(id).toString().equals(id);
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }

    private Path file(String executionId) {
        return directory.resolve(executionId + LOG_SUFFIX);
    }
}
