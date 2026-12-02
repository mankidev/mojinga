package com.mojinga.ui;

import android.content.Context;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

final class Blocker {
    private volatile Set<String> ads = Collections.emptySet();
    private volatile Set<String> trackers = Collections.emptySet();
    private volatile Set<String> heavy = Collections.emptySet();

    Blocker(Context ctx) {
        Context app = ctx.getApplicationContext();
        Thread t = new Thread(() -> {
            ads = load(app, "block/ads.txt");
            trackers = load(app, "block/trackers.txt");
            heavy = load(app, "block/heavy.txt");
        }, "mojinga-blocklists");
        t.setDaemon(true);
        t.start();
    }

    boolean blocks(String host, String pageHost, boolean adsOn, boolean trackersOn) {
        if (host == null || !adsOn && !trackersOn) return false;
        if (pageHost != null && base(host).equals(base(pageHost))) return false;
        String d = host.toLowerCase();
        while (true) {
            if (adsOn && ads.contains(d) || trackersOn && (trackers.contains(d) || heavy.contains(d))) return true;
            int dot = d.indexOf('.');
            if (dot < 0 || d.indexOf('.', dot + 1) < 0) return false;
            d = d.substring(dot + 1);
        }
    }

    static String base(String host) {
        String[] p = host.toLowerCase().split("\\.");
        int n = p.length;
        if (n <= 2) return host.toLowerCase();
        boolean second = p[n - 1].length() == 2 && p[n - 2].matches("co|com|net|org|gov|edu|ac|gen|web|bel|biz|info|tv");
        int keep = second ? 3 : 2;
        StringBuilder sb = new StringBuilder();
        for (int i = n - keep; i < n; i++) {
            if (sb.length() > 0) sb.append('.');
            sb.append(p[i]);
        }
        return sb.toString();
    }

    private static Set<String> load(Context ctx, String path) {
        Set<String> out = new HashSet<>(60000);
        try (BufferedReader r = new BufferedReader(new InputStreamReader(ctx.getAssets().open(path), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                if (!line.isEmpty()) out.add(line);
            }
        } catch (IOException e) {
            return Collections.emptySet();
        }
        return out;
    }
}
