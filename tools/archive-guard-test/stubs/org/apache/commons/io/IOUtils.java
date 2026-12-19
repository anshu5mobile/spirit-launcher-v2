package org.apache.commons.io;
import java.io.*;
/** Test stub: only the method ZipUtils uses (the real library is Apache Commons IO). */
public class IOUtils {
    public static long copy(InputStream in, OutputStream out) throws IOException {
        byte[] b = new byte[8192]; long n = 0; int r;
        while((r = in.read(b)) != -1) { out.write(b, 0, r); n += r; }
        return n;
    }
}
