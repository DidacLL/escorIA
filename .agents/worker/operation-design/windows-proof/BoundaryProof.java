import java.nio.file.*;
import java.nio.file.attribute.*;
import com.sun.jna.*;
import com.sun.jna.win32.StdCallLibrary;

class BoundaryProof {
    interface Kernel extends StdCallLibrary {
        Kernel API=Native.load("kernel32",Kernel.class);
        int GetFileAttributesW(WString path);
    }
    static boolean reparse(Path path) throws java.io.IOException {
        int flags=Kernel.API.GetFileAttributesW(new WString(path.toAbsolutePath().toString()));
        if(flags==-1) throw new java.io.IOException("GetFileAttributesW: "+Native.getLastError());
        return (flags&0x400)!=0;
    }
    public static void main(String[] args) throws Exception {
        Path root=Path.of("junction-walk");
        if(reparse(root)||!reparse(root.resolve("link"))) throw new AssertionError();
        Files.walkFileTree(root,new SimpleFileVisitor<Path>(){
            public FileVisitResult preVisitDirectory(Path dir,BasicFileAttributes attributes) throws java.io.IOException {
                System.out.println("visit dir="+dir+" reparse="+reparse(dir));
                return reparse(dir)?FileVisitResult.SKIP_SUBTREE:FileVisitResult.CONTINUE;
            }
            public FileVisitResult visitFile(Path file,BasicFileAttributes attributes) {
                throw new AssertionError("unexpected traversal into junction "+file);
            }
        });
        System.out.println("reparse fixture passed");
    }
}