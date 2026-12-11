package escoria.core;

import escoria.callable.RuntimeBindings;
import escoria.callable.files.DiscoverFilesInput;
import escoria.callable.files.DiscoverFilesResult;
import escoria.callable.files.DocumentTextInput;
import escoria.callable.files.DocumentTextResult;
import escoria.callable.files.PageImage;
import escoria.callable.files.ReadTextInput;
import escoria.callable.files.RenderPdfPageInput;
import escoria.callable.files.TransferFileInput;
import escoria.callable.files.WriteBytesInput;
import escoria.callable.files.WriteTextInput;
import escoria.core.files.Documents;
import escoria.core.files.FileContents;
import escoria.core.files.FileDiscovery;

import java.nio.file.Path;

final class FileOperations {
    private FileOperations() {}

    static void register(Operations operations, RuntimeBindings bindings) {
        operations.register(bindings, "files.discover", "Discover files",
                "List observed files and directories below a local directory.",
                DiscoverFilesInput.class, DiscoverFilesResult.class, FileDiscovery::discover);
        operations.register(bindings, "files.read-text", "Read text file",
                "Read a local file using the specified character encoding.",
                ReadTextInput.class, String.class, FileContents::readText);
        operations.register(bindings, "files.read-bytes", "Read file bytes",
                "Read the bytes of a local file.",
                Path.class, byte[].class, FileContents::readBytes);
        operations.register(bindings, "files.write-text", "Write text file",
                "Encode text and write it to the supplied path.",
                WriteTextInput.class, Path.class, input -> FileContents.writeText(input, bindings::reportEffect));
        operations.register(bindings, "files.write-bytes", "Write file bytes",
                "Write the supplied bytes to a local path.",
                WriteBytesInput.class, Path.class, input -> FileContents.writeBytes(input, bindings::reportEffect));
        operations.register(bindings, "files.copy", "Copy file",
                "Copy a single regular file to the supplied destination.",
                TransferFileInput.class, Path.class, input -> FileContents.copy(input, bindings::reportEffect));
        operations.register(bindings, "files.move", "Move file",
                "Move or rename a single regular file.",
                TransferFileInput.class, Path.class, input -> FileContents.move(input, bindings::reportEffect));
        operations.register(bindings, "documents.text", "Read document text",
                "Extract plain text, PDF page text or DOCX text.",
                DocumentTextInput.class, DocumentTextResult.class, Documents::text);
        operations.register(bindings, "documents.render-pdf-page", "Render PDF page",
                "Render one PDF page to an image at the requested DPI.",
                RenderPdfPageInput.class, PageImage.class, Documents::renderPdfPage);
    }
}
