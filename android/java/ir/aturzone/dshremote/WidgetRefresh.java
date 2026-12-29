package ir.aturzone.dshremote;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** The refresh button of a widget. Not exported, so only an intent that this app made can reach it. */
public final class WidgetRefresh extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        if (!WidgetIntents.ACTION_REFRESH.equals(intent.getAction())) return;
        long server = intent.getLongExtra(WidgetIntents.QUERY_SERVER, 0);
        if (server > 0) WidgetUpdater.get(context).refresh(server, goAsync());
    }
}
