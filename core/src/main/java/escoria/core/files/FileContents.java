package escoria.core.files;

import escoria.callable.files.Collision;
import escoria.callable.files.ReadTextInput;
import escoria.callable.files.TransferFileInput;
import escoria.callable.files.WriteBytesInput;
import escoria.callable.files.WriteTextInput;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.file.CopyOption;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.function.Consumer;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;
import static java.nio.file.StandardOpenOption.CREATE;
import static java.nio.file.StandardOpenOption.CREATE_NEW;
import static java.nio.file.StandardOpenOption.TRUNCATE_EXISTING;
import static java.nio.file.StandardOpenOption.WRITE;

public final class FileContents {
    private FileContents() {}

    public static byte[] readBytes(Path path) throws IOException {
        return Files.readAllBytes(LocalFiles.requireRegularFile(path));
    }

    public static String readText(ReadTextInput input) throws IOException {
        var decoder = Charset.forName(input.charset()).newDecoder();
        byte[] bytes = readBytes(input.path());
        try {
            return decoder.decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException failure) {
            throw new IOException("Cannot decode " + input.path() + " as " + input.charset(), failure);
        }
    }

    public static Path writeText(WriteTextInput input, Consumer<String> effect) throws IOException {
        var encoder = Charset.forName(input.charset()).newEncoder();
        ByteBuffer encoded;
        try {
            encoded = encoder.encode(CharBuffer.wrap(input.text()));
        } catch (CharacterCodingException failure) {
            throw new IOException("Cannot encode text for " + input.path() + " as " + input.charset(), failure);
        }
        byte[] bytes = new byte[encoded.remaining()];
        encoded.get(bytes);
        return writeBytes(new WriteBytesInput(input.path(), bytes, input.collision()), effect);
    }

    public static Path writeBytes(WriteBytesInput input, Consumer<String> effect) throws IOException {
        Path path = input.path();
        boolean exists = checkDestination(path);
        if (input.collision() == Collision.FAIL_IF_EXISTS && exists) throw new FileAlreadyExistsException(path.toString());
        try {
            if (input.collision() == Collision.REPLACE) {
                Files.write(path, input.bytes(), NOFOLLOW_LINKS, CREATE, TRUNCATE_EXISTING, WRITE);
            } else {
                Files.write(path, input.bytes(), CREATE_NEW, WRITE);
            }
        } catch (FileAlreadyExistsException collision) {
            throw collision;
        } catch (IOException failure) {
            effect.accept("Write failed; destination may have changed: " + path);
            throw failure;
        }
        effect.accept("Wrote " + input.bytes().length + " bytes to " + path + " (" + input.collision() + ")");
        return path;
    }

    public static Path copy(TransferFileInput input, Consumer<String> effect) throws IOException {
        return transfer(input, effect, false);
    }

    public static Path move(TransferFileInput input, Consumer<String> effect) throws IOException {
        return transfer(input, effect, true);
    }

    private static Path transfer(TransferFileInput input, Consumer<String> effect, boolean move) throws IOException {
        Path source = LocalFiles.requireRegularFile(input.source());
        Path destination = input.destination();
        boolean destinationExists = checkDestination(destination);
        if (destinationExists && Files.isSameFile(source, destination)) {
            throw new IllegalArgumentException("Source and destination identify the same file: " + destination);
        }
        if (destinationExists && input.collision() == Collision.FAIL_IF_EXISTS) {
            throw new FileAlreadyExistsException(destination.toString());
        }
        CopyOption[] options = input.collision() == Collision.REPLACE
                ? new CopyOption[]{REPLACE_EXISTING} : new CopyOption[0];
        try {
            if (move) Files.move(source, destination, options);
            else Files.copy(source, destination, options);
        } catch (FileAlreadyExistsException collision) {
            throw collision;
        } catch (IOException failure) {
            if (move) effect.accept("Move failed; source or destination may have changed: " + source + " -> " + destination);
            else effect.accept("Copy failed; destination may have changed: " + destination);
            throw failure;
        }
        effect.accept((move ? "Moved " : "Copied ") + source + " to " + destination + " (" + input.collision() + ")");
        return destination;
    }

    private static boolean checkDestination(Path destination) throws IOException {
        Path parent = LocalFiles.requireAbsolute(destination).getParent();
        if (parent == null) throw new IllegalArgumentException("Expected a file destination with a parent: " + destination);
        if (!Files.readAttributes(parent, BasicFileAttributes.class).isDirectory()) {
            throw new IllegalArgumentException("File destination parent is not a directory: " + parent);
        }
        try {
            LocalFiles.requireRegularFile(destination);
            return true;
        } catch (NoSuchFileException absent) {
            return false;
        }
    }
}
