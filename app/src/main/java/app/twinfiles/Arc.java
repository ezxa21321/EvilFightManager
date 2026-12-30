package app.twinfiles;

import net.sf.sevenzipjbinding.*;
import net.sf.sevenzipjbinding.impl.RandomAccessFileInStream;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/** Lets archives be browsed like folders. */
final class Arc {
    static final class Item {
        boolean dir;
        long size, time;
    }

    static final class NeedPassword extends IOException {
        final File archive;
        NeedPassword(File archive) { super("Password required"); this.archive = archive; }
    }

    /** Passwords live only in memory, until the app is closed. */
    static final Map<String, String> passwords = new java.util.concurrent.ConcurrentHashMap<>();

    private static String cachedKey;
    private static Map<String, Item> cached;

    static boolean isArchive(String name) {
        return name.toLowerCase(Locale.ROOT).matches(".*\\.(mcpack|mcaddon|mcworld|mctemplate|zip|apk|jar|apks|xapk|aar|war|ear|epub|docx|xlsx|pptx|odt|ods|odp|cbz|ipa|rar|cbr|7z|tar|tgz|tbz2|txz|gz|bz2|xz)");
    }

    /** The archive file that is the path itself or one of its parents, or null. */
    static File find(File path) {
        for (File f = path; f != null; f = f.getParentFile()) {
            if (f.isDirectory()) return null;
            if (f.isFile()) return isArchive(f.getName()) ? f : null;
        }
        return null;
    }

    static String inner(File archive, File path) {
        return path.equals(archive) ? "" : path.getPath().substring(archive.getPath().length() + 1);
    }

    static synchronized Map<String, Item> list(File archive) throws IOException {
        String key = archive.getPath() + archive.lastModified() + archive.length();
        if (key.equals(cachedKey)) return cached;
        Map<String, Item> items = new HashMap<>();
        if (isStream(archive)) {
            walk(archive, (name, dir, size, time, in) -> put(items, name, dir, size, time));
        } else if (isRar(archive)) {
            listNative(archive, items);
        } else {
            try (ZipFile zip = new ZipFile(archive)) {
                for (ZipEntry e : Collections.list(zip.entries()))
                    put(items, e.getName(), e.isDirectory(), e.getSize(), e.getTime());
            } catch (ZipException e) {
                if (!encrypted(e)) throw e;
                listNative(archive, items);
            }
        }
        cachedKey = key;
        cached = items;
        return items;
    }

    private static boolean encrypted(ZipException e) { return String.valueOf(e.getMessage()).contains("encrypted"); }

    private static void listNative(File archive, Map<String, Item> items) throws IOException {
        try (RandomAccessFile file = new RandomAccessFile(archive, "r");
             IInArchive in = open(archive, file)) {
            for (int i = 0; i < in.getNumberOfItems(); i++) {
                Long size = (Long) in.getProperty(i, PropID.SIZE);
                Date time = (Date) in.getProperty(i, PropID.LAST_MODIFICATION_TIME);
                put(items, (String) in.getProperty(i, PropID.PATH), Boolean.TRUE.equals(in.getProperty(i, PropID.IS_FOLDER)),
                        size == null ? 0 : size, time == null ? 0 : time.getTime());
            }
        } catch (SevenZipException e) { throw nativeError(e); }
    }

    private static IInArchive open(File archive, RandomAccessFile file) throws SevenZipException {
        String password = passwords.get(archive.getPath());
        RandomAccessFileInStream stream = new RandomAccessFileInStream(file);
        return password == null ? SevenZip.openInArchive(null, stream) : SevenZip.openInArchive(null, stream, password);
    }

    /** Throws NeedPassword, before anything is written, unless the stored password opens the archive. */
    static void unlock(File archive) throws IOException {
        if (isStream(archive)) return;
        try (RandomAccessFile file = new RandomAccessFile(archive, "r");
             IInArchive in = open(archive, file)) {
            int smallest = -1;
            long best = Long.MAX_VALUE;
            for (int i = 0; i < in.getNumberOfItems(); i++) {
                if (!Boolean.TRUE.equals(in.getProperty(i, PropID.ENCRYPTED))
                        || Boolean.TRUE.equals(in.getProperty(i, PropID.IS_FOLDER))) continue;
                Long size = (Long) in.getProperty(i, PropID.SIZE);
                long value = size == null ? 0 : size;
                if (value < best) { best = value; smallest = i; }
            }
            if (smallest < 0) return;
            String password = passwords.get(archive.getPath());
            if (password == null) throw new NeedPassword(archive);
            boolean[] ok = {true};
            in.extract(new int[]{smallest}, true, new Unpack(password) {
                @Override public ISequentialOutStream getStream(int index, ExtractAskMode mode) { return null; }
                @Override public void setOperationResult(ExtractOperationResult result) {
                    ok[0] = result == ExtractOperationResult.OK;
                }
            });
            if (!ok[0]) {
                passwords.remove(archive.getPath());
                throw new NeedPassword(archive);
            }
        } catch (SevenZipException e) { throw nativeError(e); }
    }

