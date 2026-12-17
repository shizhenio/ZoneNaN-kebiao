package io.github.shizhenio.zonenan;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.AtomicFile;

import java.io.*;
import java.security.KeyStore;
import java.util.Arrays;

import javax.crypto.*;
import javax.crypto.spec.*;

final class Vault {
    static final int LIMIT = 1024 * 1500;
    private static final String ALIAS = "LocalSchedule.v1";
    private static Plan cache;

    static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences("choice", Context.MODE_PRIVATE);
    }

    static AtomicFile dest(Context c) {
        return new AtomicFile(new File(c.getNoBackupFilesDir(), "calendar.gcm"));
    }

    static boolean exists(Context c) {
        return dest(c).getBaseFile().exists();
    }

    static AtomicFile previous(Context c) {
        return new AtomicFile(new File(c.getNoBackupFilesDir(), "before-sync.gcm"));
    }

    static boolean hasPrevious(Context c) {
        return previous(c).getBaseFile().exists();
    }

    static synchronized void checkpoint(Context c) throws Exception {
        if (!exists(c)) return;
        byte[] blob = dest(c).readFully(), raw = localClear(blob, key(false));
        try {
            new Plan(raw, prefs(c));
        } finally {
            Arrays.fill(raw, (byte) 0);
        }
        write(previous(c), blob);
    }

    static synchronized Plan restore(Context c) throws Exception {
        byte[] raw = localClear(previous(c).readFully(), key(false));
        try {
            Plan old = save(c, raw);
            previous(c).delete();
            return old;
        } finally {
            Arrays.fill(raw, (byte) 0);
        }
    }

    static byte[] read(InputStream source) throws Exception {
        try (InputStream in = source;
                ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            if (in == null) throw new IOException();
            byte[] buf = new byte[8192];
            for (int n; (n = in.read(buf)) != -1; ) {
                if (out.size() + n > LIMIT) throw new IOException();
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        }
    }

    // Each installation has its own key. Only a keyed tag is kept in the encrypted calendar.
    static synchronized String accountTag(String student) throws Exception {
        Plan.require(student != null && student.matches("[0-9]{6,20}") && !student.matches("0+"));
        String alias = "LocalSchedule.account.v1";
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        SecretKey key = (SecretKey) store.getKey(alias, null);
        if (key == null) {
            KeyGenerator generator =
                    KeyGenerator.getInstance(
                            KeyProperties.KEY_ALGORITHM_HMAC_SHA256, "AndroidKeyStore");
            generator.init(
                    new KeyGenParameterSpec.Builder(
                                    alias,
                                    KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY)
                            .setDigests(KeyProperties.DIGEST_SHA256)
                            .setKeySize(256)
                            .build());
            key = generator.generateKey();
        }
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(key);
        byte[] digest = mac.doFinal(student.getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        return java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
    }

    private static SecretKey key(boolean allowCreate) throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (ks.containsAlias(ALIAS)) return (SecretKey) ks.getKey(ALIAS, null);
        if (!allowCreate) throw new IOException();
        KeyGenerator g = KeyGenerator.getInstance("AES", "AndroidKeyStore");
        g.init(
                new KeyGenParameterSpec.Builder(
                                ALIAS,
                                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                        .setKeySize(256)
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .build());
        return g.generateKey();
    }

    private static byte[] localClear(byte[] blob, SecretKey key) throws Exception {
        Plan.require(blob.length > 28 && blob.length <= LIMIT);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, blob, 0, 12));
        return cipher.doFinal(blob, 12, blob.length - 12);
    }

    static synchronized Plan load(Context ctx) throws Exception {
        if (cache != null) return cache;
        if (!exists(ctx)) return null;
        byte[] raw = localClear(dest(ctx).readFully(), key(false));
        try {
            return cache = new Plan(raw, prefs(ctx));
        } finally {
            Arrays.fill(raw, (byte) 0);
        }
    }

    static synchronized void invalidate() {
        cache = null;
    }

    static synchronized Plan save(Context ctx, byte[] raw) throws Exception {
        Plan candidate = new Plan(raw, prefs(ctx));
        SecretKey k = key(true);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, k);
        byte[] enc = cipher.doFinal(raw);
        byte[] iv = cipher.getIV();
        Plan.require(iv.length == 12);
        byte[] blob = Arrays.copyOf(iv, enc.length + 12);
        System.arraycopy(enc, 0, blob, 12, enc.length);
        byte[] test = localClear(blob, k);
        try {
            Plan.require(Arrays.equals(raw, test));
        } finally {
            Arrays.fill(test, (byte) 0);
        }
        write(dest(ctx), blob);
        return cache = candidate;
    }

    private static void write(AtomicFile file, byte[] blob) throws IOException {
        FileOutputStream stream = null;
        try {
            stream = file.startWrite();
            stream.write(blob);
            stream.getFD().sync();
            file.finishWrite(stream);
        } catch (IOException ex) {
            if (stream != null) file.failWrite(stream);
            throw ex;
        }
    }
}
