"""The P-13 part of the probe. _probe.py calls it for a copy of the tree, never for the repository itself.

It changes three classes of the copy: WidgetHost, WidgetPainter and Headless call `Measure` between their steps. It adds

- `Measure`, which adds up the time of each step and writes one line of numbers when a broadcast has been painted;
- `MeasureActivity`, which sends the broadcasts. It has its own process, so that it can end the one of the app. Only the
  shell can start it (permission DUMP).

Android lets neither the shell nor Agent Phone send APPWIDGET_UPDATE, but lets an app send it to its own receiver. So the
trigger sends the same explicit broadcast as Android's widget service, with the same flags (none, the background queue),
and the product's own way is taken from the receiver on. Before it sends, it stamps the time. `System.nanoTime` is one
clock for all processes. The format is read by _measure.py.
"""
SOURCE = "android/app/src/main/java/ir/aturzone/openhub/"
MANIFEST = "android/app/src/main/AndroidManifest.xml"
TAG = "OpenHubWidget"

MEASURE = r'''package ir.aturzone.openhub.surface;

import android.content.Intent;
import android.os.SystemClock;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import android.util.Log;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/** Widget probe of tools/measure. Only in a measurement build. Numbers only. */
public final class Measure {
    static final String TAG = "OpenHubWidget";
    public static final int THREAD = 0, SIZES = 1, LOAD = 2, BLOOD = 3, DATA = 4, TEXT = 5, PAINT = 6, UPDATE = 7;

    /** A broadcast that was received and is not painted yet. Guarded by the class. */
    private static int batch, run, asked, clash;
    private static long sent, entered;
    /** The painting under way, on the thread {@code widget} only. */
    private static int nowBatch, nowRun, nowAsked, nowClash, nth, updated, pictures;
    private static long nowSent, nowEntered, last;
    private static long[] laps;

    private Measure() {}

    /** Microseconds of CLOCK_MONOTONIC. */
    static long now() {
        return System.nanoTime() / 1000;
    }

    static synchronized void entered(Intent intent, int widgets) {
        long at = now();
        int next = intent.getIntExtra("run", 0);
        if (next == 0) return; // One of Android's own. It is painted as a run 0, which the reader refuses.
        clash = run == 0 ? 0 : 1;
        batch = intent.getIntExtra("batch", 0);
        run = next;
        sent = intent.getLongExtra("sent", 0);
        asked = widgets;
        entered = at;
    }

    static void begin() {
        synchronized (Measure.class) {
            nowBatch = batch;
            nowRun = run;
            nowAsked = asked;
            nowClash = clash;
            nowSent = sent;
            nowEntered = run == 0 ? now() : entered;
            batch = run = asked = clash = 0;
            sent = 0;
        }
        nth++;
        updated = pictures = 0;
        laps = new long[UPDATE + 1];
        last = nowEntered;
        lap(THREAD);
    }

    /** The time since the last call belongs to {@code step}. So all steps together are the whole time. */
    public static void lap(int step) {
        if (laps == null) return;
        long at = now();
        laps[step] += at - last;
        last = at;
    }

    static void pictures(int count) {
        pictures += count;
    }

    static void updated() {
        updated++;
    }

    /** What is done here comes after the last step, so it is in no time. */
    static void finish() {
        if (laps == null) return;
        StringBuilder each = new StringBuilder();
        long end = nowEntered;
        for (long lap : laps) {
            each.append(each.length() == 0 ? "" : ".").append(lap);
            end += lap;
        }
        laps = null;
        Log.i(TAG, "w1 done batch=" + nowBatch + " run=" + nowRun + " pid=" + android.os.Process.myPid() + " nth=" + nth
                + " clash=" + nowClash + " widgets=" + nowAsked + " updated=" + updated + " pictures=" + pictures
                + " gpu=" + gpuFiles() + " sent=" + nowSent + " forked=" + forked() + " entered=" + nowEntered
                + " end=" + end + " laps=" + each);
    }

    /** When the kernel made this process, in steps of 10 ms. 0 when that cannot be read, which the reader refuses. */
    private static long forked() {
        try {
            String stat = new String(Files.readAllBytes(Paths.get("/proc/self/stat")), StandardCharsets.ISO_8859_1);
            // Field 22. The name, field 2, can hold spaces.
            String ticks = stat.substring(stat.lastIndexOf(')') + 2).split(" ")[19];
            long sleeping = SystemClock.elapsedRealtimeNanos() / 1000 - now();
            return Long.parseLong(ticks) * 1_000_000 / Os.sysconf(OsConstants._SC_CLK_TCK) - sleeping;
        } catch (IOException | RuntimeException e) {
            return 0;
        }
    }

    /** Open files of the GPU driver, Adreno or Mali, as in spike S-2. -1 when they cannot be read. */
    static int gpuFiles() {
        String[] names = new File("/proc/self/fd").list();
        if (names == null) return -1;
        int found = 0;
        for (String name : names) {
            try {
                String target = Os.readlink("/proc/self/fd/" + name);
                if (target.startsWith("/dev/kgsl") || target.startsWith("/dev/mali")) found++;
            } catch (ErrnoException closedMeanwhile) {
                // The one that was used to list the folder.
            }
        }
        return found;
    }
}
'''

