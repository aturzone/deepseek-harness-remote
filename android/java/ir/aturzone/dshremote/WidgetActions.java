package ir.aturzone.dshremote;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.os.Bundle;

/** App widget with quick actions: new session, search, dictate or scan, and scan QR code. */
public final class WidgetActions extends AppWidgetProvider {
    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        WidgetRenderer.update(context, appWidgetManager, WidgetRenderer.KIND_ACTIONS, appWidgetIds);
    }

    @Override
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager appWidgetManager, int appWidgetId,
            Bundle newOptions) {
        WidgetRenderer.updateOne(context, appWidgetManager, WidgetRenderer.KIND_ACTIONS, appWidgetId, newOptions);
    }
}
