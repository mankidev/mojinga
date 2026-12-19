package com.mojinga.search;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class SiteMedia {
    static final String ID = "sites";
    private static final int PAGES = 24;
    private static final int PER_HOST = 2;
    private static final int PER_PAGE = 4;
    private static final int VIDEO_PAGES = 20;
    private static final Pattern DAILYMOTION = Pattern.compile("dailymotion\\.com/video/([A-Za-z0-9]+)|dai\\.ly/([A-Za-z0-9]+)");
    private static final Pattern TIKTOK = Pattern.compile("tiktok\\.com/@[^/]+/video/(\\d+)");
    private static final Pattern JUNK = Pattern.compile(
            "logo|icon|avatar|sprite|pixel|badge|emoji|gravatar|spinner|loader|placeholder|blank|tracking|/ads?/|banner|button|favicon",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern YOUTUBE = Pattern.compile(
            "(?:youtube(?:-nocookie)?\\.com/(?:embed/|watch\\?v=|shorts/)|youtu\\.be/)([A-Za-z0-9_-]{11})");
    private static final Pattern VIMEO = Pattern.compile("player\\.vimeo\\.com/video/(\\d+)|vimeo\\.com/(\\d+)");
    private static final Pattern PEERTUBE = Pattern.compile("^(https://[^/]+)/videos/(?:embed|watch)/([0-9a-fA-F-]{20,})");

    private SiteMedia() {
    }

    static final long EARLY_MS = 2500;

    static List<Hit> collect(List<Result> web, Http http, boolean videos, List<String> terms) {
        return collect(web, http, videos, terms, null);
    }

    static List<Hit> collect(List<Result> web, Http http, boolean videos, List<String> terms,
            java.util.function.Consumer<List<Hit>> early) {
        List<Hit> direct = new ArrayList<>();
        if (videos) {
            List<Result> rest = new ArrayList<>();
            for (Result r : web) {
                Hit h = videoPage(r);
                if (h != null) direct.add(h);
                else rest.add(r);
            }
            web = rest;
        }
        web = new ArrayList<>(web);
        web.removeIf(r -> r.go != null);
        java.util.Map<String, Integer> perHost = new java.util.HashMap<>();
        web.removeIf(r -> perHost.merge(Sites.host(r.url), 1, Integer::sum) > PER_HOST);
        int n = Math.min(videos ? VIDEO_PAGES : PAGES, web.size());
        java.util.concurrent.atomic.AtomicReferenceArray<List<Hit>> found = new java.util.concurrent.atomic.AtomicReferenceArray<>(n);
        List<Thread> threads = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            Result r = web.get(i);
            int at = i;
            Thread t = new Thread(() -> found.set(at, page(http, r, videos, terms)));
            t.setPriority(Thread.MIN_PRIORITY);
            t.setDaemon(true);
            t.start();
            threads.add(t);
        }
        long start = System.currentTimeMillis();
        long end = start + 7000;
        if (early != null) {
            join(threads, start + EARLY_MS);
            early.accept(merge(direct, found));
        }
        join(threads, end);
        return merge(direct, found);
    }

    private static void join(List<Thread> threads, long until) {
        for (Thread t : threads) {
            try {
                t.join(Math.max(1, until - System.currentTimeMillis()));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    private static List<Hit> merge(List<Hit> direct, java.util.concurrent.atomic.AtomicReferenceArray<List<Hit>> found) {
        List<Hit> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Hit h : direct) if (seen.add(h.media)) out.add(h.at(out.size()));
        for (int round = 0; round < PER_PAGE; round++) {
            for (int i = 0; i < found.length(); i++) {
                List<Hit> l = found.get(i);
                if (l == null || round >= l.size()) continue;
                Hit h = l.get(round);
                String key = h.media != null ? h.media : h.thumb;
                if (seen.add(key)) out.add(h.at(out.size()));
            }
        }
        return out;
    }

    private static List<Hit> page(Http http, Result r, boolean videos, List<String> terms) {
        List<Hit> out = new ArrayList<>();
        try {
            byte[] head = http.prefix(r.url, 400 * 1024);
            String raw = new String(head, StandardCharsets.UTF_8);
            Document doc = Jsoup.parse(raw, r.url);
            String title = doc.title().trim().isEmpty() ? r.title : doc.title().trim();
            String cover = meta(doc, "meta[property=og:image], meta[name=twitter:image], meta[property=og:image:url]");
            if (videos) {
                videos(doc, r.url, title, cover, out);
                jsonLd(doc, title, out);
                rawYoutube(raw, title, out);
            }
            else images(doc, r.url, title, cover, out, terms);
        } catch (Exception ignored) {
        }
        return out;
    }

    private static void images(Document doc, String page, String title, String cover, List<Hit> out, List<String> terms) {
        Set<String> seen = new HashSet<>();
        if (good(cover) && seen.add(cover)) out.add(hit(page, title, cover, cover, null));
        for (Element img : doc.select("article img, main img, figure img, .content img, .post img, .entry img, img")) {
            if (out.size() >= PER_PAGE) break;
            String src = best(img);
            if (!good(src) || !seen.add(src)) continue;
            int w = number(img.attr("width"));
            int h = number(img.attr("height"));
            if (w > 0 && w < 200 || h > 0 && h < 120) continue;
            if (w == 0 && img.closest("article, main, figure, .content, .post, .entry") == null) continue;
            String alt = img.attr("alt").trim();
            Element fig = img.closest("figure");
            String caption = fig == null ? "" : fig.text();
            if (!mentions(alt + " " + caption + " " + src, terms)) continue;
            out.add(hit(page, alt.length() > 8 ? alt : title, src, src, null));
        }
    }

    private static void videos(Document doc, String page, String title, String cover, List<Hit> out) {
        Set<String> seen = new HashSet<>();
        List<String> sources = new ArrayList<>();
        for (Element f : doc.select("iframe[src], iframe[data-src], a[href*=youtube.com/watch], a[href*=youtu.be/]")) {
            String s = f.hasAttr("href") ? f.absUrl("href") : f.absUrl(f.hasAttr("src") ? "src" : "data-src");
            if (!s.isEmpty()) sources.add(s);
        }
        String og = meta(doc, "meta[property=og:video], meta[property=og:video:url], meta[property=og:video:secure_url]");
        if (og != null) sources.add(0, og);
        for (String s : sources) {
            if (out.size() >= PER_PAGE) break;
            Matcher m = YOUTUBE.matcher(s);
            if (m.find()) {
                String id = m.group(1);
                String watch = "https://www.youtube.com/watch?v=" + id;
                if (seen.add(watch)) out.add(hit(watch, title, "https://i.ytimg.com/vi/" + id + "/hqdefault.jpg", watch, null));
                continue;
            }
            m = VIMEO.matcher(s);
            if (m.find() && good(cover)) {
                String id = m.group(1) != null ? m.group(1) : m.group(2);
                String watch = "https://vimeo.com/" + id;
                if (seen.add(watch)) out.add(hit(watch, title, cover, watch, null));
                continue;
            }
            m = PEERTUBE.matcher(s);
            if (m.find() && good(cover)) {
                String watch = m.group(1) + "/videos/watch/" + m.group(2);
                if (seen.add(watch)) out.add(hit(watch, title, cover, watch, null));
            }
        }
        for (Element v : doc.select("video")) {
            if (out.size() >= PER_PAGE) break;
            String poster = v.absUrl("poster");
            String thumb = good(poster) ? poster : cover;
            if (!good(thumb)) continue;
            String src = v.absUrl("src");
            if (src.isEmpty()) {
                Element s = v.selectFirst("source[src]");
                if (s != null) src = s.absUrl("src");
            }
            String key = src.isEmpty() ? page + "#" + thumb : src;
            if (seen.add(key)) out.add(hit(page, title, thumb, key, null));
        }
    }

    private static Hit videoPage(Result r) {
        String u = r.url == null ? "" : r.url;
        Matcher m = YOUTUBE.matcher(u);
        if (m.find()) {
            String id = m.group(1);
            String watch = "https://www.youtube.com/watch?v=" + id;
            return hit(watch, r.title, "https://i.ytimg.com/vi/" + id + "/hqdefault.jpg", watch, null);
        }
        m = DAILYMOTION.matcher(u);
        if (m.find()) {
            String id = m.group(1) != null ? m.group(1) : m.group(2);
            String watch = "https://www.dailymotion.com/video/" + id;
            return hit(watch, r.title, "https://www.dailymotion.com/thumbnail/video/" + id, watch, null);
        }
        if (r.thumb != null && good(r.thumb) && (VIMEO.matcher(u).find() || TIKTOK.matcher(u).find())) {
            return hit(u, r.title, r.thumb, u, null);
        }
        return null;
    }

    private static void rawYoutube(String raw, String title, List<Hit> out) {
        Set<String> have = new HashSet<>();
        for (Hit h : out) have.add(h.media);
        Matcher m = YOUTUBE.matcher(raw.replace("\\/", "/"));
        while (m.find() && out.size() < PER_PAGE) {
            String id = m.group(1);
            String watch = "https://www.youtube.com/watch?v=" + id;
            if (have.add(watch)) out.add(hit(watch, title, "https://i.ytimg.com/vi/" + id + "/hqdefault.jpg", watch, null));
        }
    }

    private static void jsonLd(Document doc, String title, List<Hit> out) {
        Set<String> have = new HashSet<>();
        for (Hit h : out) have.add(h.media);
        for (Element sc : doc.select("script[type=application/ld+json]")) {
            if (out.size() >= PER_PAGE) return;
            Object root;
            try {
                root = com.grack.nanojson.JsonParser.any().from(sc.data());
            } catch (com.grack.nanojson.JsonParserException e) {
                continue;
            }
            List<com.grack.nanojson.JsonObject> found = new ArrayList<>();
            walk(root, found, 0);
            for (com.grack.nanojson.JsonObject v : found) {
                if (out.size() >= PER_PAGE) return;
                String thumb = first(v.get("thumbnailUrl"));
                if (thumb == null) thumb = first(v.get("thumbnail"));
                String embed = first(v.get("embedUrl"));
                String content = first(v.get("contentUrl"));
                String media = content != null ? content : embed;
                if (media == null || !good(thumb)) continue;
                Matcher m = YOUTUBE.matcher(media);
                String page = m.find() ? "https://www.youtube.com/watch?v=" + m.group(1) : doc.location();
                String key = page.contains("youtube.com") ? page : media;
                if (!have.add(key)) continue;
                String name = first(v.get("name"));
                out.add(hit(page, name != null && name.length() > 3 ? name : title, thumb, key, null));
            }
        }
    }

    private static void walk(Object o, List<com.grack.nanojson.JsonObject> found, int depth) {
        if (depth > 6 || found.size() > 8) return;
        if (o instanceof com.grack.nanojson.JsonObject) {
            com.grack.nanojson.JsonObject j = (com.grack.nanojson.JsonObject) o;
            Object type = j.get("@type");
            if (type != null && String.valueOf(type).contains("VideoObject")) found.add(j);
            for (Object v : j.values()) walk(v, found, depth + 1);
        } else if (o instanceof com.grack.nanojson.JsonArray) {
            for (Object v : (com.grack.nanojson.JsonArray) o) walk(v, found, depth + 1);
        }
    }

    private static String first(Object o) {
        if (o instanceof String) return ((String) o).isEmpty() ? null : (String) o;
        if (o instanceof com.grack.nanojson.JsonArray && !((com.grack.nanojson.JsonArray) o).isEmpty()) return first(((com.grack.nanojson.JsonArray) o).get(0));
        if (o instanceof com.grack.nanojson.JsonObject) return first(((com.grack.nanojson.JsonObject) o).get("url"));
        return null;
    }

    private static boolean mentions(String text, List<String> terms) {
        if (terms.isEmpty()) return true;
        String hay = Ranker.fold(text);
        for (String t : terms) if (hay.contains(t)) return true;
        return false;
    }

    private static Hit hit(String page, String title, String thumb, String media, String duration) {
        return new Hit(ID, 0, page, title, null, null, thumb, media, duration);
    }

    private static String meta(Document doc, String css) {
        Element m = doc.selectFirst(css);
        if (m == null) return null;
        String v = m.absUrl("content");
        return v.isEmpty() ? null : v;
    }

    private static String best(Element img) {
        String srcset = img.hasAttr("srcset") ? img.attr("srcset") : img.attr("data-srcset");
        if (!srcset.isEmpty()) {
            String pick = null;
            int bestW = 0;
            for (String part : srcset.split(",")) {
                String[] bits = part.trim().split("\\s+");
                if (bits.length == 0 || bits[0].isEmpty()) continue;
                int w = bits.length > 1 && bits[1].endsWith("w") ? number(bits[1].substring(0, bits[1].length() - 1)) : 1;
                if (w >= bestW && w <= 1200) {
                    bestW = w;
                    pick = bits[0];
                }
            }
            if (pick != null) {
                String abs = resolve(img.baseUri(), pick);
                if (abs != null) return abs;
            }
        }
        for (String attr : new String[] {"data-src", "data-lazy-src", "data-original", "src"}) {
            String v = img.absUrl(attr);
            if (!v.isEmpty() && !v.startsWith("data:")) return v;
        }
        return null;
    }

    private static String resolve(String base, String rel) {
        try {
            return java.net.URI.create(base).resolve(rel.replace(" ", "%20")).toString();
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static boolean good(String url) {
        if (url == null || !url.startsWith("https://")) return false;
        String path = url.toLowerCase(Locale.ROOT).replaceFirst("\\?.*$", "");
        if (path.endsWith(".svg") || path.endsWith(".ico")) return false;
        return !JUNK.matcher(path).find();
    }

    private static int number(String s) {
        try {
            return Integer.parseInt(s.trim().replace("px", ""));
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
