package com.mojinga.ui;

import android.os.Looper;
import android.os.SystemClock;
import android.view.Choreographer;

import java.util.ArrayDeque;
import java.util.Locale;

final class Jank {
    static volatile boolean ON = com.mojinga.Dev.ON;
    private static final long SLOW_MS = 50;
    private static final int MAX_LINES = 400;
    private static final long START_WATCH_MS = 30_000;
    private static final long SEARCH_WATCH_MS = 20_000;

    private static final ArrayDeque<String> lines = new ArrayDeque<>();
    private static final long start = SystemClock.uptimeMillis();
    private static volatile long watchUntil;
    private static volatile boolean running;
    private static volatile String last = "start";
    private static long lastFrameNs;
    private static long frames;
    private static long slow;
    private static long worst;

    private Jank() {
    }

    static void begin() {
        if (!ON) return;
        mark("app start");
        watch(START_WATCH_MS);
    }

    static void watch(long ms) {
        if (!ON) return;
        long until = SystemClock.uptimeMillis() + ms;
        if (until > watchUntil) watchUntil = until;
        if (running) return;
        Runnable go = () -> {
            if (running) return;
            running = true;
            lastFrameNs = 0;
            Looper.getMainLooper().setMessageLogging(Jank::message);
            Choreographer.getInstance().postFrameCallback(Jank::frame);
        };
        if (Looper.myLooper() == Looper.getMainLooper()) go.run();
        else new android.os.Handler(Looper.getMainLooper()).post(go);
    }

    static void search(String what) {
        if (!ON) return;
        mark(what);
        watch(SEARCH_WATCH_MS);
    }

    private static void frame(long ns) {
        if (lastFrameNs != 0) {
            long gap = (ns - lastFrameNs) / 1_000_000;
            frames++;
            if (gap >= SLOW_MS) {
                slow++;
                if (gap > worst) worst = gap;
                add(String.format(Locale.ROOT, "%7d  FRAME %4d ms  after: %s", now() - gap, gap, last));
            }
        }
        lastFrameNs = ns;
        if (SystemClock.uptimeMillis() < watchUntil) Choreographer.getInstance().postFrameCallback(Jank::frame);
        else {
            running = false;
            Looper.getMainLooper().setMessageLogging(null);
        }
    }

    private static long msgStart;
    private static String msgWhat;

    private static void message(String s) {
        if (s.startsWith(">>>>>")) {
            msgStart = SystemClock.uptimeMillis();
            msgWhat = s;
            return;
        }
        if (!s.startsWith("<<<<<") || msgWhat == null) return;
        long ms = SystemClock.uptimeMillis() - msgStart;
        if (ms >= SLOW_MS) {
            String w = msgWhat.replaceFirst("^>>>>> Dispatching to ", "").replaceAll("\\{[0-9a-f]+\\}", "")
                    .replaceAll("@[0-9a-f]+", "").replaceAll("\\$\\$Lambda\\$?[^ :]*", "\\$lambda");
            if (w.length() > 150) w = w.substring(0, 150);
            add(String.format(Locale.ROOT, "%7d  MSG  %4d ms  %s", msgStart - start, ms, w));
        }
        msgWhat = null;
    }

    static void mark(String what) {
        if (!ON) return;
        String thread = Looper.myLooper() == Looper.getMainLooper() ? "main" : Thread.currentThread().getName();
        last = what;
        add(String.format(Locale.ROOT, "%7d  %-6s %s", now(), thread, what));
    }

    static void page(String what) {
        if (!ON) return;
        add(String.format(Locale.ROOT, "%7d  PAGE   %s", now(), what));
    }

    static <T> T timed(String what, java.util.function.Supplier<T> work) {
        if (!ON) return work.get();
        long t0 = SystemClock.uptimeMillis();
        T out = work.get();
        long ms = SystemClock.uptimeMillis() - t0;
        if (ms >= 16) mark(what + " " + ms + " ms");
        return out;
    }

    static void timed(String what, Runnable work) {
        timed(what, () -> {
            work.run();
            return null;
        });
    }

    static void drew(String who, long ms) {
        if (ms >= 16 && running) add(String.format(Locale.ROOT, "%7d  DRAW %4d ms  %s", now() - ms, ms, who));
    }

    static android.webkit.WebView view(android.content.Context ctx, String who) {
        if (!ON) return new android.webkit.WebView(ctx);
        return new android.webkit.WebView(ctx) {
            @Override
            public void draw(android.graphics.Canvas canvas) {
                long t0 = SystemClock.uptimeMillis();
                super.draw(canvas);
                drew(who, SystemClock.uptimeMillis() - t0);
            }
        };
    }

    static String where(String url) {
        if (url == null) return "-";
        android.net.Uri u = android.net.Uri.parse(url);
        String h = u.getHost();
        return (h == null ? "" : h.replaceFirst("^www\\.", "")) + (u.getPath() == null ? "" : u.getPath());
    }

    private static long now() {
        return SystemClock.uptimeMillis() - start;
    }

    private static synchronized void add(String line) {
        android.util.Log.i("mojingaperf", line);
        lines.addLast(line);
        while (lines.size() > MAX_LINES) lines.removeFirst();
    }

    static synchronized String dump() {
        StringBuilder b = new StringBuilder();
        b.append(String.format(Locale.ROOT, "JANK frames=%d slow(>=%dms)=%d worst=%d ms watching=%s%n",
                frames, SLOW_MS, slow, worst, running));
        b.append("    ms  what\n");
        for (String l : lines) b.append(l).append('\n');
        return b.toString();
    }

    static synchronized void clear() {
        lines.clear();
        frames = 0;
        slow = 0;
        worst = 0;
    }

    private static volatile Thread memThread;

    static void memLog(android.content.Context ctx, java.util.function.Supplier<String> extra) {
        if (!ON || memThread != null) return;
        android.app.ActivityManager am = (android.app.ActivityManager) ctx.getSystemService(android.content.Context.ACTIVITY_SERVICE);
        Thread t = new Thread(() -> {
            android.app.ActivityManager.MemoryInfo mi = new android.app.ActivityManager.MemoryInfo();
            Runtime rt = Runtime.getRuntime();
            while (memThread == Thread.currentThread()) {
                am.getMemoryInfo(mi);
                String more;
                try {
                    more = extra.get();
                } catch (RuntimeException e) {
                    more = e.toString();
                }
                android.util.Log.i("mojingaperf", String.format(Locale.ROOT, "mem java=%dM native=%dM pss=%dM avail=%dM low=%b %s",
                        (rt.totalMemory() - rt.freeMemory()) >> 20, android.os.Debug.getNativeHeapAllocatedSize() >> 20,
                        android.os.Debug.getPss() >> 10, mi.availMem >> 20, mi.lowMemory, more));
                try {
                    Thread.sleep(1000);
                } catch (InterruptedException e) {
                    return;
                }
            }
        }, "mojinga-mem");
        t.setDaemon(true);
        memThread = t;
        t.start();
    }

    static void set(boolean on, android.content.Context ctx, java.util.function.Supplier<String> extra) {
        if (!com.mojinga.Dev.ON || ON == on) return;
        if (on) {
            ON = true;
            com.mojinga.search.Trace.sink = Jank::mark;
            mark("developer mode on");
            watch(START_WATCH_MS);
            memLog(ctx, extra);
        } else {
            mark("developer mode off");
            ON = false;
            com.mojinga.search.Trace.sink = null;
            watchUntil = 0;
            memStop();
        }
    }

    static void memStop() {
        Thread t = memThread;
        memThread = null;
        if (t != null) t.interrupt();
    }
}
