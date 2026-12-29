package ir.aturzone.dshremote;

import java.io.File;
import java.util.function.LongSupplier;

/** One read of the session list for the home-screen widgets, with the saved sign-in of the native client. Pure Java. */
final class WidgetFetch {
    /** The new sessions, or null when the read failed. */
    final SessionMerge.Batch batch;
    /** A state of {@link SessionSync}. */
    final String state;
    final int failure;
    /** The https address that the server moved to, or an empty text. */
    final String secureBase;

    private WidgetFetch(SessionMerge.Batch batch, String state, int failure, String secureBase) {
        this.batch = batch;
        this.state = state;
        this.failure = failure;
        this.secureBase = secureBase;
    }

    /** Blocks until the server answered or a time limit of {@link DshHttp} passed. */
    static WidgetFetch run(long serverId, String address, File cookies, LongSupplier clock) {
        try {
            DshHttp http = new DshHttp(address, cookies);
            SessionMerge.Batch batch = new DshAdapter(serverId, http, clock).sessions();
            return new WidgetFetch(batch, SessionSync.LIVE, HarnessFailure.NONE, http.secureBase());
        } catch (DshHttp.DshException invalid) {
            return failed(DshAdapter.failure(invalid.code));
        } catch (HarnessFailure.HarnessException failed) {
            return failed(failed.failure);
        }
    }

    /** The same state that the native client saves after this failure. */
    static WidgetFetch failed(int failure) {
        String state = HarnessFailure.needsSignIn(failure) ? SessionSync.UNAUTHORIZED
                : HarnessFailure.unreachable(failure) ? SessionSync.OFFLINE : SessionSync.ERROR;
        return new WidgetFetch(null, state, failure, "");
    }
}
