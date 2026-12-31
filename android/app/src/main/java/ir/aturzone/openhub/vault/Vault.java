package ir.aturzone.openhub.vault;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.security.keystore.StrongBoxUnavailableException;
import ir.aturzone.openhub.bridge.Failures;
import ir.aturzone.openhub.bridge.Message;
import ir.aturzone.openhub.bridge.Ops;
import ir.aturzone.openhub.bridge.Requests;
import ir.aturzone.openhub.bridge.Router;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;

/**
 * Seals values with keys that never leave the Android Keystore, all on the thread {@code vault}. Blood
 * decides what is sealed and where it is kept. Nothing is logged here.
 */
public final class Vault implements Router.Worker {
    private static final String STORE = "AndroidKeyStore";
    private static final Vault INSTANCE = new Vault();

    private final SecureRandom random = new SecureRandom();
    private final ExecutorService thread;

    public static Vault get() {
        return INSTANCE;
    }

    private Vault() {
        ThreadPoolExecutor one = new ThreadPoolExecutor(1, 1, 5, TimeUnit.SECONDS, new LinkedBlockingQueue<>(),
                work -> new Thread(work, "vault"));
        one.allowCoreThreadTimeOut(true);
        thread = one;
    }

    @Override public boolean start(Message message, Requests.Request request) {
        if (message.op != Ops.VAULT_SEAL && message.op != Ops.VAULT_OPEN && message.op != Ops.VAULT_FORGET
                && message.op != Ops.VAULT_RANDOM) return false;
        thread.execute(() -> {
            try {
                if (request.cancelled()) request.fail(Failures.CANCELLED);
                else request.done(answer(message));
            } catch (IllegalArgumentException e) {
                request.fail(Failures.BAD_REQUEST);
            } catch (GeneralSecurityException e) {
                // A lost key and a changed value look alike: what was sealed cannot be read again.
                request.fail(message.op == Ops.VAULT_OPEN ? Failures.CORRUPT : Failures.UNAVAILABLE);
            } catch (IOException | RuntimeException e) {
                request.fail(Failures.UNAVAILABLE);
            }
        });
        return true;
    }

    private byte[] answer(Message message) throws GeneralSecurityException, IOException {
        if (message.op == Ops.VAULT_RANDOM) {
            byte[] fresh = new byte[VaultCodec.random(message.payload)];
            random.nextBytes(fresh);
            return fresh;
        }
        VaultCodec.Call call = VaultCodec.call(message.payload);
        Arrays.fill(message.payload, (byte) 0);
        KeyStore store = KeyStore.getInstance(STORE);
        store.load(null);
        String alias = "source." + call.key;
        if (message.op == Ops.VAULT_FORGET) {
            store.deleteEntry(alias);
            return new byte[0];
        }
        SecretKey key = (SecretKey) store.getKey(alias, null);
        if (message.op == Ops.VAULT_OPEN) {
            if (key == null) throw new GeneralSecurityException("key");
            return VaultCodec.open(key, call.place, call.bytes);
        }
        if (key == null) key = create(alias);
        byte[] sealed = VaultCodec.seal(key, random, call.place, call.bytes);
        Arrays.fill(call.bytes, (byte) 0);
        return sealed;
    }

    private static SecretKey create(String alias) throws GeneralSecurityException {
        try {
            return create(alias, true);
        } catch (StrongBoxUnavailableException e) {
            return create(alias, false);
        }
    }

    private static SecretKey create(String alias, boolean strongBox) throws GeneralSecurityException {
        KeyGenerator maker = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE);
        maker.init(new KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setIsStrongBoxBacked(strongBox)
                .build());
        return maker.generateKey();
    }
}
