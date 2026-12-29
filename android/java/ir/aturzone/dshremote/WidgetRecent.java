package ir.aturzone.dshremote;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.os.Bundle;

/** App widget listing static recent DSH session rows for the current server. */
public final class WidgetRecent extends AppWidgetProvider {
    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        WidgetRenderer.update(context, appWidgetManager, WidgetRenderer.KIND_RECENT, appWidgetIds);
    }

    @Override
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager appWidgetManager, int appWidgetId,
            Bundle newOptions) {
        WidgetRenderer.updateOne(context, appWidgetManager, WidgetRenderer.KIND_RECENT, appWidgetId, newOptions);
    }
}
