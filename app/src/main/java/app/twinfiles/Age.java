package app.twinfiles;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.*;

/** age v1, passphrase (scrypt) recipient only. Compatible with the age CLI. */
final class Age {
    private static final String VERSION = "age-encryption.org/v1";
    private static final int CHUNK = 65536, LOG_N = 16;

    static void encrypt(File in, File out, String pass) throws IOException {
        transfer(in, out, (i, o) -> {
            SecureRandom random = new SecureRandom();
            byte[] key = new byte[16], salt = new byte[16], nonce = new byte[16];
            random.nextBytes(key); random.nextBytes(salt); random.nextBytes(nonce);
            byte[] wrapped = aead(Cipher.ENCRYPT_MODE, scrypt(pass, salt, LOG_N), new byte[12], key, key.length);
            String head = VERSION + "\n-> scrypt " + b64(salt) + " " + LOG_N + "\n" + b64(wrapped) + "\n---";
            o.write((head + " " + b64(mac(key, head)) + "\n").getBytes(StandardCharsets.US_ASCII));
            o.write(nonce);
            chunks(i, o, hkdf(key, nonce, "payload"), Cipher.ENCRYPT_MODE, CHUNK);
        });
    }

    static void decrypt(File in, File out, String pass) throws IOException {
        transfer(in, out, (i, o) -> {
            if (!VERSION.equals(line(i))) throw new IOException("Not a binary age file");
            String[] s = line(i).split(" ");
            if (s.length != 4 || !s[1].equals("scrypt")) throw new IOException("Only password-encrypted files are supported");
            int logN = Integer.parseInt(s[3]);
            if (logN < 1 || logN > 18) throw new IOException("Unsupported work factor");
            String body = line(i), end = line(i);
            byte[] key;
            try {
                key = aead(Cipher.DECRYPT_MODE, scrypt(pass, unb64(s[2]), logN), new byte[12], unb64(body), 32);
            } catch (AEADBadTagException e) { throw new IOException("Wrong password"); }
            String head = VERSION + "\n" + String.join(" ", s) + "\n" + body + "\n---";
            if (!end.startsWith("--- ") || !MessageDigest.isEqual(mac(key, head), unb64(end.substring(4))))
                throw new IOException("Damaged header");
            byte[] nonce = new byte[16];
            new DataInputStream(i).readFully(nonce);
            chunks(i, o, hkdf(key, nonce, "payload"), Cipher.DECRYPT_MODE, CHUNK + 16);
        });
    }

    private interface Job { void run(InputStream i, OutputStream o) throws Exception; }

    private static void transfer(File in, File out, Job job) throws IOException {
        if (out.exists()) throw new IOException("Already exists: " + out.getName());
        File tmp = File.createTempFile(".age", ".part", out.getParentFile());
        try {
            try (InputStream i = new BufferedInputStream(new FileInputStream(in));
                 OutputStream o = new FileOutputStream(tmp)) { job.run(i, o); }
            if (!tmp.renameTo(out)) throw new IOException("Could not save the file");
        } catch (IOException e) { throw e; }
        catch (Exception | OutOfMemoryError e) { throw new IOException("Failed: " + e.getMessage()); }
        finally { tmp.delete(); }
    }

    private static void chunks(InputStream i, OutputStream o, byte[] key, int mode, int size) throws Exception {
        PushbackInputStream in = new PushbackInputStream(i);
        byte[] buf = new byte[size], nonce = new byte[12];
        for (long n = 0; ; n++) {
            int len = 0, r;
            while (len < size && (r = in.read(buf, len, size - len)) > 0) len += r;
            int next = in.read();
            if (next >= 0) in.unread(next);
            for (int b = 0; b < 8; b++) nonce[10 - b] = (byte) (n >>> (8 * b));
            nonce[11] = (byte) (next < 0 ? 1 : 0);
            o.write(aead(mode, key, nonce, buf, len));
            if (next < 0) return;
        }
    }