TRIGGER = r'''package ir.aturzone.openhub.surface;

import android.app.Activity;
import android.app.ActivityManager;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Bundle;
import android.os.Process;
import android.os.SystemClock;
import android.util.Log;
import android.view.WindowManager;
import android.widget.TextView;

/** Sends the broadcasts of the widget probe, from a process of its own. Only in a measurement build. */
public final class MeasureActivity extends Activity {
    /** The app saves and paints when it is covered. That has to be over. */
    private static final long SETTLE = 6000;
    private static final long AFTER_END = 1500;
    private static final long FOR_PAINT = 2500;
    private static final int NO_WIDGET = 1, LEFT = 2, NO_APP = 3;

    private volatile boolean front;
    private boolean started;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        // Something to draw: then this process holds a file of the GPU driver, which shows that such files are found.
        TextView text = new TextView(this);
        text.setText("Measuring P-13. Do not touch.");
        setContentView(text);
    }

    @Override protected void onResume() {
        super.onResume();
        front = true;
        if (started) return;
        started = true;
        new Thread(this::work, "measure").start();
    }

    @Override protected void onPause() {
        front = false;
        super.onPause();
    }

    private void work() {
        int batch = getIntent().getIntExtra("batch", 0);
        int runs = getIntent().getIntExtra("runs", 0);
        boolean killed = getIntent().getIntExtra("killed", 0) == 1;
        SystemClock.sleep(SETTLE);
        int why = 0;
        int run = 0;
        while (why == 0 && run < runs) why = send(batch, ++run, runs, killed);
        Log.i(Measure.TAG, "w1 end batch=" + batch + " run=" + run + " pid=" + Process.myPid() + " why=" + why);
        runOnUiThread(this::finish);
    }

    private int send(int batch, int run, int runs, boolean killed) {
        ComponentName widget = new ComponentName(this, WidgetHost.class);
        int[] ids = AppWidgetManager.getInstance(this).getAppWidgetIds(widget);
        if (ids.length == 0) return NO_WIDGET;
        int old = app();
        if (killed) {
            // A plain end, as when Android wants the memory. After a force stop no widget would be updated at all.
            if (old != 0) Process.killProcess(old);
            SystemClock.sleep(AFTER_END);
        }
        if ((app() == 0) != killed) return NO_APP;
        if (!front) return LEFT;
        int gpu = Measure.gpuFiles();
        Intent intent = new Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE).setComponent(widget)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids).putExtra("batch", batch).putExtra("run", run);
        long sent = Measure.now();
        // Written before it is sent, so that the log has the right order. It is in the time, and errs towards failing.
        Log.i(Measure.TAG, "w1 send batch=" + batch + " run=" + run + " runs=" + runs + " killed=" + (killed ? 1 : 0)
                + " pid=" + Process.myPid() + " old=" + old + " widgets=" + ids.length + " gpu=" + gpu + " sent=" + sent);
        sendBroadcast(intent.putExtra("sent", sent));
        SystemClock.sleep(FOR_PAINT);
        return front ? 0 : LEFT;
    }

    /** The process of the app, or 0. Android tells an app about its own processes only. */
    private int app() {
        for (ActivityManager.RunningAppProcessInfo each : getSystemService(ActivityManager.class).getRunningAppProcesses()) {
            if (each.processName.equals(getPackageName())) return each.pid;
        }
        return 0;
    }
}
'''

