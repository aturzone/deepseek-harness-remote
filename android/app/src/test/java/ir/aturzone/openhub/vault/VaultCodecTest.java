package ir.aturzone.openhub.vault;

import static ir.aturzone.openhub.HostTests.check;
import static ir.aturzone.openhub.HostTests.equal;
import static ir.aturzone.openhub.HostTests.hex;
import static ir.aturzone.openhub.HostTests.refused;
import static ir.aturzone.openhub.HostTests.rest;
import static ir.aturzone.openhub.HostTests.test;
import static ir.aturzone.openhub.HostTests.unhex;

import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.List;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

/** The form of a sealed value. The Keystore itself exists only on a phone. */
public final class VaultCodecTest {
    private VaultCodecTest() {}

    public static void run(List<String> vectors) {
        for (String line : vectors) {
            String[] words = line.trim().split("\\s+");
            if (!words[0].equals("payload") || !words[1].startsWith("vault_")) continue;
            if (!words[1].equals("vault_call")) throw new AssertionError("no test for " + words[1]);
            test("vault call", () -> {
                VaultCodec.Call call = VaultCodec.call(unhex(rest(words, 2)));
                equal("s1", call.key);
                equal("sources.credential.s1", call.place);
                equal("00ff", hex(call.bytes));
            });
        }
        SecretKey key = new SecretKeySpec(new byte[32], "AES");
        SecureRandom random = new SecureRandom();
        byte[] plain = {1, 2, 3};
        test("a sealed value opens in its place", () -> {
            byte[] sealed = VaultCodec.seal(key, random, "a.b.c", plain);
            equal("010203", hex(VaultCodec.open(key, "a.b.c", sealed)));
            check(!hex(sealed).contains("010203"));
        });
        test("sealing twice gives different bytes", () -> check(
                !hex(VaultCodec.seal(key, random, "a", plain)).equals(hex(VaultCodec.seal(key, random, "a", plain)))));
        test("a sealed value does not open elsewhere", () -> closed(() -> VaultCodec.open(key, "a.b.d",
                VaultCodec.seal(key, random, "a.b.c", plain))));
        test("another key does not open it", () -> {
            byte[] other = new byte[32];
            other[0] = 1;
            closed(() -> VaultCodec.open(new SecretKeySpec(other, "AES"), "a", VaultCodec.seal(key, random, "a", plain)));
        });
        test("every changed byte is noticed", () -> {
            byte[] sealed = VaultCodec.seal(key, random, "a", plain);
            for (int i = 0; i < sealed.length; i++) {
                byte[] bad = sealed.clone();
                bad[i] ^= 1;
                closed(() -> VaultCodec.open(key, "a", bad));
            }
            closed(() -> VaultCodec.open(key, "a", new byte[0]));
        });
        test("random bytes come in small numbers", () -> {
            equal("48", String.valueOf(VaultCodec.random(unhex("30000000"))));
            for (String bad : new String[] {"", "30", "00000000", "41000000", "ffffffff", "3000000000"}) {
                refused(() -> VaultCodec.random(unhex(bad)));
            }
        });
        test("a key name cannot leave its form", () -> refused(() -> VaultCodec.call(unhex("010000002f0000000000000000"))));
    }

    private interface Work {
        Object run() throws GeneralSecurityException;
    }

    private static void closed(Work work) {
        try {
            work.run();
        } catch (GeneralSecurityException expected) {
            return;
        }
        throw new AssertionError("opened");
    }
}
