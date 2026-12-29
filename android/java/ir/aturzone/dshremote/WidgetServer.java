package ir.aturzone.dshremote;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.os.Bundle;

/** App widget showing the current DSH server, its health and attention counts. */
public final class WidgetServer extends AppWidgetProvider {
    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        WidgetRenderer.update(context, appWidgetManager, WidgetRenderer.KIND_SERVER, appWidgetIds);
    }

    @Override
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager appWidgetManager, int appWidgetId,
            Bundle newOptions) {
        WidgetRenderer.updateOne(context, appWidgetManager, WidgetRenderer.KIND_SERVER, appWidgetId, newOptions);
    }
}
