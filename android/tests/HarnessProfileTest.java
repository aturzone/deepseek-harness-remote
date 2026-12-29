package ir.aturzone.dshremote;

import java.io.File;

/** Host-JVM tests for the kinds of servers. */
public final class HarnessProfileTest {
    private static final TestCases t = new TestCases();

    public static void main(String[] args) {
        t.run("the profile of DSH", HarnessProfileTest::dsh);
        t.run("saved ids", HarnessProfileTest::ids);
        t.run("a kind that this version does not know", HarnessProfileTest::unknown);
        t.finish();
    }

    private static void dsh() throws Exception {
        HarnessProfile dsh = HarnessProfile.of("dsh");
        t.check(dsh == HarnessProfile.of("") && dsh == HarnessProfile.of(null), "an older list has no kind");
        t.check(dsh.connects(), "native client");
        t.equal(dsh.name, "DeepSeek Harness", "name");
        t.equal(dsh.theme, 0, "theme");
        t.equal(dsh.login, HarnessProfile.Login.SERVER_CHOOSES, "sign-in");
        t.equal(dsh.capabilities.size(), HarnessProfile.Capability.values().length, "all capabilities");
        File jar = TestCases.jar();
        HarnessAccess access = dsh.open(3, "http://127.0.0.1:9/", jar, System::currentTimeMillis);
        t.check(access.adapter() instanceof DshAdapter, "adapter");
        t.equal(access.base(), "http://127.0.0.1:9/", "address");
        t.equal(access.cookieHeader(), "", "no sign-in yet");
        try {
            dsh.open(3, "file:///etc", jar, System::currentTimeMillis);
            t.check(false, "a wrong address is refused");
        } catch (HarnessFailure.HarnessException refused) {
            t.check(refused.failure != HarnessFailure.NONE, "with a reason");
        }
    }

    private static void ids() {
        t.equal(HarnessProfile.cleanId("  "), "dsh", "none");
        t.equal(HarnessProfile.cleanId(" dsh "), "dsh", "spaces");
        t.equal(HarnessProfile.cleanId("opencode"), "opencode", "kept");
        t.equal(HarnessProfile.cleanId("a-very-long-id-that-nobody-would-ever-choose"), HarnessProfile.UNKNOWN, "damaged");
    }

    private static void unknown() throws Exception {
        for (String id : new String[] {"opencode", "DSH", HarnessProfile.UNKNOWN}) {
            HarnessProfile other = HarnessProfile.of(id);
            t.equal(other.id, id, "id");
            t.check(!other.connects() && other.capabilities.isEmpty(), "web view only");
            t.equal(other.login, HarnessProfile.Login.WEB, "sign-in in the web view");
            try {
                other.open(3, "http://127.0.0.1:9/", TestCases.jar(), System::currentTimeMillis);
                t.check(false, "never addressed as DSH");
            } catch (HarnessFailure.HarnessException refused) {
                t.equal(refused.failure, HarnessFailure.VERSION, "reason");
            }
            WidgetFetch fetch = WidgetFetch.run(other, 3, "http://127.0.0.1:9/", TestCases.jar(), System::currentTimeMillis);
            t.equal(fetch.failure, HarnessFailure.VERSION, "nor by the widgets");
        }
    }
}
