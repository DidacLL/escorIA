package escoria.dashboard;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;

import javafx.scene.Node;
import javafx.scene.input.TransferMode;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import javafx.stage.Window;

/** File acquisition and text loading for the Dashboard's typed input forms. */
final class InputMediaSupport {
    private InputMediaSupport() {}

    static void attachDropTarget(Node target, Consumer<Path> onPath) {
        target.setOnDragOver(event -> {
            var files = event.getDragboard().getFiles();
            // Supply a path to the existing file. Never offer to move or delete the original.
            if (files.size() == 1) {
                event.acceptTransferModes(TransferMode.COPY);
                event.consume();
            }
        });
        target.setOnDragDropped(event -> {
            var files = event.getDragboard().getFiles();
            boolean accepted = files.size() == 1;
            if (accepted) onPath.accept(files.getFirst().toPath());
            event.setDropCompleted(accepted);
            event.consume();
        });
    }

    private static Window ownerWindow(Node node) {
        return node == null || node.getScene() == null ? null : node.getScene().getWindow();
    }

    static Path chooseOpenFile(Node owner, String title, FileChooser.ExtensionFilter... filters) {
        var chooser = new FileChooser();
        chooser.setTitle(title);
        chooser.getExtensionFilters().addAll(filters);
        File chosen = chooser.showOpenDialog(ownerWindow(owner));
        return chosen == null ? null : chosen.toPath();
    }

    static Path chooseDirectory(Node owner, String title) {
        var chooser = new DirectoryChooser();
        chooser.setTitle(title);
        File chosen = chooser.showDialog(ownerWindow(owner));
        return chosen == null ? null : chosen.toPath();
    }

    static String readUtf8Text(Path file) throws IOException {
        return Files.readString(file, StandardCharsets.UTF_8);
    }
}
