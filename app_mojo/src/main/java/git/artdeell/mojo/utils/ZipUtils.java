package git.artdeell.mojo.utils;

import org.apache.commons.io.IOUtils;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Enumeration;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

public class ZipUtils {
    /**
     * Gets an InputStream for a given ZIP entry, throwing an IOException if the ZIP entry does not
     * exist.
     * @param zipFile The ZipFile to get the entry from
     * @param entryPath The full path inside of the ZipFile
     * @return The InputStream provided by the ZipFile
     * @throws IOException if the entry was not found
     */
    public static InputStream getEntryStream(ZipFile zipFile, String entryPath) throws IOException{
        ZipEntry entry = zipFile.getEntry(entryPath);
        if(entry == null) throw new IOException("No entry in ZIP file: "+entryPath);
        return zipFile.getInputStream(entry);
    }

    /**
     * Extracts all files in a ZipFile inside of a given directory to a given destination directory
     * How to specify dirName:
     * If you want to extract all files in the ZipFile, specify ""
     * If you want to extract a single directory, specify its full path followed by a trailing /
     * @param zipFile The ZipFile to extract files from
     * @param dirName The directory to extract the files from
     * @param destination The destination directory to extract the files into
     * @throws IOException if it was not possible to create a directory or file extraction failed
     */
    /** Resolves an archive entry name inside destination and refuses names that escape it (zip-slip). */
    public static File safeResolve(File destination, String entryName) throws IOException {
        File target = new File(destination, entryName);
        String base = destination.getCanonicalPath();
        String path = target.getCanonicalPath();
        if(!path.equals(base) && !path.startsWith(base + File.separator)) {
            throw new IOException("Blocked archive entry outside of target directory: " + entryName);
        }
        return target;
    }

    /**
     * Validates a symbolic link taken from a tar archive. The link itself is placed with {@link #safeResolve},
     * and what it points to has to stay inside destination as well (absolute targets are refused).
     * @return the link location, or null when the link must be skipped
     */
    public static File safeSymlinkLocation(File destination, String entryName, String linkTarget) throws IOException {
        if(linkTarget == null || linkTarget.isEmpty() || linkTarget.startsWith("/")) return null;
        File link = safeResolve(destination, entryName);
        File parent = link.getParentFile();
        if(parent == null) return null;
        File resolvedTarget = new File(parent, linkTarget);
        String base = destination.getCanonicalPath();
        String path = resolvedTarget.getCanonicalPath();
        if(!path.equals(base) && !path.startsWith(base + File.separator)) return null;
        return link;
    }

    public static void zipExtract(ZipFile zipFile, String dirName, File destination) throws IOException {
        Enumeration<? extends ZipEntry> zipEntries = zipFile.entries();

        int dirNameLen = dirName.length();
        while(zipEntries.hasMoreElements()) {
            ZipEntry zipEntry = zipEntries.nextElement();
            String entryName = zipEntry.getName();
            if(!entryName.startsWith(dirName) || zipEntry.isDirectory()) continue;
            File zipDestination = safeResolve(destination, entryName.substring(dirNameLen));
            FileUtils.ensureParentDirectory(zipDestination);
            try (InputStream inputStream = zipFile.getInputStream(zipEntry);
                 OutputStream outputStream = new FileOutputStream(zipDestination)) {
                IOUtils.copy(inputStream, outputStream);
            }
        }
    }

    /**
     * Extract ZipInputStream to destination
     * @param inputStream ZipInputStream
     * @param destination Destination path
     * @throws IOException if file extraction failed
     */
    public static void zipStreamExtract(ZipInputStream inputStream, File destination) throws IOException {
        ZipEntry entry;
        while((entry = inputStream.getNextEntry()) != null) {
            if(entry.isDirectory()) {
                FileUtils.ensureDirectory(safeResolve(destination, entry.getName()));
                continue;
            }
            File out = safeResolve(destination, entry.getName());
            FileUtils.ensureParentDirectory(out);
            try(FileOutputStream fs = new FileOutputStream(out)) {
                IOUtils.copy(inputStream, fs);
            }
        }
    }
}
