package com.mojinga.engine;

import com.mojinga.search.Hit;
import com.mojinga.search.Http;
import com.mojinga.search.Query;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class Direct extends Engine {
    private static final String[] PARKED = {
        "domain is for sale", "domain for sale", "buy this domain", "this domain may be for sale",
        "parked free", "domain parking", "hugedomains", "sedo.com", "dan.com", "afternic"
    };

    Direct() {
        super("direct", "Direct", 2.5, false);
    }

    @Override
    public boolean hidden() {
        return true;
    }

    @Override
    public List<Hit> search(Query q, Http http) throws IOException {
        List<Hit> out = list();
        String name = q.text.trim().toLowerCase(Locale.ROOT);
        if (!name.matches("[a-z0-9-]{3,40}(\\.[a-z]{2,12}){0,2}")) return out;
        List<String> hosts = new ArrayList<>();
        if (name.contains(".")) {
            hosts.add(name);
        } else {
            hosts.add(name + ".com");
            hosts.add(name + ".net");
            hosts.add(name + ".org");
            if (q.turkish()) hosts.add(name + ".com.tr");
            hosts.add(name + ".io");
        }
        String[][] found = new String[hosts.size()][];
        List<Thread> threads = new ArrayList<>();
        for (int i = 0; i < hosts.size(); i++) {
            int at = i;
            Thread t = new Thread(() -> found[at] = probe(http, hosts.get(at)));
            t.setDaemon(true);
            t.start();
            threads.add(t);
        }
        long end = System.currentTimeMillis() + 7000;
        for (Thread t : threads) {
            try {
                t.join(Math.max(1, end - System.currentTimeMillis()));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (String[] f : found) {
            if (f != null && seen.add(f[1].toLowerCase(Locale.ROOT))) add(out, f[0], f[1], f[2], null);
        }
        return out;
    }

    public static String[] probe(Http http, String host) {
        String url = "https://" + host + "/";
        try {
            byte[] head = http.prefix(url, 32 * 1024);
            String html = new String(head, StandardCharsets.UTF_8);
            String lower = html.toLowerCase(Locale.ROOT);
            for (String p : PARKED) if (lower.contains(p)) return null;
            Document doc = Jsoup.parse(html, url);
            String title = doc.title().trim();
            String t = title.toLowerCase(Locale.ROOT);
            if (title.isEmpty() || t.matches(".*(limited access|access denied|forbidden|not found|just a moment"
                    + "|attention required|under construction|coming soon|default page|welcome to nginx|index of|error"
                    + "|moved permanently|moved temporarily|^30[1278]\\b|redirect).*")) {
                return null;
            }
            String desc = doc.select("meta[name=description], meta[property=og:description]").attr("content");
            return new String[] {url, title, desc};
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }
}