    private abstract static class Unpack implements IArchiveExtractCallback, ICryptoGetTextPassword {
        private final String password;
        Unpack(String password) { this.password = password; }
        @Override public String cryptoGetTextPassword() { return password == null ? "" : password; }
        @Override public void prepareOperation(ExtractAskMode mode) { }
        @Override public void setTotal(long total) { }
        @Override public void setCompleted(long done) { }
    }

    private static boolean isRar(File f) { return f.getName().toLowerCase(Locale.ROOT).matches(".*\\.(rar|cbr)"); }

    /** Formats read entry by entry with Commons Compress. */
    private static boolean isStream(File f) {
        return f.getName().toLowerCase(Locale.ROOT).matches(".*\\.(7z|tar|tgz|tbz2|txz|gz|bz2|xz)");
    }

    private interface Visitor { void entry(String name, boolean dir, long size, long time, InputStream in) throws IOException; }

    private static void walk(File file, Visitor visitor) throws IOException {
        String name = file.getName().toLowerCase(Locale.ROOT);
        if (name.endsWith(".7z")) {
            try (org.apache.commons.compress.archivers.sevenz.SevenZFile seven =
                    org.apache.commons.compress.archivers.sevenz.SevenZFile.builder().setFile(file).get()) {
                InputStream current = new InputStream() {
                    @Override public int read() throws IOException { return seven.read(); }
                    @Override public int read(byte[] b, int off, int len) throws IOException { return seven.read(b, off, len); }
                };
                for (org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry e; (e = seven.getNextEntry()) != null; )
                    visitor.entry(e.getName(), e.isDirectory(), e.getSize(),
                            e.getHasLastModifiedDate() ? e.getLastModifiedDate().getTime() : 0, current);
            }
            return;
        }
        InputStream in = new BufferedInputStream(Files.newInputStream(file.toPath()));
        try {
            if (name.matches(".*\\.(gz|tgz)")) in = new GZIPInputStream(in);
            else if (name.matches(".*\\.(bz2|tbz2)"))
                in = new org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream(in);
            else if (name.matches(".*\\.(xz|txz)"))
                in = new org.apache.commons.compress.compressors.xz.XZCompressorInputStream(in);
            if (!name.matches(".*(\\.tar(\\.\\w+)?|\\.(tgz|tbz2|txz))")) {
                // a single compressed file, such as log.txt.gz
                visitor.entry(file.getName().substring(0, file.getName().lastIndexOf('.')), false, 0, file.lastModified(), in);
                return;
            }
            org.apache.commons.compress.archivers.tar.TarArchiveInputStream tar =
                    new org.apache.commons.compress.archivers.tar.TarArchiveInputStream(in);
            for (org.apache.commons.compress.archivers.tar.TarArchiveEntry e; (e = tar.getNextEntry()) != null; )
                if (!e.isSymbolicLink())
                    visitor.entry(e.getName().replaceFirst("^\\./", ""), e.isDirectory(), e.getSize(),
                            e.getModTime().getTime(), tar);
        } finally { in.close(); }
    }

    private static IOException nativeError(Exception e) {
        return new IOException("Cannot read this archive: " + e.getMessage(), e);
    }

    private static String clean(String name) {
        String n = name.replace('\\', '/').replaceAll("^/+|/+$", "");
        return ("/" + n + "/").contains("/../") ? "" : n;
    }

    private static void put(Map<String, Item> items, String name, boolean dir, long size, long time) {
        String path = clean(name);
        if (path.isEmpty()) return;
        for (int i = path.indexOf('/'); i > 0; i = path.indexOf('/', i + 1))
            items.computeIfAbsent(path.substring(0, i), k -> new Item()).dir = true;
        Item item = items.computeIfAbsent(path, k -> new Item());
        item.dir |= dir;
        item.size = size;
        item.time = time;
    }

