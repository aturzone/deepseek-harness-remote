package ir.aturzone.openhub.vault;

import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Payloads of the VAULT ops, equal to core/port/vault.blood, and the form of a sealed value
 * (SECURITY §4): version, nonce and wrapped data key, nonce and AES-256-GCM ciphertext. The place a value
 * is stored in is associated data, so a sealed value moved to another row does not open.
 */
public final class VaultCodec {
    /** The payload of every VAULT op. */
    public static final class Call {
        /** Names the key. */
        public final String key;
        /** Table, column and row of the value. */
        public final String place;
        public final byte[] bytes;

        Call(String key, String place, byte[] bytes) {
            this.key = key;
            this.place = place;
            this.bytes = bytes;
        }
    }

    private static final int MOST_RANDOM = 64;
    private static final int VERSION = 1;
    private static final int NONCE = 12;
    private static final int KEY = 32;
    private static final int TAG = 16;
    private static final int HEAD = 1 + NONCE + KEY + TAG + NONCE;

    private VaultCodec() {}

    /** The payload of VAULT_RANDOM: how many bytes are wanted. */
    public static int random(byte[] payload) {
        if (payload.length != 4) throw new IllegalArgumentException("random");
        int size = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN).getInt();
        if (size < 1 || size > MOST_RANDOM) throw new IllegalArgumentException("size");
        return size;
    }

    public static Call call(byte[] payload) {
        ByteBuffer in = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN);
        try {
            String key = new String(bytes(in), StandardCharsets.UTF_8);
            String place = new String(bytes(in), StandardCharsets.UTF_8);
            byte[] bytes = bytes(in);
            if (in.hasRemaining() || !key.matches("[A-Za-z0-9._-]{1,128}")) throw new IllegalArgumentException("call");
            return new Call(key, place, bytes);
        } catch (BufferUnderflowException e) {
            throw new IllegalArgumentException("short", e);
        }
    }

    private static byte[] bytes(ByteBuffer in) {
        int size = in.getInt();
        if (size < 0 || size > in.remaining()) throw new IllegalArgumentException("size");
        byte[] out = new byte[size];
        in.get(out);
        return out;
    }

    /** {@code wrapper} chooses its own nonce, as a Keystore key must. */
    public static byte[] seal(SecretKey wrapper, SecureRandom random, String place, byte[] plain)
            throws GeneralSecurityException {
        byte[] data = new byte[KEY];
        random.nextBytes(data);
        try {
            Cipher wrap = Cipher.getInstance("AES/GCM/NoPadding");
            wrap.init(Cipher.ENCRYPT_MODE, wrapper);
            wrap.updateAAD(aad(place));
            byte[] wrapped = wrap.doFinal(data);
            byte[] nonce = new byte[NONCE];
            random.nextBytes(nonce);
            Cipher seal = Cipher.getInstance("AES/GCM/NoPadding");
            seal.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(data, "AES"), new GCMParameterSpec(8 * TAG, nonce));
            seal.updateAAD(aad(place));
            byte[] sealed = seal.doFinal(plain);
            byte[] first = wrap.getIV();
            if (first.length != NONCE || wrapped.length != KEY + TAG) throw new GeneralSecurityException("form");
            return ByteBuffer.allocate(HEAD + sealed.length).put((byte) VERSION)
                    .put(first).put(wrapped).put(nonce).put(sealed).array();
        } finally {
            Arrays.fill(data, (byte) 0);
        }
    }

    public static byte[] open(SecretKey wrapper, String place, byte[] sealed) throws GeneralSecurityException {
        if (sealed.length < HEAD + TAG || sealed[0] != VERSION) throw new GeneralSecurityException("form");
        Cipher unwrap = Cipher.getInstance("AES/GCM/NoPadding");
        unwrap.init(Cipher.DECRYPT_MODE, wrapper, new GCMParameterSpec(8 * TAG, sealed, 1, NONCE));
        unwrap.updateAAD(aad(place));
        byte[] data = unwrap.doFinal(sealed, 1 + NONCE, KEY + TAG);
        try {
            Cipher open = Cipher.getInstance("AES/GCM/NoPadding");
            open.init(Cipher.DECRYPT_MODE, new SecretKeySpec(data, "AES"),
                    new GCMParameterSpec(8 * TAG, sealed, HEAD - NONCE, NONCE));
            open.updateAAD(aad(place));
            return open.doFinal(sealed, HEAD, sealed.length - HEAD);
        } finally {
            Arrays.fill(data, (byte) 0);
        }
    }

    private static byte[] aad(String place) {
        return place.getBytes(StandardCharsets.UTF_8);
    }
}