ACTIVITY = '''        <activity
            android:name=".surface.MeasureActivity"
            android:configChanges="orientation|screenSize|smallestScreenSize|screenLayout|fontScale|keyboard|keyboardHidden|navigation|uiMode|locale|layoutDirection"
            android:excludeFromRecents="true"
            android:exported="true"
            android:permission="android.permission.DUMP"
            android:process=":measure"
            android:taskAffinity=""
            android:theme="@android:style/Theme.Translucent.NoTitleBar" />
    </application>
'''

# File, what is there, what takes its place.
PLACES = (
    (MANIFEST, "    </application>\n", ACTIVITY),
    (SOURCE + "surface/WidgetHost.java", "    @Override public void onUpdate(Context context,",
     "    @Override public void onReceive(Context context, Intent intent) {\n"
     "        int[] ids = intent.getIntArrayExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS);\n"
     "        Measure.entered(intent, ids == null ? 0 : ids.length);\n"
     "        super.onReceive(context, intent);\n"
     "    }\n\n"
     "    @Override public void onUpdate(Context context,"),
    (SOURCE + "surface/WidgetHost.java", "    private static void paintWaiting(Context context) {\n",
     "    private static void paintWaiting(Context context) {\n"
     "        try {\n"
     "            paintMeasured(context);\n"
     "        } finally {\n"
     "            Measure.finish();\n"
     "        }\n"
     "    }\n\n"
     "    private static void paintMeasured(Context context) {\n"),
    (SOURCE + "surface/WidgetHost.java", "        if (!all && wanted.isEmpty()) return;\n",
     "        if (!all && wanted.isEmpty()) return;\n        Measure.begin();\n"),
    (SOURCE + "surface/WidgetHost.java", "        if (painted == null) return;\n",
     "        Measure.lap(Measure.BLOOD);\n        if (painted == null) return;\n"),
    (SOURCE + "surface/WidgetHost.java", "        for (int id : ids) manager.updateAppWidget(id, whole);\n",
     "        Measure.pictures(pictures.size());\n"
     "        Measure.lap(Measure.PAINT);\n"
     "        for (int id : ids) {\n"
     "            manager.updateAppWidget(id, whole);\n"
     "            Measure.updated();\n"
     "        }\n"
     "        Measure.lap(Measure.UPDATE);\n"),
    (SOURCE + "surface/WidgetPainter.java", "        if (message.op != Ops.WIDGET_MEASURE) return false;\n",
     "        if (message.op != Ops.WIDGET_MEASURE) return false;\n        Measure.lap(Measure.BLOOD);\n"),
    (SOURCE + "surface/WidgetPainter.java", "            request.fail(Failures.INTERNAL);\n        }\n        return true;\n",
     "            request.fail(Failures.INTERNAL);\n        }\n        Measure.lap(Measure.TEXT);\n        return true;\n"),
    (SOURCE + "bridge/Headless.java", "import java.util.concurrent.BlockingQueue;\n",
     "import ir.aturzone.openhub.surface.Measure;\nimport java.util.concurrent.BlockingQueue;\n"),
    (SOURCE + "bridge/Headless.java", '            System.loadLibrary("openhub");\n',
     '            Measure.lap(Measure.SIZES);\n            System.loadLibrary("openhub");\n            Measure.lap(Measure.LOAD);\n'),
    (SOURCE + "bridge/Headless.java", "                    message = replies.poll(left, TimeUnit.NANOSECONDS);\n",
     "                    Measure.lap(Measure.BLOOD);\n"
     "                    message = replies.poll(left, TimeUnit.NANOSECONDS);\n"
     "                    Measure.lap(Measure.DATA);\n"),
)
FILES = tuple(dict.fromkeys(name for name, _, _ in PLACES))


def patch(tree, replace):
    for name, old, new in PLACES:
        replace(tree / name, old, new)
    (tree / SOURCE / "surface/Measure.java").write_text(MEASURE, encoding="utf-8")
    (tree / SOURCE / "surface/MeasureActivity.java").write_text(TRIGGER, encoding="utf-8")
