package escoria.core;

import java.io.IOException;
import java.lang.classfile.Attributes;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

import javax.lang.model.SourceVersion;

/** Protects loaded Routine classes and removes owned executable files under the compiler lock. */
final class RoutineClassFiles {

    private final Path directory;
    private final ClassFile classFiles = ClassFile.of();
    private final Set<Class<?>> retained = new HashSet<>();

    RoutineClassFiles(Path directory) {
        this.directory = directory;
    }

    void retainLoadedNest(Class<?> active) throws IOException {
        if (active == null || retained.contains(active)) return;

        String name = active.getName().replace('.', '/');
        var host = readHost(classPath(name), name);
        if (host.isEmpty()) return;
        var members = host.get().findAttribute(Attributes.nestMembers());
        if (members.isPresent()) {
            for (var member : members.get().nestMembers()) {
                String binaryName = member.asInternalName().replace('/', '.');
                try {
                    Class.forName(binaryName, false, active.getClassLoader());
                } catch (ClassNotFoundException | LinkageError failure) {
                    throw new IOException("Cannot keep " + binaryName + " available until Core restarts.", failure);
                }
            }
        }
        retained.add(active);
    }

    void delete(String className, Class<?> active) throws IOException {
        // Invalid names may be saved as drafts and have no corresponding class file.
        if (!SourceVersion.isName(className)) return;

        String name = className.replace('.', '/');
        Path host = classPath(name);
        retainLoadedNest(active);

        // Delete superseded helpers too, without loading classes absent from the active host's nest.
        String fileName = host.getFileName().toString();
        String nestedPrefix = fileName.substring(0, fileName.length() - ".class".length()) + "$";
        var owned = new ArrayList<Path>();
        try (var files = Files.newDirectoryStream(host.getParent())) {
            for (Path file : files) {
                String candidate = file.getFileName().toString();
                if (candidate.startsWith(nestedPrefix) && candidate.endsWith(".class")
                    && classFiles.parse(file).findAttribute(Attributes.nestHost())
                        .map(attribute -> attribute.nestHost().asInternalName().equals(name))
                        .orElse(false)) {
                    owned.add(file);
                }
            }
        } catch (NoSuchFileException absent) {
            return;
        }

        boolean ownsHost = readHost(host, name).isPresent();
        for (Path file : owned) Files.deleteIfExists(file);
        if (ownsHost) Files.deleteIfExists(host);
    }

    private Path classPath(String internalName) {
        return directory.resolve(internalName + ".class");
    }

    private Optional<ClassModel> readHost(Path path, String name) throws IOException {
        try {
            var model = classFiles.parse(path);
            return model.thisClass().asInternalName().equals(name) ? Optional.of(model) : Optional.empty();
        } catch (NoSuchFileException absent) {
            return Optional.empty();
        }
    }
}
