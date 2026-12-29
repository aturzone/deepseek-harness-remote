package ir.aturzone.dshremote;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.zip.GZIPOutputStream;

/** Host-JVM tests for voice pack metadata, hashing, gzip unpack, resume rules and file installs. */
final class VoiceModelsTest {
    private static int checks;

    public static void main(String[] arguments) throws Exception {
        packs();
        urls();
        hashingAndGzip();
        filesAndInstall();
        states();
        importing();
        resume();
        misc();
        System.out.println(checks + " checks passed");
    }

    private static void packs() {
        equal(2, VoiceModels.Pack.values().length);
        equal(2, VoiceModels.packs().size());
        VoiceModels.Pack fa = VoiceModels.Pack.FA;
        equal("fa", fa.id);
        equal("fa", fa.lang);
        equal("fa.tzf", fa.modelFile);
        equal("fa.tzf.gz", fa.gzFile);
        equal("فارسی", fa.displayName);
        equal(40_114_515L, fa.unpackedBytes);
        equal(35_815_700L, fa.downloadBytes);
        equal("a80a02ad9ebf8d07b44ab748f7117a76406dab060b4db24d919095e4aab18d8e", fa.sha256);

        VoiceModels.Pack en = VoiceModels.Pack.EN;
        equal("en", en.id);
        equal("en", en.lang);
        equal("en-ru-uk.tzf", en.modelFile);
        equal("en-ru-uk.tzf.gz", en.gzFile);
        equal("English", en.displayName);
        equal(38_257_705L, en.unpackedBytes);
        equal(33_400_935L, en.downloadBytes);
        equal("78ab8bfdf294829dcc804ec9403283bb9ce4e69483ea59812c49ea5934b7ee69", en.sha256);

        equal("silero_vad.onnx", VoiceModels.VAD_FILE);
        equal(2_204_103L, VoiceModels.VAD_UNPACKED_BYTES);
        equal(1_936_861L, VoiceModels.VAD_DOWNLOAD_BYTES);
        equal("f6f4407b41e05e277e7f5cfd9b9ae957b1dfe763c6076a934734c0b448e09b31", VoiceModels.VAD_SHA256);
        equal(64, VoiceModels.VAD_SHA256.length());
        equal(64, fa.sha256.length());
        equal(64, en.sha256.length());

        equal(VoiceModels.Pack.FA, VoiceModels.Pack.parse("fa"));
        equal(VoiceModels.Pack.FA, VoiceModels.Pack.parse(" Persian "));
        equal(VoiceModels.Pack.FA, VoiceModels.Pack.parse("فارسی"));
        equal(VoiceModels.Pack.EN, VoiceModels.Pack.parse("en"));
        equal(VoiceModels.Pack.EN, VoiceModels.Pack.parse("EN-RU-UK"));
        equal(VoiceModels.Pack.EN, VoiceModels.Pack.parse("English"));
        equal(null, VoiceModels.Pack.parse(null));
        equal(null, VoiceModels.Pack.parse("de"));
        equal(VoiceModels.Pack.FA, VoiceModels.Pack.forLang("fa"));
        equal(VoiceModels.Pack.EN, VoiceModels.Pack.forLang("en-us"));
        equal(null, VoiceModels.Pack.forLang("ru"));
        equal(VoiceModels.Pack.FA, VoiceModels.Pack.fromModelFile("fa.tzf"));
        equal(VoiceModels.Pack.EN, VoiceModels.Pack.fromModelFile("en-ru-uk.tzf"));
        equal(null, VoiceModels.Pack.fromModelFile("en-fa.tzf"));
        equal(80L * 1024L * 1024L, VoiceModels.REQUIRED_FREE_BYTES);
    }

