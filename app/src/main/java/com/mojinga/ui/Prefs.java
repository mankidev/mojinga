package com.mojinga.ui;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

final class Prefs {
    private static final String INDIE = "indie";
    private static final String JS_OFF = "js_off";
    private static final String SITES = "sites";

    private final SharedPreferences sp;
    private Map<String, String> sites;

    Prefs(Context ctx) {
        sp = ctx.getSharedPreferences("mojinga", Context.MODE_PRIVATE);
    }

    double indie() {
        return sp.getFloat(INDIE, 0.5f);
    }

    void setIndie(double v) {
        sp.edit().putFloat(INDIE, (float) Math.max(0, Math.min(1, v))).apply();
    }

    boolean adsOn() {
        return sp.getBoolean("block_ads", true);
    }

    boolean trackersOn() {
        return sp.getBoolean("block_trackers", true);
    }

    boolean safeOn() {
        return sp.getBoolean("safe_search", true);
    }

    void setSafeOn(boolean on) {
        sp.edit().putBoolean("safe_search", on).apply();
    }

    boolean devOn() {
        return sp.getBoolean("dev_on", true);
    }

    void setDevOn(boolean on) {
        sp.edit().putBoolean("dev_on", on).apply();
    }

    void setAdsOn(boolean on) {
        sp.edit().putBoolean("block_ads", on).apply();
    }

    void setTrackersOn(boolean on) {
        sp.edit().putBoolean("block_trackers", on).apply();
    }

    boolean jsOff(String host) {
        return host != null && sp.getStringSet(JS_OFF, new HashSet<>()).contains(host);
    }

    void setJsOff(String host, boolean off) {
        Set<String> set = new HashSet<>(sp.getStringSet(JS_OFF, new HashSet<>()));
        if (off) set.add(host);
        else set.remove(host);
        sp.edit().putStringSet(JS_OFF, set).apply();
    }

    synchronized String siteRule(String host) {
        if (sites == null) {
            sites = new HashMap<>();
            for (String e : sp.getStringSet(SITES, new HashSet<>())) {
                int eq = e.lastIndexOf('=');
                if (eq > 0) sites.put(e.substring(0, eq), e.substring(eq + 1));
            }
        }
        String h = host;
        while (h != null) {
            String r = sites.get(h);
            if (r != null) return r;
            int dot = h.indexOf('.');
            h = dot < 0 || h.indexOf('.', dot + 1) < 0 ? null : h.substring(dot + 1);
        }
        return "none";
    }

    double siteFactor(String host) {
        switch (siteRule(host)) {
            case "boost": return 2.5;
            case "demote": return 0.3;
            case "block": return 0;
            default: return 1;
        }
    }

    private volatile int sitesRev;

    int sitesRevision() {
        return sitesRev;
    }

    synchronized void setSite(String host, String rule) {
        sitesRev++;
        siteRule(host);
        if (rule.equals("none")) sites.remove(host);
        else sites.put(host, rule);
        Set<String> out = new HashSet<>();
        for (Map.Entry<String, String> e : sites.entrySet()) out.add(e.getKey() + "=" + e.getValue());
        sp.edit().putStringSet(SITES, out).apply();
    }
}
