package ir.aturzone.dshremote;

import java.io.File;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchEvent;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.concurrent.TimeUnit;

/** Host-JVM tests for the cookie rules and the cookie file. */
public final class CookieJarTest {
    private static final TestCases t = new TestCases();
    private static final URI PLAIN = URI.create("http://h.test/dsh/");
    private static final URI TLS = URI.create("https://h.test/dsh/");
    private static final long NOW = 1_700_000_000_000L;

    public static void main(String[] args) {
        t.run("secure cookies", CookieJarTest::secure);
        t.run("expiry", CookieJarTest::expiry);
        t.run("paths", CookieJarTest::paths);
        t.run("imported cookies", CookieJarTest::imported);
        t.run("unsafe cookies", CookieJarTest::unsafe);
        t.run("file", CookieJarTest::file);
        t.run("the file is replaced, never deleted first", CookieJarTest::replaced);
        t.finish();
    }

    private static CookieJar jar() { return new CookieJar(null, false); }

    private static void secure() {
        CookieJar jar = jar();
        jar.capture("s=1; Path=/; Secure", TLS, NOW);
        jar.capture("p=1; Path=/", TLS, NOW);
        t.equal(jar.header(TLS, NOW), "s=1; p=1", "https");
        t.equal(jar.header(PLAIN, NOW), "p=1", "http");
        jar.capture("s=evil; Path=/", PLAIN, NOW);
        jar.capture("s=; Path=/; Max-Age=0", PLAIN, NOW);
        jar.capture("t=1; Path=/; Secure", PLAIN, NOW);
        t.equal(jar.header(TLS, NOW), "s=1; p=1", "an http response cannot touch a Secure cookie");
    }

    private static void expiry() {
        CookieJar jar = jar();
        jar.capture("a=1; Expires=Thu, 01 Jan 1970 00:00:00 GMT; Max-Age=60", PLAIN, NOW);
        t.equal(jar.header(PLAIN, NOW), "a=1", "Max-Age wins over a past Expires");
        t.equal(jar.header(PLAIN, NOW + 60_000), "", "expired by Max-Age");
        jar.capture("b=1; Max-Age=0; Expires=Thu, 01 Jan 2099 00:00:00 GMT", PLAIN, NOW);
        t.equal(jar.header(PLAIN, NOW), "a=1", "Max-Age=0 wins over a future Expires");
        jar.capture("a=1; Expires=Thu, 01 Jan 1970 00:00:00 GMT", PLAIN, NOW);
        t.equal(jar.header(PLAIN, NOW), "", "deleted by Expires");
        jar.capture("c=1; Expires=Wed, 15-Nov-2023 00:00:00 GMT", PLAIN, NOW);
        t.equal(jar.header(PLAIN, NOW), "c=1", "dashed date");
        t.equal(jar.header(PLAIN, NOW + 86_400_000L), "", "expired by a dashed date");
        jar.capture("d=1; Max-Age=99999999999999999; Expires=garbage", PLAIN, NOW);
        t.equal(jar.header(PLAIN, NOW + 86_400_000L), "d=1", "very large Max-Age");
    }

    private static void paths() {
        CookieJar jar = jar();
        jar.capture("root=1; Path=/", PLAIN, NOW);
        jar.capture("own=1", URI.create("http://h.test/dsh/login"), NOW);
        jar.capture("other=1; Path=/dshx", PLAIN, NOW);
        t.equal(jar.header(PLAIN, NOW), "own=1; root=1", "longer path first");
        t.equal(jar.header(URI.create("http://h.test/dshx/a"), NOW), "other=1; root=1", "whole path segments only");
        t.equal(jar.header(URI.create("http://h.test"), NOW), "root=1", "empty path");
        jar.capture("root=2; Path=/dsh/", PLAIN, NOW);
        t.equal(jar.header(PLAIN, NOW), "root=2; own=1; root=1", "same name on two paths");
    }

    private static void imported() {
        CookieJar jar = jar();
        jar.capture("a=1; Path=/dsh/; HttpOnly; Max-Age=60", PLAIN, NOW);
        jar.importHeader("a=1; dsh-auth=old", false);
        t.equal(jar.header(PLAIN, NOW + 60_000), "dsh-auth=old", "an import keeps the known expiry of an equal cookie");
        jar.capture("dsh-auth=new; Path=/dsh/", PLAIN, NOW);
        t.equal(jar.header(PLAIN, NOW + 60_000), "dsh-auth=new", "a response replaces the imported cookie");
        CookieJar secure = jar();
        secure.importHeader("x=1", true);
        t.equal(secure.header(PLAIN, NOW), "", "cookies imported for https stay off http");
        t.equal(secure.header(TLS, NOW), "x=1", "and are sent over https");
        t.equal(secure.snapshot().get(0).source, CookieJar.WEBVIEW, "source");
    }