    private static void urls() {
        for (VoiceModels.Pack pack : VoiceModels.Pack.values()) {
            String[] sources = pack.artifact().sources();
            equal(2, sources.length);
            yes(sources[0].startsWith("https://raw.githubusercontent.com/dkaraush/tinyasr/"
                    + VoiceModels.GITHUB_COMMIT + "/models/"));
            yes(sources[0].endsWith("/" + pack.gzFile));
            yes(sources[1].startsWith("https://huggingface.co/TelegramMessenger/TinyASR/resolve/"
                    + VoiceModels.HF_REVISION + "/models/"));
            yes(sources[1].endsWith("/" + pack.gzFile));
            for (String source : sources) yes(VoiceModels.isAllowedUrl(source));
        }
        String[] vadSources = VoiceModels.VAD.sources();
        yes(vadSources[0].endsWith("/silero_vad.onnx.gz"));
        yes(vadSources[1].endsWith("/silero_vad.onnx.gz"));
        no(VoiceModels.isAllowedUrl("http://h.example/model.gz"));
        yes(VoiceModels.isAllowedUrl("https://h.example:8443/model.gz"));
        no(VoiceModels.isAllowedUrl("file:///sdcard/model.gz"));
        no(VoiceModels.isAllowedUrl("ftp://h.example/model.gz"));
        no(VoiceModels.isAllowedUrl("content://x/y"));
        no(VoiceModels.isAllowedUrl("javascript:alert(1)"));
        no(VoiceModels.isAllowedUrl("https://user:pass@h.example/model.gz"));
        no(VoiceModels.isAllowedUrl("https://"));
        no(VoiceModels.isAllowedUrl(""));
        no(VoiceModels.isAllowedUrl(null));
    }

    private static void hashingAndGzip() throws Exception {
        equal("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                VoiceModels.sha256Hex("abc".getBytes("UTF-8")));
        equal("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
                VoiceModels.sha256Hex(new byte[0]));
        byte[] payload = new byte[70_000];
        for (int i = 0; i < payload.length; i++) payload[i] = (byte) (i * 31 + 7);
        String expected = VoiceModels.sha256Hex(payload);

        ByteArrayOutputStream rawOut = new ByteArrayOutputStream();
        VoiceModels.DigestResult raw = VoiceModels.copyAndHash(
                new ByteArrayInputStream(payload), rawOut, payload.length);
        equal(expected, raw.sha256);
        equal((long) payload.length, raw.bytes);
        yes(Arrays.equals(payload, rawOut.toByteArray()));

        ByteArrayOutputStream gz = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(gz)) {
            gzip.write(payload);
        }
        ByteArrayOutputStream unpacked = new ByteArrayOutputStream();
        VoiceModels.DigestResult result = VoiceModels.gunzipAndHash(
                new ByteArrayInputStream(gz.toByteArray()), unpacked, payload.length);
        equal(expected, result.sha256);
        equal((long) payload.length, result.bytes);
        yes(Arrays.equals(payload, unpacked.toByteArray()));

        rejects(() -> VoiceModels.copyAndHash(new ByteArrayInputStream(payload), new ByteArrayOutputStream(),
                payload.length - 1L));
        rejects(() -> VoiceModels.gunzipAndHash(new ByteArrayInputStream(gz.toByteArray()),
                new ByteArrayOutputStream(), payload.length - 1L));
        rejects(() -> VoiceModels.gunzipAndHash(new ByteArrayInputStream("not gzip".getBytes("UTF-8")),
                new ByteArrayOutputStream(), 1000L));
        rejects(() -> VoiceModels.sha256Hex(new ByteArrayInputStream(payload), 10L));
        equal(expected, VoiceModels.sha256Hex(new ByteArrayInputStream(payload), payload.length));
        no(VoiceModels.isGzipHeader(0, 0));
        yes(VoiceModels.isGzipHeader(0x1f, 0x8b));
    }

    private static void filesAndInstall() throws Exception {
        File dir = tempDir();
        try {
            byte[] data = "tiny model bytes".getBytes("UTF-8");
            String sha = VoiceModels.sha256Hex(data);
            File temp = new File(dir, "model.part");
            write(temp, data);
            yes(VoiceModels.verifyFile(temp, data.length, sha));
            no(VoiceModels.verifyFile(temp, data.length + 1L, sha));
            no(VoiceModels.verifyFile(temp, data.length, VoiceModels.VAD_SHA256));
            no(VoiceModels.verifyFile(new File(dir, "missing"), data.length, sha));
            equal(sha, VoiceModels.sha256Hex(temp));
            equal((long) data.length, VoiceModels.fileLength(temp));

            File target = new File(dir, "fa.tzf");
            write(target, "old".getBytes("UTF-8"));
            yes(VoiceModels.atomicRename(temp, target));
            no(temp.exists());
            equal(sha, VoiceModels.sha256Hex(target));
            no(VoiceModels.atomicRename(new File(dir, "absent"), target));

            File importPart = VoiceModels.partFile(dir, "import");
            equal("import.part", importPart.getName());
            equal("fa.tzf.gz.part", VoiceModels.compressedPartFile(dir, VoiceModels.Pack.FA.artifact()).getName());
            File artifactFile = VoiceModels.modelFile(dir, VoiceModels.VAD);
            equal("silero_vad.onnx", artifactFile.getName());
            no(VoiceModels.deleteIfExists(artifactFile));
            write(artifactFile, new byte[] {1});
            yes(VoiceModels.deleteIfExists(artifactFile));
            no(VoiceModels.deleteIfExists(artifactFile));

            VoiceModels.Artifact fa = VoiceModels.identify(new VoiceModels.DigestResult(
                    VoiceModels.Pack.FA.sha256, VoiceModels.Pack.FA.unpackedBytes));
            yes(fa != null && "fa".equals(fa.id));
            VoiceModels.Artifact en = VoiceModels.identify(new VoiceModels.DigestResult(
                    VoiceModels.Pack.EN.sha256, VoiceModels.Pack.EN.unpackedBytes));
            yes(en != null && "en".equals(en.id));
            VoiceModels.Artifact vad = VoiceModels.identify(new VoiceModels.DigestResult(
                    VoiceModels.VAD_SHA256, VoiceModels.VAD_UNPACKED_BYTES));
            yes(vad != null && VoiceModels.VAD_ID.equals(vad.id));
            equal(null, VoiceModels.identify(new VoiceModels.DigestResult(sha, data.length)));
            equal(null, VoiceModels.identify(null));
        } finally {
            removeTree(dir);
        }
    }