    /** Writes one file, or a whole folder ("" is everything), to dest. */
    static void extract(File archive, String what, File dest) throws IOException {
        if (isStream(archive)) {
            walk(archive, (name, dir, size, time, in) -> {
                File out = target(clean(name), what, dest);
                if (out == null) return;
                if (dir) { Files.createDirectories(out.toPath()); return; }
                Files.createDirectories(out.getParentFile().toPath());
                Files.copy(in, out.toPath(), StandardCopyOption.REPLACE_EXISTING);
            });
            return;
        }
        if (isRar(archive)) {
            extractNative(archive, what, dest);
            return;
        }
        unlock(archive);
        try (ZipFile zip = new ZipFile(archive)) {
            for (ZipEntry e : Collections.list(zip.entries())) {
                File out = target(clean(e.getName()), what, dest);
                if (out == null) continue;
                if (e.isDirectory()) { Files.createDirectories(out.toPath()); continue; }
                Files.createDirectories(out.getParentFile().toPath());
                try (InputStream in = zip.getInputStream(e)) {
                    Files.copy(in, out.toPath(), StandardCopyOption.REPLACE_EXISTING);
                }
            }
        } catch (ZipException e) {
            if (!encrypted(e)) throw e;
            extractNative(archive, what, dest);
        }
    }

    /** RAR and encrypted ZIP through the native 7-Zip engine. */
    private static void extractNative(File archive, String what, File dest) throws IOException {
        unlock(archive);
        try (RandomAccessFile file = new RandomAccessFile(archive, "r");
             IInArchive rar = open(archive, file)) {
            Map<Integer, File> wanted = new TreeMap<>();
            for (int i = 0; i < rar.getNumberOfItems(); i++) {
                File out = target(clean((String) rar.getProperty(i, PropID.PATH)), what, dest);
                if (out == null) continue;
                if (Boolean.TRUE.equals(rar.getProperty(i, PropID.IS_FOLDER))) Files.createDirectories(out.toPath());
                else wanted.put(i, out);
            }
            int[] indices = wanted.keySet().stream().mapToInt(Integer::intValue).toArray();
            String[] failure = {null};
            OutputStream[] current = {null};
            rar.extract(indices, false, new Unpack(passwords.get(archive.getPath())) {
                @Override public ISequentialOutStream getStream(int index, ExtractAskMode mode) throws SevenZipException {
                    if (mode != ExtractAskMode.EXTRACT || !wanted.containsKey(index)) return null;
                    try {
                        File out = wanted.get(index);
                        Files.createDirectories(out.getParentFile().toPath());
                        current[0] = Files.newOutputStream(out.toPath());
                    } catch (IOException e) { throw new SevenZipException(e); }
                    OutputStream stream = current[0];
                    return data -> {
                        try { stream.write(data); }
                        catch (IOException e) { throw new SevenZipException(e); }
                        return data.length;
                    };
                }
                @Override public void setOperationResult(ExtractOperationResult result) throws SevenZipException {
                    if (result != ExtractOperationResult.OK) failure[0] = result.toString();
                    try {
                        if (current[0] != null) current[0].close();
                        current[0] = null;
                    } catch (IOException e) { throw new SevenZipException(e); }
                }
            });
            if (failure[0] != null) throw new IOException("Archive extraction failed: " + failure[0]);
        } catch (SevenZipException e) { throw nativeError(e); }
    }

    /** The file itself, or a cached copy when the path points inside an archive. */
    static File real(android.content.Context context, File f) throws IOException {
        File archive = find(f);
        if (archive == null || archive.equals(f)) return f;
        String key = archive.getPath() + archive.lastModified() + f.getParent();
        File out = new File(context.getCacheDir(), "view/" + Integer.toHexString(key.hashCode()) + "/" + f.getName());
        synchronized (Arc.class) {
            if (!out.exists()) {
                Files.createDirectories(out.getParentFile().toPath());
                File part = new File(out.getPath() + ".part");
                extract(archive, inner(archive, f), part);
                if (!part.renameTo(out)) throw new IOException("Could not unpack " + f.getName());
            }
        }
        return out;
    }

    private static File target(String name, String what, File dest) {
        if (name.isEmpty()) return null;
        if (name.equals(what)) return dest;
        if (what.isEmpty()) return new File(dest, name);
        return name.startsWith(what + "/") ? new File(dest, name.substring(what.length() + 1)) : null;
    }
}
