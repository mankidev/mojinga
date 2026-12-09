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

    Shield(Blocker blocker, Prefs prefs) {
        this.blocker = blocker;
        this.prefs = prefs;
    }

    @JavascriptInterface
    public String init(String k, String href) {
        if (!blocker.key(k) || href == null) return "null";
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
        return blocker.generic(host, names);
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