    private static void states() throws Exception {
        File dir = tempDir();
        try {
            equal("absent", VoiceModels.stateOf(dir, "fa.tzf", "fa.tzf.gz", 10L));
            File part = VoiceModels.partFile(dir, "fa.tzf");
            write(part, new byte[0]);
            equal("partial", VoiceModels.stateOf(dir, "fa.tzf", "fa.tzf.gz", 10L));
            yes(part.delete());
            File gzPart = new File(dir, "fa.tzf.gz.part");
            write(gzPart, new byte[2]);
            equal("partial", VoiceModels.stateOf(dir, "fa.tzf", "fa.tzf.gz", 10L));
            yes(gzPart.delete());
            File target = new File(dir, "fa.tzf");
            write(target, new byte[5]);
            equal("partial", VoiceModels.stateOf(dir, "fa.tzf", "fa.tzf.gz", 10L));
            write(target, new byte[10]);
            equal("ready", VoiceModels.stateOf(dir, "fa.tzf", "fa.tzf.gz", 10L));
            yes(target.delete());
            equal("absent", VoiceModels.stateOf(dir, "fa.tzf", "fa.tzf.gz", 10L));
            equal("absent", VoiceModels.stateOf(null, "fa.tzf", "fa.tzf.gz", 10L));
        } finally {
            removeTree(dir);
        }
    }

    private static void importing() throws IOException {
        File dir = tempDir();
        File temp = VoiceModels.partFile(dir, "import");
        try {
            byte[] other = new byte[100_000];
            // Any file that is not one of the pinned ones is refused and leaves nothing.
            for (byte[] file : new byte[][] {other, gzip(other), new byte[0], {0x1f}}) {
                VoiceModels.Result result =
                        VoiceModels.importFrom(dir, VoiceModels.Pack.FA, new java.io.ByteArrayInputStream(file));
                no(result.ok);
                equal(VoiceModels.Error.HASH_MISMATCH, result.error);
                equal(VoiceModels.Pack.FA, result.pack);
                no(temp.exists());
            }
            // A damaged archive and a file that ends early because it was cancelled or its card was removed.
            byte[] cut = java.util.Arrays.copyOf(gzip(other), 40);
            equal(VoiceModels.Error.IO,
                    VoiceModels.importFrom(dir, null, new java.io.ByteArrayInputStream(cut)).error);
            equal(VoiceModels.Error.IO, VoiceModels.importFrom(dir, null, new java.io.InputStream() {
                @Override
                public int read() throws IOException {
                    throw new IOException("gone");
                }
            }).error);
            // A file that never ends stops at the size limit.
            equal(VoiceModels.Error.HASH_MISMATCH, VoiceModels.importFrom(dir, null, new java.io.InputStream() {
                @Override
                public int read() {
                    return 1;
                }

                @Override
                public int read(byte[] buffer, int offset, int length) {
                    return length;
                }
            }).error);
            no(temp.exists());
            equal(0, dir.list().length);
        } finally {
            removeTree(dir);
        }
    }

