package com.mojinga.engine;

import com.mojinga.search.Hit;
import com.mojinga.search.Http;
import com.mojinga.search.Query;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

final class Google extends Engine {
    private static final long RESOLVE_MS = 1500;
    private static final int MAX_RESOLVE = 3;

    Google() {
        super("google", "Google", 1.0, false);
    }

    @Override
    public boolean paged() {
        return true;
    }

    @Override
    public String verifyUrl(Query q) {
        return "https://www.google.com/search?q=" + q.encoded() + "&hl=" + (q.turkish() ? "tr" : "en")
                + "&pws=0&filter=0" + (safeOff ? "&safe=off" : "") + (q.page > 1 ? "&start=" + q.offset(10) : "");
    }

    @Override
    public String home(boolean turkish) {
        return "https://www.google.com/";
    }

    @Override
    public String ready() {
        return "#search a h3, #rso a h3, #topstuff .card-section, #botstuff .card-section, #botstuff";
    }

    @Override
    public List<Hit> search(Query q, Http http) throws IOException {
        String url = verifyUrl(q);
        String body = http.page(url, ready(), LEAN);
        Document doc = Jsoup.parse(body, url);
        if (doc.selectFirst("#captcha-form, form[action*=sorry]") != null || doc.location().contains("/sorry/")) {
            throw new Http.Blocked(202, "Google asked for a captcha");
        }
        List<String> searches = new ArrayList<>();
        for (Element a : doc.select("#bres a[href*=/search?]")) {
            String h = a.attr("href");
            String t = a.text().trim();
            if (!h.contains("q=") || h.contains("tbm=") || h.contains("udm=") || h.contains("start=")) continue;
            if (t.isEmpty() || t.length() > 80 || searches.contains(t)) continue;
            searches.add(t);
        }
        related(q, searches);
        List<String[]> rows = new ArrayList<>();
        String noCite = null;
        Set<String> seen = new HashSet<>();
        for (Element h3 : doc.select("#search a h3")) {
            Element a = h3.closest("a");
            if (a == null) continue;
            String raw = a.absUrl("href");
            if (raw.isEmpty() || !seen.add(raw)) continue;
            String href = unwrap(raw);
            if (href == null && !opaque(raw)) continue;
            Element block = a.closest("div.g, div[data-hveid], div.MjjYud");
            Element s = block == null ? null : block.selectFirst(".VwiC3b, div[data-sncf], div[style*=-webkit-line-clamp]");
            if (href == null) href = videoLink(block == null ? a.parent() : block);
            String shown = href == null ? shownUrl(a) : null;
            if (href == null && shown == null && noCite == null) {
                Element around = block == null ? a.parent() : block;
                String t = around == null ? "" : around.text();
                noCite = t.length() > 160 ? t.substring(0, 160) : t;
            }
            rows.add(new String[]{href, raw, h3.text(), s == null ? "" : s.text(), shown});
        }
        List<Future<String[]>> pending = new ArrayList<>();
        Map<String, Integer> outcomes = new TreeMap<>();
        int opaque = 0;
        String sample = null;
        ExecutorService pool = Executors.newFixedThreadPool(6);
        try {
            for (String[] r : rows) {
                if (r[0] != null || opaque >= MAX_RESOLVE) {
                    pending.add(null);
                    continue;
                }
                opaque++;
                pending.add(pool.submit(() -> resolve(http, r[1], url)));
            }
            long end = System.currentTimeMillis() + RESOLVE_MS;
            for (int i = 0; i < rows.size(); i++) {
                Future<String[]> f = pending.get(i);
                if (f == null) continue;
                String why;
                try {
                    String[] got = f.get(Math.max(1, end - System.currentTimeMillis()), TimeUnit.MILLISECONDS);
                    rows.get(i)[0] = got[0];
                    why = got[1];
                    if (sample == null && got[2] != null) sample = got[2];
                } catch (ExecutionException e) {
                    why = "error " + e.getCause().getClass().getSimpleName();
                } catch (TimeoutException e) {
                    f.cancel(true);
                    why = "timeout";
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
                outcomes.merge(why, 1, Integer::sum);
            }
        } finally {
            pool.shutdownNow();
        }
        int shownCount = 0;
        for (String[] r : rows) if (r[0] == null && r[4] != null) shownCount++;
        note(id, "rows " + rows.size() + ", opaque " + opaque + ", " + outcomes + ", shown address " + shownCount
                + (sample == null ? "" : "\n  page: " + sample) + (noCite == null ? "" : "\n  no address: " + noCite));
        List<Hit> out = list();
        Set<String> got = new HashSet<>();
        for (String[] r : rows) {
            if (r[0] != null) {
                if (got.add(r[0])) add(out, r[0], r[2], r[3], null);
            } else if (r[4] != null) {
                String shown = r[4];
                String search = platformSearch(shown, r[2]);
                if (search != null) shown = search;
                else if (PLATFORM_HOST.containsValue(shown)) continue;
                else if (got.contains(shown) || !URI.create(shown).getRawPath().equals("/")) shown = shown + "#mjg-" + Integer.toHexString(r[2].hashCode());
                if (got.add(shown)) add(out, shown, r[2], r[3], null, r[1]);
            }
        }
        return out;
    }

    private static final java.util.regex.Pattern PLATFORM = java.util.regex.Pattern.compile(
            "\\b(TikTok|YouTube|Facebook|Instagram|Reddit|SoundCloud|Pinterest|LinkedIn|Twitch|Vimeo|X \\(formerly Twitter\\)|X) \u00b7");
    private static final Map<String, String> PLATFORM_HOST = Map.ofEntries(
            Map.entry("TikTok", "https://www.tiktok.com/"), Map.entry("YouTube", "https://www.youtube.com/"),
            Map.entry("Facebook", "https://www.facebook.com/"), Map.entry("Instagram", "https://www.instagram.com/"),
            Map.entry("Reddit", "https://www.reddit.com/"), Map.entry("SoundCloud", "https://soundcloud.com/"),
            Map.entry("Pinterest", "https://www.pinterest.com/"), Map.entry("LinkedIn", "https://www.linkedin.com/"),
            Map.entry("Twitch", "https://www.twitch.tv/"), Map.entry("Vimeo", "https://vimeo.com/"),
            Map.entry("X (formerly Twitter)", "https://x.com/"), Map.entry("X", "https://x.com/"));

    private static final java.util.regex.Pattern VIDEO_ID = java.util.regex.Pattern.compile(
            "(?:youtube\\.com/(?:watch\\?v=|shorts/|embed/)|youtu\\.be/|ytimg\\.com/vi(?:_webp)?/)([A-Za-z0-9_-]{11})");

    static String videoLink(Element block) {
        if (block == null || block.select("h3").size() > 1) return null;
        java.util.regex.Matcher m = VIDEO_ID.matcher(block.outerHtml());
        return m.find() ? "https://www.youtube.com/watch?v=" + m.group(1) : null;
    }

    static String platformSearch(String shown, String title) {
        String t = title.replaceFirst("\\s*(\\.\\.\\.|\u2026)\\s*$", "").trim();
        if (t.isEmpty()) return null;
        String enc;
        try {
            enc = java.net.URLEncoder.encode(t, "UTF-8");
        } catch (java.io.UnsupportedEncodingException e) {
            return null;
        }
        if (shown.equals("https://www.youtube.com/")) return "https://www.youtube.com/results?search_query=" + enc;
        if (shown.equals("https://www.tiktok.com/")) return "https://www.tiktok.com/search?q=" + enc;
        return null;
    }

    static String shownUrl(Element a) {
        Element cur = a;
        for (int i = 0; i < 10; i++) {
            cur = cur.parent();
            if (cur == null || cur.select("h3").size() > 1) return null;
            for (Element c : cur.select("cite")) {
                String f = fromCite(c.text());
                if (f != null) return f;
            }
            for (Element sp : cur.select("span")) {
                String t = sp.ownText().trim();
                if (t.startsWith("https://") || t.startsWith("http://")) {
                    String f = fromCite(t);
                    if (f != null) return f;
                }
            }
            java.util.regex.Matcher m = PLATFORM.matcher(cur.text());
            if (m.find()) return PLATFORM_HOST.get(m.group(1));
        }
        return null;
    }

    static String fromCite(String text) {
        if (text == null) return null;
        String[] parts = text.trim().split("\\s*\u203a\\s*");
        String base = parts[0].trim();
        int sp = base.lastIndexOf(' ');
        if (sp >= 0) base = base.substring(sp + 1);
        if (!base.startsWith("http")) base = "https://" + base;
        if (!base.matches("https?://[A-Za-z0-9.-]+\\.[A-Za-z]{2,}/?")) return null;
        StringBuilder b = new StringBuilder(base.endsWith("/") ? base.substring(0, base.length() - 1) : base);
        for (int i = 1; i < parts.length; i++) {
            String p = parts[i].trim();
            if (p.isEmpty() || p.contains("...") || p.contains("\u2026") || p.contains(" ")) break;
            b.append('/').append(p);
        }
        return b.length() == base.length() || parts.length == 1 ? b + "/" : b.toString();
    }

    private static String[] resolve(Http http, String raw, String referer) {
        String[] got = attempt(http, raw, referer, true);
        if (got[0] != null) return new String[]{got[0], "ok " + got[1], null};
        return new String[]{null, "fail " + got[1], got[2]};
    }

    private static String[] attempt(Http http, String raw, String referer, boolean cookies) {
        try {
            String[] got = http.locate(raw, referer, cookies);
            String to = got[0] == null ? null : unwrap(got[0]);
            return new String[]{to, to == null && got[0] != null ? got[1] + " to google" : got[1], got.length > 2 ? got[2] : null};
        } catch (IOException | RuntimeException e) {
            return new String[]{null, e.getClass().getSimpleName(), null};
        }
    }

    private static boolean opaque(String raw) {
        try {
            java.net.URI u = java.net.URI.create(raw);
            String host = u.getHost();
            return host != null && host.contains("google.") && ("/goto".equals(u.getPath()) || "/url".equals(u.getPath()));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    static String unwrap(String href) {
        try {
            for (int hop = 0; hop < 3; hop++) {
                java.net.URI u = java.net.URI.create(href);
                String host = u.getHost();
                if (host == null) return null;
                boolean google = host.equals("google.com") || host.endsWith(".google.com") || host.matches("(www\\.)?google\\.[a-z.]+");
                if (!google || !(u.getPath().equals("/url") || u.getPath().equals("/goto") || u.getPath().equals("/aclk"))) {
                    return href;
                }
                String target = null;
                String raw = u.getRawQuery();
                if (raw == null) return null;
                for (String part : raw.split("&")) {
                    int eq = part.indexOf('=');
                    if (eq < 0) continue;
                    String k = part.substring(0, eq);
                    if (target == null && (k.equals("url") || k.equals("q"))) {
                        String v = java.net.URLDecoder.decode(part.substring(eq + 1), "UTF-8");
                        if (v.startsWith("http://") || v.startsWith("https://")) target = v;
                    }
                }
                if (target == null || !target.startsWith("http")) return null;
                href = target;
            }
            return href;
        } catch (IllegalArgumentException | java.io.UnsupportedEncodingException e) {
            return null;
        }
    }
}
