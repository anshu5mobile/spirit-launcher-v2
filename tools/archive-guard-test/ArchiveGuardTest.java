import git.artdeell.mojo.utils.ZipUtils;
import java.io.*;
import java.nio.file.*;
import java.util.zip.*;

/** Runs the real ZipUtils against malicious archives. Exit code 1 when any case fails. */
public class ArchiveGuardTest {
    static int failed = 0;

    static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS  " : "FAIL  ") + name);
        if(!ok) failed++;
    }

    static byte[] zip(String... namesAndData) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        try(ZipOutputStream z = new ZipOutputStream(bo)) {
            for(int i = 0; i < namesAndData.length; i += 2) {
                z.putNextEntry(new ZipEntry(namesAndData[i]));
                z.write(namesAndData[i + 1].getBytes());
                z.closeEntry();
            }
        }
        return bo.toByteArray();
    }

    static boolean blocked(File dest, String name) {
        try { ZipUtils.safeResolve(dest, name); return false; } catch (IOException e) { return true; }
    }

    public static void main(String[] a) throws Exception {
        Path root = Files.createTempDirectory("guard");
        File dest = new File(root.toFile(), "dest"); dest.mkdirs();
        File outside = new File(root.toFile(), "outside.txt");

        check("safeResolve allows normal file", !blocked(dest, "a/b/c.txt"));
        check("safeResolve allows nested ./ and inner ..", !blocked(dest, "a/../b.txt"));
        check("safeResolve blocks ../escape", blocked(dest, "../outside.txt"));
        check("safeResolve blocks nested ../../", blocked(dest, "a/b/../../../outside.txt"));
        // new File(dest, "/etc/passwd") is dest/etc/passwd in Java, so an absolute name is neutralised rather than rejected
        File abs = ZipUtils.safeResolve(dest, "/etc/passwd");
        check("absolute entry name stays inside dest", abs.getCanonicalPath().startsWith(dest.getCanonicalPath() + File.separator));
        check("safeResolve blocks sibling prefix (dest2)", blocked(dest, "../dest2/x"));

        // real zipStreamExtract
        try(ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip("ok/file.txt", "x", "../outside.txt", "evil")))) {
            boolean threw = false;
            try { ZipUtils.zipStreamExtract(in, dest); } catch (IOException e) { threw = true; }
            check("zipStreamExtract aborts on ../ entry", threw);
            check("zipStreamExtract wrote nothing outside", !outside.exists());
        }
        // real zipExtract (ZipFile)
        File zf = new File(root.toFile(), "m.zip");
        Files.write(zf.toPath(), zip("good.txt", "g", "x/../../outside.txt", "evil"));
        try(ZipFile z = new ZipFile(zf)) {
            boolean threw = false;
            try { ZipUtils.zipExtract(z, "", dest); } catch (IOException e) { threw = true; }
            check("zipExtract blocks nested traversal entry", threw);
            check("zipExtract wrote nothing outside", !outside.exists());
        }

        // symbolic links (tar style rules)
        check("symlink relative inside ok", ZipUtils.safeSymlinkLocation(dest, "lib/a.so", "b.so") != null);
        check("symlink to ../.. outside skipped", ZipUtils.safeSymlinkLocation(dest, "lib/a.so", "../../outside.txt") == null);
        check("symlink absolute target skipped", ZipUtils.safeSymlinkLocation(dest, "lib/a.so", "/system/bin/sh") == null);
        boolean threw = false;
        try { ZipUtils.safeSymlinkLocation(dest, "../evil", "x"); } catch (IOException e) { threw = true; }
        check("symlink located outside dest rejected", threw);

        // a real symlink planted inside dest that points outside must not be followed by later entries
        Files.createDirectories(new File(dest, "lib").toPath());
        Files.createSymbolicLink(new File(dest, "lib/escape").toPath(), root);
        check("write through planted symlink blocked", blocked(dest, "lib/escape/outside.txt"));
        check("symlink chain target via planted link skipped",
                ZipUtils.safeSymlinkLocation(dest, "lib/x", "escape/outside.txt") == null);

        System.out.println(failed == 0 ? "ALL PASSED" : failed + " FAILED");
        System.exit(failed == 0 ? 0 : 1);
    }
}
