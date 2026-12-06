package escoria.dashboard;

import escoria.callable.OperationCall;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Modifier;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.jar.JarFile;

/** Browse the declarations in the bundled callable API, including unavailable families. */
final class CallableReference {
    private static final String API_PATH = "escoria/callable/";
    private static final List<String> JAVA_TYPES = List.of(
            "Boolean", "Integer", "Long", "Double", "String", "Void",
            "byte[]", "java.math.BigDecimal", "java.net.URI", "java.nio.file.Path",
            "java.awt.image.BufferedImage");

    private CallableReference() {}

    static List<String> types() {
        var names = new ArrayList<>(JAVA_TYPES);
        var location = OperationCall.class.getProtectionDomain().getCodeSource();
        if (location == null) return List.copyOf(names);
        try {
            Path root = Path.of(location.getLocation().toURI());
            if (Files.isDirectory(root)) {
                try (var files = Files.walk(root.resolve(API_PATH))) {
                    files.filter(Files::isRegularFile)
                            .map(file -> root.relativize(file).toString().replace('\\', '/'))
                            .forEach(path -> addDeclaration(names, path));
                }
            } else {
                try (var jar = new JarFile(root.toFile())) {
                    jar.stream().forEach(entry -> addDeclaration(names, entry.getName()));
                }
            }
        } catch (IOException failure) {
            throw new UncheckedIOException("Cannot read the bundled callable API reference", failure);
        } catch (URISyntaxException failure) {
            throw new IllegalStateException("Cannot locate the bundled callable API", failure);
        }
        names.sort(Comparator.comparing(ConfigurationView::shortType, String.CASE_INSENSITIVE_ORDER));
        return List.copyOf(names);
    }

    private static void addDeclaration(List<String> names, String resource) {
        if (!resource.startsWith(API_PATH) || !resource.endsWith(".class") || resource.contains("$")) return;
        String name = resource.substring(0, resource.length() - 6).replace('/', '.');
        Class<?> type = load(name);
        if (type != null && Modifier.isPublic(type.getModifiers())) names.add(name);
    }

    static String describe(String name) {
        Class<?> type = load(name);
        if (type == null) return name;
        if (type.isRecord()) {
            return name + "(\n" + String.join(",\n", Arrays.stream(type.getRecordComponents())
                    .map(component -> "  " + component.getGenericType().getTypeName() + " " + component.getName())
                    .toList()) + "\n)";
        }
        if (type.isEnum()) {
            return name + "\n" + String.join(", ", Arrays.stream(type.getFields())
                    .filter(field -> field.isEnumConstant()).map(field -> field.getName()).toList());
        }
        if (OperationCall.class.isAssignableFrom(type) && type.isInterface()) {
            return name + "\n" + String.join("\n", Arrays.stream(type.getGenericInterfaces())
                    .map(contract -> contract.getTypeName()).toList());
        }
        return name;
    }

    private static Class<?> load(String name) {
        try {
            return Class.forName(name, false, OperationCall.class.getClassLoader());
        } catch (ClassNotFoundException ignored) {
            return null;
        }
    }
}