    private static void unsafe() {
        CookieJar jar = jar();
        jar.capture("a=1\r\nX-Injected: 1", PLAIN, NOW);
        jar.capture("b=1\t/\tsecure", PLAIN, NOW);
        jar.capture("=1", PLAIN, NOW);
        jar.capture("nothing", PLAIN, NOW);
        jar.capture(null, PLAIN, NOW);
        jar.capture("c=" + TestCases.repeat('x', 5000), PLAIN, NOW);
        jar.importHeader("d=1\n2; ok=1", false);
        t.equal(jar.header(PLAIN, NOW), "ok=1", "only the valid cookie");
        for (int i = 0; i < 200; i++) jar.capture("n" + i + "=1", PLAIN, NOW);
        t.equal(jar.snapshot().size(), 100, "cookie limit");
    }

    private static void file() throws Exception {
        File file = TestCases.jar();
        CookieJar jar = new CookieJar(file, false);
        jar.capture("s=a=b; Path=/dsh/; Secure; HttpOnly; Max-Age=60", TLS, NOW);
        jar.importHeader("w=1", false);
        t.equal(PosixFilePermissions.toString(Files.getPosixFilePermissions(file.toPath())), "rw-------", "permissions");
        CookieJar restored = new CookieJar(file, false);
        t.equal(restored.header(PLAIN, NOW), "w=1", "Secure survives a restart");
        t.equal(restored.header(TLS, NOW), "s=a=b; w=1", "values survive a restart");
        t.equal(restored.header(TLS, NOW + 60_000), "w=1", "expiry survives a restart");
        t.check(restored.snapshot().get(0).httpOnly, "HttpOnly survives a restart");
        restored.clear();
        t.check(!file.exists(), "clear deletes the file");

        Files.write(file.toPath(), "gw=ok\nbroken\n=x\n".getBytes(StandardCharsets.UTF_8));
        t.equal(new CookieJar(file, false).header(PLAIN, NOW), "gw=ok", "file of an earlier build");
        t.equal(new CookieJar(file, true).header(PLAIN, NOW), "", "earlier cookies of an https server stay off http");
        Files.write(file.toPath(), "#dsh-cookies-2\nx=1\t/\nk=v\t/\t-\t-\tsoon\tnative\n".getBytes(StandardCharsets.UTF_8));
        t.equal(new CookieJar(file, false).header(PLAIN, NOW), "", "damaged lines are skipped");
    }

    private static void replaced() throws Exception {
        File file = TestCases.jar();
        CookieJar jar = new CookieJar(file, false);
        jar.capture("a=1", PLAIN, NOW);
        try (WatchService watch = FileSystems.getDefault().newWatchService()) {
            file.getParentFile().toPath().register(watch, StandardWatchEventKinds.ENTRY_DELETE, StandardWatchEventKinds.ENTRY_CREATE);
            jar.capture("a=2", PLAIN, NOW);
            File last = new File(file.getParentFile(), "last");
            t.check(last.createNewFile(), "marker created");
            boolean deleted = false;
            boolean done = false;
            while (!done) {
                WatchKey key = watch.poll(30, TimeUnit.SECONDS);
                if (key == null) throw new AssertionError("no file events");
                for (WatchEvent<?> event : key.pollEvents()) {
                    String name = String.valueOf(event.context());
                    deleted |= event.kind() == StandardWatchEventKinds.ENTRY_DELETE && name.equals(file.getName());
                    done |= name.equals("last");
                }
                key.reset();
            }
            last.delete();
            t.check(!deleted, "the file was deleted before the new one took its place");
        }
        t.equal(new CookieJar(file, false).header(PLAIN, NOW), "a=2", "new content");
        // A directory in place of the temporary file makes the next write fail.
        File blocked = new File(file.getPath() + ".tmp");
        t.check(blocked.mkdir(), "write blocked");
        jar.capture("a=3", PLAIN, NOW);
        t.equal(jar.header(PLAIN, NOW), "a=3", "still usable in memory");
        t.equal(new CookieJar(file, false).header(PLAIN, NOW), "a=2", "previous file kept after a failed write");
        blocked.delete();
    }
}
