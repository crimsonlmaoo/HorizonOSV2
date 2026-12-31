package android.os;

import java.util.ArrayDeque;

/** Runs posted work when the test says so. */
public class Handler {
    private static final ArrayDeque<Runnable> READY = new ArrayDeque<>();
    private static final ArrayDeque<Runnable> DELAYED = new ArrayDeque<>();

    public Handler(Looper looper) {
    }

    public boolean post(Runnable work) {
        return READY.add(work);
    }

    public boolean postDelayed(Runnable work, long delay) {
        return DELAYED.add(work);
    }

    public static void drain() {
        while (!READY.isEmpty()) READY.poll().run();
    }

    public static void elapse() {
        while (!DELAYED.isEmpty()) READY.add(DELAYED.poll());
        drain();
    }
}
