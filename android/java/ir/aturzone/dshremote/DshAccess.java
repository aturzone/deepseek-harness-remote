package ir.aturzone.dshremote;

import java.io.File;
import java.util.function.LongSupplier;

/** The sign-in at a DSH server: {@link DshHttp} with its cookie file. */
final class DshAccess implements HarnessAccess {
    private final DshHttp http;
    private final DshAdapter adapter;

    DshAccess(long serverId, String address, File cookies, LongSupplier clock) throws HarnessFailure.HarnessException {
        try {
            http = new DshHttp(address, cookies);
        } catch (DshHttp.DshException invalid) {
            throw new HarnessFailure.HarnessException(DshAdapter.failure(invalid.code), "");
        }
        adapter = new DshAdapter(serverId, http, clock);
    }

    @Override public HarnessAdapter adapter() { return adapter; }

    @Override public String base() { return http.baseUri().toString(); }

    @Override public String secureBase() { return http.secureBase(); }

    @Override public String cookieHeader() { return http.cookieHeader(); }

    @Override public void importCookieHeader(String header) { http.importCookieHeader(header); }

    @Override public void clearCookies() { http.clearCookies(); }
}
