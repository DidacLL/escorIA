package escoria.protocol;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

public class LocalProtocol {

    public static <T> T read(InputStream input, Class<T> type) throws IOException;
    public static void write(OutputStream output, Object message) throws IOException;
}
