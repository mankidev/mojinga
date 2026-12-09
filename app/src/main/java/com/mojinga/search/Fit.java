package com.mojinga.search;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class Fit {
    private static final int MIN_ITEMS = 10;
    private static final int MAX_ITEMS = 150;
    private static final int MAX_KEPT = 3000;
    private static final Map<String, Double> seen = new ConcurrentHashMap<>();

    private Fit() {
    }

    public static List<String> topic(String query) {
        List<String> out = new ArrayList<>();
        for (String t : Ops.parse(query).terms) if (!Ranker.adultQueryWord(t)) out.add(t);
        return out;
    }

    public static void note(String url, List<String> topic, org.jsoup.nodes.Document doc) {
        if (topic.isEmpty() || url == null || doc == null) return;
        double v = measure(doc, url, topic);
        if (v < 0) return;
        if (seen.size() > MAX_KEPT) seen.clear();
        seen.put(key(topic, url), v);
    }

    public static double of(List<String> topic, String url) {
        if (topic.isEmpty() || url == null) return -1;
        Double v = seen.get(key(topic, url));
        return v == null ? -1 : v;
    }

    public static double factor(double fit) {
        if (fit < 0) return 1;
        return 0.55 + 1.3 * Math.min(fit, 0.5);
    }

    private static String key(List<String> topic, String url) {
        return String.join(" ", topic) + "\n" + Sites.key(url);
    }

    static double measure(org.jsoup.nodes.Document doc, String url, List<String> topic) {
        List<String> items = items(doc, url);
        if (items.size() < MIN_ITEMS) return -1;
        boolean wide = false;
        for (String t : topic) if (LexData.NEAR_KEY.has(t)) wide = true;
        int hit = 0;
        for (String s : items) if (matches(s, topic, wide)) hit++;
        return hit / (double) items.size();
    }

    static List<String> items(org.jsoup.nodes.Document doc, String url) {
        String self = Sites.host(url);
        String base = self == null ? "" : Ranker.siteKey(self);
        String path = path(url);
        List<String[]> links = new ArrayList<>();
        Map<String, Integer> firsts = new java.util.HashMap<>();
        for (org.jsoup.nodes.Element a : doc.select("a[href]")) {
            String href = a.absUrl("href");
            String h = Sites.host(href);
            String p = path(href);
            if (h == null || !Ranker.siteKey(h).equals(base) || p.equals(path) || p.equals("/")) continue;
            String text = a.attr("title");
            if (text.isEmpty()) text = a.attr("aria-label");
            if (text.isEmpty()) text = a.text();
            if (text.isEmpty()) {
                org.jsoup.nodes.Element img = a.selectFirst("img[alt]");
                if (img != null) text = img.attr("alt");
            }
            String[] seg = p.substring(1).split("/");
            links.add(new String[] {seg.length + "", seg[0], text});
            firsts.merge(seg[0], 1, Integer::sum);
        }
        Map<String, Set<String>> groups = new java.util.HashMap<>();
        for (String[] l : links) {
            String shape = l[0] + ":" + (firsts.get(l[1]) >= 3 ? l[1] : "*");
            add(groups.computeIfAbsent(shape, k -> new LinkedHashSet<>()), l[2]);
        }
        Set<String> best = new LinkedHashSet<>();
        for (Set<String> g : groups.values()) if (g.size() > best.size()) best = g;
        List<String> out = new ArrayList<>(best);
        return out.size() > MAX_ITEMS ? out.subList(0, MAX_ITEMS) : out;
    }

    private static void add(Set<String> out, String text) {
        String f = Ranker.fold(text).replaceAll("\\s+", " ").trim();
        if (f.length() < 8 || f.length() > 200 || f.split(" ").length < 2) return;
        out.add(f);
    }

    private static boolean matches(String text, List<String> topic, boolean wide) {
        String flat = " " + text.replaceAll("[^\\p{L}\\p{N}]+", " ") + " ";
        for (String n : topic) if (flat.contains(" " + n)) return true;
        return wide && LexData.NEAR.find(flat);
    }

    private static String path(String url) {
        int s = url.indexOf("//");
        int p = s < 0 ? -1 : url.indexOf('/', s + 2);
        if (p < 0) return "/";
        String out = url.substring(p).replaceFirst("[?#].*$", "");
        return out.endsWith("/") && out.length() > 1 ? out.substring(0, out.length() - 1) : out;
    }
}
