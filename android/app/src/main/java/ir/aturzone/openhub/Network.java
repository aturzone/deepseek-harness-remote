package ir.aturzone.openhub;

import android.content.Context;
import android.net.ConnectivityManager;
import ir.aturzone.openhub.bridge.Bridge;
import ir.aturzone.openhub.bridge.Message;
import ir.aturzone.openhub.bridge.Ops;

/**
 * Tells Blood when the phone gets or loses its network, only while the app is in front. It says nothing
 * about which network it is.
 */
public final class Network {
    private final ConnectivityManager manager;
    private final ConnectivityManager.NetworkCallback callback = new ConnectivityManager.NetworkCallback() {
        @Override public void onAvailable(android.net.Network network) {
            report(true);
        }

        @Override public void onLost(android.net.Network network) {
            report(false);
        }
    };
    /** Main thread only. */
    private boolean watching;

    public Network(Context context) {
        manager = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
    }

    public void watch() {
        if (watching || manager == null) return;
        try {
            manager.registerDefaultNetworkCallback(callback);
            watching = true;
        } catch (RuntimeException e) {
            // The system limits the number of callbacks. Without one the usual waiting times stay.
        }
    }

    public void leave() {
        if (!watching) return;
        watching = false;
        manager.unregisterNetworkCallback(callback);
    }

    private static void report(boolean usable) {
        Bridge.send(new Message(Ops.SYSTEM_NETWORK, 0, new byte[] {(byte) (usable ? 1 : 0)}));
    }
}