    private static byte[] aead(int mode, byte[] key, byte[] nonce, byte[] data, int len) throws Exception {
        Cipher c = Cipher.getInstance("ChaCha20/Poly1305/NoPadding");
        c.init(mode, new SecretKeySpec(key, "ChaCha20"), new IvParameterSpec(nonce));
        return c.doFinal(data, 0, len);
    }

    private static byte[] hmac(byte[] key, byte[]... data) throws Exception {
        Mac m = Mac.getInstance("HmacSHA256");
        m.init(new SecretKeySpec(key, "HmacSHA256"));
        for (byte[] d : data) m.update(d);
        return m.doFinal();
    }

    private static byte[] hkdf(byte[] ikm, byte[] salt, String info) throws Exception {
        byte[] prk = hmac(salt.length == 0 ? new byte[32] : salt, ikm);
        return hmac(prk, info.getBytes(StandardCharsets.US_ASCII), new byte[]{1});
    }

    private static byte[] mac(byte[] key, String head) throws Exception {
        return hmac(hkdf(key, new byte[0], "header"), head.getBytes(StandardCharsets.US_ASCII));
    }

    private static byte[] scrypt(String pass, byte[] salt, int logN) throws Exception {
        byte[] pw = pass.getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream s = new ByteArrayOutputStream();
        s.write("age-encryption.org/v1/scrypt".getBytes(StandardCharsets.US_ASCII));
        s.write(salt);
        byte[] full = s.toByteArray(), b = new byte[1024];
        for (int i = 0; i < 32; i++)
            System.arraycopy(hmac(pw, full, new byte[]{0, 0, 0, (byte) (i + 1)}), 0, b, i * 32, 32);
        java.nio.ByteBuffer bytes = java.nio.ByteBuffer.wrap(b).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        int n = 1 << logN;
        int[] x = new int[256], y = new int[256];
        bytes.asIntBuffer().get(x);
        int[][] v = new int[n][];
        for (int i = 0; i < n; i++) { v[i] = x.clone(); mix(x, y); }
        for (int i = 0; i < n; i++) {
            int[] old = v[x[240] & (n - 1)];
            for (int k = 0; k < 256; k++) x[k] ^= old[k];
            mix(x, y);
        }
        bytes.asIntBuffer().put(x);
        return hmac(pw, b, new byte[]{0, 0, 0, 1});
    }

    /** BlockMix with r = 8, result left in b. */
    private static void mix(int[] b, int[] y) {
        int[] t = Arrays.copyOfRange(b, 240, 256), w = new int[16];
        for (int i = 0; i < 16; i++) {
            for (int k = 0; k < 16; k++) w[k] = t[k] ^= b[i * 16 + k];
            for (int r = 0; r < 4; r++) {
                quarter(w, 0, 4, 8, 12); quarter(w, 5, 9, 13, 1); quarter(w, 10, 14, 2, 6); quarter(w, 15, 3, 7, 11);
                quarter(w, 0, 1, 2, 3); quarter(w, 5, 6, 7, 4); quarter(w, 10, 11, 8, 9); quarter(w, 15, 12, 13, 14);
            }
            for (int k = 0; k < 16; k++) t[k] += w[k];
            System.arraycopy(t, 0, y, (i / 2 + (i & 1) * 8) * 16, 16);
        }
        System.arraycopy(y, 0, b, 0, 256);
    }

    private static void quarter(int[] x, int a, int b, int c, int d) {
        x[b] ^= Integer.rotateLeft(x[a] + x[d], 7);
        x[c] ^= Integer.rotateLeft(x[b] + x[a], 9);
        x[d] ^= Integer.rotateLeft(x[c] + x[b], 13);
        x[a] ^= Integer.rotateLeft(x[d] + x[c], 18);
    }

    private static String line(InputStream in) throws IOException {
        StringBuilder s = new StringBuilder();
        for (int c; (c = in.read()) != '\n'; s.append((char) c))
            if (c < 0 || s.length() > 200) throw new IOException("Not a supported age file");
        return s.toString();
    }

    private static String b64(byte[] d) { return Base64.getEncoder().withoutPadding().encodeToString(d); }
    private static byte[] unb64(String s) { return Base64.getDecoder().decode(s); }
}
