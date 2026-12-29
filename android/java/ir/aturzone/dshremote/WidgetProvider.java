package ir.aturzone.dshremote;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.os.Bundle;

/**
 * The common part of the three widgets. Android calls it on the main thread, also while the app is closed, so all
 * work goes to {@link WidgetUpdater}. One update draws the widgets of every kind.
 */
abstract class WidgetProvider extends AppWidgetProvider {
    /** After the first widget is placed, a start of the phone, an update of the app, and every 30 minutes. */
    @Override public void onUpdate(Context context, AppWidgetManager manager, int[] ids) { draw(context); }

    /** The widget has another size, or the phone was turned. */
    @Override public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager, int id, Bundle options) {
        draw(context);
    }

    /** The first widget of this kind is placed. Android asks for an update next. */
    @Override public void onEnabled(Context context) { WidgetUpdater.get(context); }

    @Override public void onDisabled(Context context) { WidgetUpdater.get(context).removed(goAsync()); }

    private void draw(Context context) { WidgetUpdater.get(context).update(goAsync()); }
}
