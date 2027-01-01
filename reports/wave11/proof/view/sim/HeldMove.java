package sim;

import android.os.Handler;
import android.view.MotionEvent;
import org.bloodlang.ui.BloodView;
import java.lang.reflect.Method;
import java.lang.reflect.Field;
import java.util.concurrent.atomic.AtomicLong;

/**
 * A move waiting at a vsync whose request was already claimed (so pending is false): the vsync must still flush that
 * move and draw, not return before checking moveWaiting. Regression for the second wave 11 phone drag gap; fails the
 * first fix (b04358e / fix2), passes the fixed patch 8. Patch 8 view only.
 */
public final class HeldMove {
    public static void main(String[] args) throws Exception {
        int hz = args.length > 0 ? Integer.parseInt(args[0]) : 60;
        Sim.period = 1_000_000_000L / hz;
        Sim.wake = loop -> loop == Sim.MAIN ? 1_000_000L : loop == Sim.WORK ? 500_000L : 0L;
        App.downWants = false;
        App.scrollWants = true;
        Fling.open();
        Sim.until(Sim.now() + 300_000_000L);
        int before = App.FRAMES.size();
        int pageBefore = App.page;
        Field workerF = BloodView.class.getDeclaredField("worker");
        Field requestsF = BloodView.class.getDeclaredField("frameRequests");
        Field handledF = BloodView.class.getDeclaredField("handledRequest");
        Field pendingF = BloodView.class.getDeclaredField("pending");
        Field moveF = BloodView.class.getDeclaredField("moveWaiting");
        Method vsyncM = BloodView.class.getDeclaredMethod("onRenderVsync", long.class, long.class);
        for (Field f : new Field[] { workerF, requestsF, handledF, pendingF, moveF }) f.setAccessible(true);
        vsyncM.setAccessible(true);
        BloodView view = Fling.view;
        Sim.MAIN.post(() -> {
            try {
                view.onTouchEvent(Hooks.touch(MotionEvent.ACTION_DOWN, 500, 768));
                view.onTouchEvent(Hooks.touch(MotionEvent.ACTION_MOVE, 500, 900));
                AtomicLong requests = (AtomicLong) requestsF.get(view);
                handledF.setLong(view, requests.get());
                pendingF.setBoolean(view, false);
                Handler worker = (Handler) workerF.get(view);
                worker.post(() -> {
                    try {
                        vsyncM.invoke(view, Sim.now(), 0L);
                    } catch (Exception e) {
                        throw new RuntimeException(e);
                    }
                });
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }, Sim.now() + 1_000_000L);
        Sim.until(Sim.now() + 200_000_000L);
        int after = App.FRAMES.size();
        System.out.println("held " + hz + " Hz: frames " + (after - before) + " page " + pageBefore + "->" + App.page
                + " moveWaiting=" + moveF.getBoolean(view) + " pending=" + pendingF.getBoolean(view)
                + " problems " + App.problems);
        if (after == before || App.page == pageBefore || App.problems != 0) System.exit(1);
    }
}
