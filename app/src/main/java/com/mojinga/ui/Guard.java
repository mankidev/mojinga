package com.mojinga.ui;

import android.content.Context;

import com.mojinga.search.Http;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

final class Guard {
    private static final String[][] LISTS = {
        {"malware", "https://malware-filter.gitlab.io/malware-filter/urlhaus-filter-domains-online.txt", "small"},
        {"phishing", "https://malware-filter.gitlab.io/malware-filter/phishing-filter-domains.txt", "small"},
        {"phishing-army", "https://phishing.army/download/phishing_army_blocklist.txt", "big"},
    };
    private static final long DAY_MS = 24L * 60 * 60 * 1000;
    private static final int MAX_BYTES = 8 * 1024 * 1024;

    private final File dir;
    private final Http http = new Http(null, 20000);
    private volatile Set<String> bad = new HashSet<>();
    private volatile long updated;

    Guard(Context ctx) {
        dir = new File(ctx.getFilesDir(), "guard");
        dir.mkdirs();
    }

    void start(boolean metered) {
        Thread t = new Thread(() -> {
            load();
            boolean fetched = false;
            for (String[] l : LISTS) {
                if (metered && "big".equals(l[2])) continue;
                File f = new File(dir, l[0] + ".txt");
                if (f.exists() && System.currentTimeMillis() - f.lastModified() < DAY_MS) continue;
                try {
                    byte[] body = http.prefix(l[1], MAX_BYTES);
                    if (body.length < 100) continue;
                    File tmp = new File(dir, l[0] + ".tmp");
                    try (FileOutputStream out = new FileOutputStream(tmp)) {
                        out.write(body);
                    }
                    if (tmp.renameTo(f)) fetched = true;
                } catch (IOException | RuntimeException ignored) {
                }
            }
            if (fetched) load();
        }, "guard");
        t.setDaemon(true);
        t.start();
    }

    private void load() {
        Set<String> out = new HashSet<>();
        long newest = 0;
        for (String[] l : LISTS) {
            File f = new File(dir, l[0] + ".txt");
            if (!f.exists()) continue;
            newest = Math.max(newest, f.lastModified());
            try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
                for (String line; (line = r.readLine()) != null; ) {
                    String h = hostOf(line);
                    if (h != null) out.add(h);
                }
            } catch (IOException | RuntimeException ignored) {
            }
        }
        bad = out;
        updated = newest;
    }

    private static String hostOf(String line) {
        String s = line.trim();
        if (s.isEmpty() || s.startsWith("#") || s.startsWith("!")) return null;
        int sp = s.lastIndexOf(' ');
        if (sp >= 0) s = s.substring(sp + 1);
        int scheme = s.indexOf("://");
        if (scheme >= 0) s = s.substring(scheme + 3);
        int slash = s.indexOf('/');
        if (slash >= 0) s = s.substring(0, slash);
        int colon = s.indexOf(':');
        if (colon >= 0) s = s.substring(0, colon);
        s = s.toLowerCase(Locale.ROOT);
        if (s.startsWith("www.")) s = s.substring(4);
        return s.indexOf('.') > 0 ? s : null;
    }

    boolean bad(String host) {
        if (host == null) return false;
        String h = host.toLowerCase(Locale.ROOT);
        if (h.startsWith("www.")) h = h.substring(4);
        Set<String> set = bad;
        while (true) {
            if (set.contains(h)) return true;
            int dot = h.indexOf('.');
            if (dot < 0 || h.indexOf('.', dot + 1) < 0) return false;
            h = h.substring(dot + 1);
        }
    }

    int size() {
        return bad.size();
    }

    long updated() {
        return updated;
    }
}