    private static byte[] gzip(byte[] plain) throws IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        try (java.util.zip.GZIPOutputStream packed = new java.util.zip.GZIPOutputStream(out)) {
            packed.write(plain);
        }
        return out.toByteArray();
    }

    private static void resume() {
        equal(100L, VoiceModels.parseContentRangeStart("bytes 100-199/1000"));
        equal(0L, VoiceModels.parseContentRangeStart("BYTES 0-9/10"));
        equal(-1L, VoiceModels.parseContentRangeStart(null));
        equal(-1L, VoiceModels.parseContentRangeStart("bytes */100"));
        equal(-1L, VoiceModels.parseContentRangeStart("items 0-1/2"));
        equal(-1L, VoiceModels.parseContentRangeStart("bytes -1-2/3"));
        equal(-1L, VoiceModels.parseContentRangeStart("bytes abc-2/3"));
        equal("append", VoiceModels.resumeAction(206, 100L, 100L));
        equal("append", VoiceModels.resumeAction(206, 0L, 0L));
        equal("invalid", VoiceModels.resumeAction(206, 50L, 0L));
        equal("invalid", VoiceModels.resumeAction(206, -1L, 0L));
        equal("restart", VoiceModels.resumeAction(200, -1L, 500L));
        equal("restart", VoiceModels.resumeAction(200, 0L, 0L));
        equal("complete", VoiceModels.resumeAction(416, -1L, 100L));
        equal("invalid", VoiceModels.resumeAction(416, -1L, 0L));
        equal("invalid", VoiceModels.resumeAction(404, -1L, 0L));
        equal("invalid", VoiceModels.resumeAction(500, -1L, 100L));
    }

    private static void misc() {
        equal(0, VoiceModels.percent(0L, 100L));
        equal(50, VoiceModels.percent(50L, 100L));
        equal(100, VoiceModels.percent(120L, 100L));
        equal(0, VoiceModels.percent(0L, 0L));
        equal(100, VoiceModels.percent(1L, 0L));
        yes(VoiceModels.enoughSpace(80L, 80L));
        no(VoiceModels.enoughSpace(79L, 80L));
        equal("gz", VoiceModels.extensionHint("fa.tzf.gz"));
        equal("gz", VoiceModels.extensionHint("silero_vad.ONNX.GZ"));
        equal("tzf", VoiceModels.extensionHint("en-ru-uk.tzf"));
        equal("onnx", VoiceModels.extensionHint("silero_vad.onnx"));
        equal("", VoiceModels.extensionHint("readme.txt"));
        equal("", VoiceModels.extensionHint(null));

        // A pack and the speech detector download as one: 100 and 300 bytes here.
        long[] seen = new long[2];
        VoiceModels.Progress whole = (id, done, total) -> {
            seen[0] = done;
            seen[1] = total;
        };
        VoiceModels.Progress first = VoiceModels.partOf(whole, 0L, 100L, 400L);
        VoiceModels.Progress second = VoiceModels.partOf(whole, 100L, 300L, 400L);
        first.onProgress("vad", 50L, 100L);
        equal(50L, seen[0]);
        equal(400L, seen[1]);
        first.onProgress("vad", 130L, 100L);
        equal(100L, seen[0]);
        // Unpacking reports other sizes.
        second.onProgress("fa", 600L, 1_200L);
        equal(250L, seen[0]);
        second.onProgress("fa", 5L, 0L);
        equal(100L, seen[0]);
        second.onProgress("fa", 1_200L, 1_200L);
        equal(400L, seen[0]);
        equal(null, VoiceModels.partOf(null, 0L, 1L, 1L));
    }

    private static File tempDir() {
        File dir = new File(System.getProperty("java.io.tmpdir"),
                "dsh-voice-models-test-" + System.nanoTime());
        if (!dir.mkdirs()) throw new IllegalStateException("could not create " + dir);
        return dir;
    }

    private static void write(File file, byte[] bytes) throws IOException {
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(bytes);
        }
    }

    private static void removeTree(File file) {
        if (file == null) return;
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) removeTree(child);
        }
        file.delete();
    }

    private static void rejects(ThrowingRunnable action) {
        try {
            action.run();
            throw new AssertionError("expected rejection");
        } catch (IOException expected) {
            checks++;
        } catch (Exception other) {
            throw new AssertionError("expected IOException but got " + other, other);
        }
    }

    private interface ThrowingRunnable {
        void run() throws Exception;
    }

    private static void equal(Object expected, Object actual) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError("expected " + expected + " but got " + actual);
        }
        checks++;
    }

    private static void yes(boolean value) {
        equal(true, value);
    }

    private static void no(boolean value) {
        equal(false, value);
    }
}
