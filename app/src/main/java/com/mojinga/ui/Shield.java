package com.mojinga.ui;

import android.os.SystemClock;
import android.webkit.JavascriptInterface;

final class Shield {
    private static final long TAP_MS = 2500;

    private final Blocker blocker;
    private final Prefs prefs;
    private volatile String tapped;
    private volatile long tappedAt;
    final java.util.concurrent.atomic.AtomicInteger inits = new java.util.concurrent.atomic.AtomicInteger();
    final java.util.concurrent.atomic.AtomicInteger gens = new java.util.concurrent.atomic.AtomicInteger();
    volatile String lastInit = "";
    final java.util.concurrent.atomic.AtomicLong genChars = new java.util.concurrent.atomic.AtomicLong();
    final java.util.concurrent.atomic.AtomicLong genNames = new java.util.concurrent.atomic.AtomicLong();

    Shield(Blocker blocker, Prefs prefs) {
        this.blocker = blocker;
        this.prefs = prefs;
    }

    static volatile boolean paused;

    @JavascriptInterface
    public String init(String k, String href) {
        if (!blocker.key(k) || href == null || paused) return "null";
        inits.incrementAndGet();
        String out = blocker.init(href, prefs.adsOn());
        lastInit = href.length() > 120 ? href.substring(0, 120) : href;
        lastInit += " -> " + out.length() + " chars";
        return out;
    }

    @JavascriptInterface
    public String gen(String k, String host, String names) {
        if (!blocker.key(k) || !prefs.adsOn()) return "";
        gens.incrementAndGet();
        if (names != null) genNames.addAndGet(names.length());
        String out = blocker.generic(host, names);
        genChars.addAndGet(out.length());
        return out;
    }

    @JavascriptInterface
    public void tap(String k, String href) {
        if (!blocker.key(k)) return;
        tapped = href == null ? "" : href;
        tappedAt = SystemClock.uptimeMillis();
    }

    String recentTap() {
        return SystemClock.uptimeMillis() - tappedAt < TAP_MS ? tapped : null;
    }

    void clearTap() {
        tapped = null;
        tappedAt = 0;
    }
}
