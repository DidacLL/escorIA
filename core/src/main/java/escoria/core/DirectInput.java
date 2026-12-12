package escoria.core;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.BeanDescription;
import com.fasterxml.jackson.databind.DeserializationConfig;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.cfg.CoercionAction;
import com.fasterxml.jackson.databind.cfg.CoercionInputShape;
import com.fasterxml.jackson.databind.deser.BeanDeserializerModifier;
import com.fasterxml.jackson.databind.deser.std.StdDeserializer;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.type.LogicalType;
import com.fasterxml.jackson.datatype.jdk8.Jdk8Module;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import escoria.callable.computer.ProgramRequest;
import escoria.callable.computer.SystemRequest;
import escoria.callable.recognition.OcrInput;
import escoria.callable.recognition.OcrLayout;
import escoria.core.computer.ImageFiles;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.regex.Pattern;

final class DirectInput {
    private static final Pattern DECIMAL = Pattern.compile("[+-]?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)");
    private static final ObjectMapper JSON = mapper();

    private DirectInput() {}

    static Object acquire(Class<?> inputType, ObjectNode arguments) throws IOException {
        if (arguments.size() != 1 || !arguments.hasNonNull("input")) {
            throw new IllegalArgumentException("Expected arguments with one non-null 'input' field");
        }

        JsonNode input = arguments.get("input");
        if (input instanceof ObjectNode object) {
            if (inputType == OcrInput.class) {
                var request = convert(object, OcrFileInput.class);
                return new OcrInput(ImageFiles.read(request.imagePath()), request.languageTags(), request.layout());
            }
            if (inputType == ProgramRequest.class) {
                var withDefaults = object.deepCopy();
                if (!withDefaults.has("arguments")) withDefaults.putArray("arguments");
                if (!withDefaults.has("workingDirectory")) withDefaults.putNull("workingDirectory");
                if (!withDefaults.has("stdin")) withDefaults.putNull("stdin");
                if (!withDefaults.has("charset")) withDefaults.put("charset", "UTF-8");
                if (!withDefaults.has("timeoutMillis")) withDefaults.put("timeoutMillis", 60_000);
                input = withDefaults;
            }
            if (inputType == SystemRequest.class) {
                var withDefaults = object.deepCopy();
                if (!withDefaults.has("volumes")) withDefaults.putArray("volumes");
                if (!withDefaults.has("includeScreens")) withDefaults.put("includeScreens", false);
                input = withDefaults;
            }
        }
        return convert(input, inputType);
    }

    private record OcrFileInput(Path imagePath, List<String> languageTags, OcrLayout layout) {
        private OcrFileInput {
            Objects.requireNonNull(imagePath, "imagePath");
            languageTags = List.copyOf(languageTags);
            Objects.requireNonNull(layout, "layout");
        }
    }

    private static <T> T convert(JsonNode json, Class<T> type) {
        try {
            return JSON.treeToValue(json, type);
        } catch (JsonProcessingException e) {
            // Jackson's message includes the path to the failing field in a nested input.
            throw new IllegalArgumentException("Invalid input for " + type.getSimpleName() + ": "
                    + e.getMessage(), e);
        }
    }

    private static ObjectMapper mapper() {
        var wireTypes = new SimpleModule()
                .addDeserializer(Path.class, fromString(Path.class, DirectInput::absolutePath))
                .addDeserializer(URI.class, fromString(URI.class, DirectInput::absoluteUri))
                .addDeserializer(byte[].class, fromString(byte[].class, Base64.getDecoder()::decode))
                .addDeserializer(BigDecimal.class, fromString(BigDecimal.class, DirectInput::decimal))
                .addDeserializer(Instant.class, fromString(Instant.class, Instant::parse))
                .addDeserializer(Duration.class, fromString(Duration.class, Duration::parse))
                .setDeserializerModifier(new BeanDeserializerModifier() {
                    @Override
                    public JsonDeserializer<?> modifyEnumDeserializer(DeserializationConfig config,
                            JavaType type, BeanDescription description, JsonDeserializer<?> original) {
                        var enumeration = type.getRawClass();
                        return fromString(enumeration, name -> enumConstant(enumeration, name));
                    }
                });
        return JsonMapper.builder()
                .addModule(new Jdk8Module())
                .addModule(new JavaTimeModule())
                .addModule(wireTypes)
                .enable(DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES,
                        DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
                .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
                .withCoercionConfig(LogicalType.Textual, rule -> rule
                        .setCoercion(CoercionInputShape.Integer, CoercionAction.Fail)
                        .setCoercion(CoercionInputShape.Float, CoercionAction.Fail)
                        .setCoercion(CoercionInputShape.Boolean, CoercionAction.Fail))
                .withCoercionConfig(LogicalType.Integer, rule -> rule
                        .setCoercion(CoercionInputShape.String, CoercionAction.Fail)
                        .setCoercion(CoercionInputShape.EmptyString, CoercionAction.Fail))
                .withCoercionConfig(LogicalType.Float, rule -> rule
                        .setCoercion(CoercionInputShape.String, CoercionAction.Fail)
                        .setCoercion(CoercionInputShape.EmptyString, CoercionAction.Fail))
                .withCoercionConfig(LogicalType.Boolean, rule -> rule
                        .setCoercion(CoercionInputShape.Integer, CoercionAction.Fail)
                        .setCoercion(CoercionInputShape.String, CoercionAction.Fail)
                        .setCoercion(CoercionInputShape.EmptyString, CoercionAction.Fail))
                .build();
    }

    private static Path absolutePath(String value) {
        Path path = Path.of(value);
        if (!path.isAbsolute()) throw new IllegalArgumentException("Expected an absolute path");
        return path;
    }

    private static URI absoluteUri(String value) {
        URI uri = URI.create(value);
        if (!uri.isAbsolute()) throw new IllegalArgumentException("Expected an absolute URI");
        return uri;
    }

    private static BigDecimal decimal(String value) {
        if (!DECIMAL.matcher(value).matches()) {
            throw new IllegalArgumentException("Expected a plain decimal string");
        }
        return new BigDecimal(value);
    }

    private static Object enumConstant(Class<?> type, String name) {
        for (Object value : type.getEnumConstants()) {
            if (((Enum<?>) value).name().equals(name)) return value;
        }
        throw new IllegalArgumentException("Unknown " + type.getSimpleName() + " value: " + name);
    }

    private static <T> StdDeserializer<T> fromString(Class<?> type, Function<String, T> convert) {
        return new StdDeserializer<T>(type) {
            @Override
            public T deserialize(JsonParser parser, DeserializationContext context) throws IOException {
                if (!parser.hasToken(JsonToken.VALUE_STRING)) {
                    return context.reportInputMismatch(type, "Expected a JSON string for %s", type.getSimpleName());
                }
                String value = parser.getText();
                try {
                    return convert.apply(value);
                } catch (RuntimeException e) {
                    return context.reportInputMismatch(type, "%s", e.getMessage());
                }
            }
        };
    }
}
