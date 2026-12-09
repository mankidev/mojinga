package com.mojinga.search;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

public final class Taste {
    public static volatile Taste active;

    public static final String FMT = "fmt:";
    public static final double OPEN = 1;
    public static final double STAY = 1;
    public static final double QUERY = 2;
    public static final long STAY_MS = 30_000;
    private static final int MAX = 80;
    private static final int TITLE_WORDS = 6;
    private static final java.util.Set<String> GENERIC = java.util.Set.of("video", "videos", "free", "full", "new", "best",
            "hot", "watch", "tube", "online", "movie", "movies", "clip", "clips", "image", "images", "photo", "photos", "pics",
            "gallery", "hd", "4k", "1080p", "720p", "mp4", "com", "net", "org", "www", "html", "page", "part",
            "and", "the", "with", "for", "from", "this", "that", "her", "his", "you", "your", "she", "who", "gets", "get",
            "ile", "icin", "bir", "izle", "resim", "resimleri", "videolari", "ucretsiz");
    private static final double HALF_LIFE_MS = 14.0 * 24 * 3600 * 1000;
    private static final double FLOOR = 0;
    private static final double CEIL = 30;
    private static final double MIN_TOP = 0.75;
    private static final int MAX_LIFT = 3;

    private static final Pattern[] FORMATS = {
            Pattern.compile("\\b(story|stories|fiction|chapters?|hikaye|hikayeler|literotica|novel|caption(s|ed)?|tales?)\\b"),
            Pattern.compile("\\b(art|artist|artwork|drawings?|illustrations?|comics?|doujin\\w*|manga|deviantart|pixiv|hentai foundry|gallery|fanart)\\b"),
            Pattern.compile("\\b(3d|blender|sfm|render(s|ed)?|cgi|animation|animated)\\b"),
            Pattern.compile("\\b(video|videos|tube|watch|clips?|movies?|vids?|stream(ing)?|cams?)\\b"),
    };
    private static final String[] FORMAT_KEYS = {"story", "art", "3d", "video"};

    private static final long SEEN_MS = 30L * 24 * 3600 * 1000;
    private static final int MAX_SEEN = 600;

    private final Map<String, double[]> w = new HashMap<>();
    private final Map<Long, Long> seen = new HashMap<>();
    private final Map<Long, double[]> liked = new HashMap<>();
    private long salt = new java.security.SecureRandom().nextLong();
    private boolean dirty;

    public synchronized void saw(String host, long now) {
        if (host == null || host.isEmpty()) return;
        seen.put(hash(host), now);
        seen.values().removeIf(at -> now - at > SEEN_MS);
        while (seen.size() > MAX_SEEN) {
            Long old = null;
            long oa = Long.MAX_VALUE;
            for (Map.Entry<Long, Long> e : seen.entrySet()) {
                if (e.getValue() < oa) {
                    oa = e.getValue();
                    old = e.getKey();
                }
            }
            seen.remove(old);
        }
        dirty = true;
    }

    public synchronized void endorse(Collection<String> roots, long now) {
        for (String r : roots) {
            long h = hash(r);
            double[] e = liked.get(h);
            double v = e == null ? 0 : decayed(e, now);
            liked.put(h, new double[] {Math.min(CEIL, v + 1), now});
        }
        liked.values().removeIf(e -> decayed(e, now) < 0.3);
        while (liked.size() > MAX_SEEN) {
            Long low = null;
            double lv = Double.MAX_VALUE;
            for (Map.Entry<Long, double[]> e : liked.entrySet()) {
                double v = decayed(e.getValue(), now);
                if (v < lv) {
                    lv = v;
                    low = e.getKey();
                }
            }
            liked.remove(low);
        }
        dirty = true;
    }

    synchronized int likedLift(String root, long now) {
        double[] e = liked.get(hash(root));
        if (e == null) return 0;
        double v = decayed(e, now);
        return v >= 3 ? 2 : v >= 0.8 ? 1 : 0;
    }

    public synchronized boolean seen(String host, long now) {
        if (host == null) return false;
        Long at = seen.get(hash(host));
        return at != null && now - at <= SEEN_MS;
    }

    private long hash(String host) {
        String h = host.toLowerCase(java.util.Locale.ROOT).replaceFirst("^(www|m)\\.", "");
        long x = 0xcbf29ce484222325L ^ salt;
        for (int i = 0; i < h.length(); i++) {
            x ^= h.charAt(i);
            x *= 0x100000001b3L;
        }
        return x;
    }

    public synchronized void credit(Collection<String> keys, double amount, long now) {
        for (String k : keys) {
            if (k == null || k.isEmpty()) continue;
            double[] e = w.get(k);
            double v = e == null ? 0 : decayed(e, now);
            v = Math.max(FLOOR, Math.min(CEIL, v + amount));
            w.put(k, new double[] {v, now});
        }
        trim(now);
        dirty = true;
    }

    public synchronized double weight(String key, long now) {
        double[] e = w.get(key);
        return e == null ? 0 : decayed(e, now);
    }

    public synchronized List<String> top(int n, boolean formats, long now) {
        List<String> keys = new ArrayList<>();
        for (String k : w.keySet()) {
            if (k.startsWith(FMT) != formats) continue;
            if (decayed(w.get(k), now) >= MIN_TOP) keys.add(k);
        }
        keys.sort((a, b) -> Double.compare(decayed(w.get(b), now), decayed(w.get(a), now)));
        return keys.size() > n ? new ArrayList<>(keys.subList(0, n)) : keys;
    }

    public synchronized Set<String> known() {
        Set<String> out = new LinkedHashSet<>();
        for (String k : w.keySet()) if (!k.startsWith(FMT)) out.add(k);
        return out;
    }

    public synchronized boolean empty() {
        return w.isEmpty() && seen.isEmpty() && liked.isEmpty();
    }

    public synchronized void clear() {
        w.clear();
        seen.clear();
        liked.clear();
        salt = new java.security.SecureRandom().nextLong();
        dirty = true;
    }

    public synchronized boolean takeDirty() {
        boolean d = dirty;
        dirty = false;
        return d;
    }

    double affinity(String title, String snippet, String url, long now) {
        String text = padded(title + " " + snippet + " " + url);
        double best;
        double sum = 0;
        double fmt = 0;
        synchronized (this) {
            best = 0;
            for (double[] e : w.values()) best = Math.max(best, decayed(e, now));
            if (best <= 0) return 0;
            for (Map.Entry<String, double[]> e : w.entrySet()) {
                String k = e.getKey();
                if (k.startsWith(FMT)) continue;
                if (text.contains(" " + k + " ")) sum += decayed(e.getValue(), now) / best;
            }
            for (String f : formats(title + " " + url)) {
                double[] e = w.get(FMT + f);
                if (e != null) fmt += decayed(e, now) / best;
            }
        }
        double v = Math.min(1, sum) * 0.75 + Math.min(1, fmt) * 0.25;
        return Math.max(0, Math.min(1, v));
    }

    int lift(Result r, long now) {
        double a = affinity(r.title, r.snippet == null ? "" : r.snippet, r.url, now);
        return (int) Math.round(a * MAX_LIFT) + likedLift(Outlinks.root(r.host), now);
    }

    public static List<String> formats(String text) {
        String t = Ranker.fold(text).replaceAll("[^\\p{L}\\p{N}]+", " ");
        List<String> out = new ArrayList<>();
        for (int i = 0; i < FORMATS.length; i++) if (FORMATS[i].matcher(t).find()) out.add(FORMAT_KEYS[i]);
        return out;
    }

    public static List<String> keysOf(String title, String snippet, String url, Collection<String> vocab) {
        String text = padded(title + " " + snippet + " " + url);
        List<String> out = new ArrayList<>();
        for (String v : vocab) {
            String k = tag(v);
            if (k.length() >= 3 && !out.contains(k) && text.contains(" " + k + " ")) out.add(k);
        }
        for (String f : formats(title + " " + url)) out.add(FMT + f);
        return out;
    }

    public static List<String> queryKeys(String query) {
        List<String> words = words(query, 8);
        List<String> out = new ArrayList<>();
        if (words.size() >= 2) out.add(String.join(" ", words));
        out.addAll(words);
        return out;
    }

    public static List<String> titleKeys(String title) {
        return words(title, TITLE_WORDS);
    }

    private static List<String> words(String text, int max) {
        List<String> out = new ArrayList<>();
        if (text == null) return out;
        for (String w : Ranker.fold(text).split("[^\\p{L}\\p{N}]+")) {
            if (out.size() >= max) break;
            if (w.length() < 3 || w.matches("\\d+") || GENERIC.contains(w) || out.contains(w)) continue;
            if (Ranker.adultQueryWord(w) || Job.plainWord(w) || Job.tagUi(w)) continue;
            out.add(w);
        }
        return out;
    }

    public static String tag(String raw) {
        return Ranker.fold(raw).replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
    }

    private static String padded(String s) {
        return " " + Ranker.fold(s).replaceAll("[^\\p{L}\\p{N}]+", " ") + " ";
    }

    private static double decayed(double[] e, long now) {
        double age = Math.max(0, now - e[1]);
        return e[0] * Math.pow(0.5, age / HALF_LIFE_MS);
    }

    private void trim(long now) {
        w.values().removeIf(e -> Math.abs(decayed(e, now)) < 0.05);
        while (w.size() > MAX) {
            String low = null;
            double lv = Double.MAX_VALUE;
            for (Map.Entry<String, double[]> e : w.entrySet()) {
                double v = Math.abs(decayed(e.getValue(), now));
                if (v < lv) {
                    lv = v;
                    low = e.getKey();
                }
            }
            w.remove(low);
        }
    }

    public synchronized String save() {
        StringBuilder b = new StringBuilder("#salt\t").append(salt).append('\n');
        for (Map.Entry<Long, double[]> e : liked.entrySet()) {
            b.append("#liked\t").append(e.getKey()).append('\t').append(e.getValue()[0]).append('\t').append((long) e.getValue()[1]).append('\n');
        }
        for (Map.Entry<Long, Long> e : seen.entrySet()) b.append("#seen\t").append(e.getKey()).append('\t').append(e.getValue()).append('\n');
        for (Map.Entry<String, double[]> e : w.entrySet()) {
            b.append(e.getKey().replace('\t', ' ').replace('\n', ' ')).append('\t')
                    .append(e.getValue()[0]).append('\t').append((long) e.getValue()[1]).append('\n');
        }
        return b.toString();
    }

    public static Taste load(String text) {
        Taste t = new Taste();
        if (text == null) return t;
        for (String line : text.split("\n")) {
            String[] p = line.split("\t");
            try {
                if (p.length == 2 && p[0].equals("#salt")) {
                    t.salt = Long.parseLong(p[1]);
                    continue;
                }
                if (p.length == 4 && p[0].equals("#liked")) {
                    t.liked.put(Long.parseLong(p[1]), new double[] {Double.parseDouble(p[2]), Long.parseLong(p[3])});
                    continue;
                }
                if (p.length == 3 && p[0].equals("#seen")) {
                    t.seen.put(Long.parseLong(p[1]), Long.parseLong(p[2]));
                    continue;
                }
                if (p.length != 3 || p[0].startsWith("#")) continue;
                t.w.put(p[0], new double[] {Double.parseDouble(p[1]), Long.parseLong(p[2])});
            } catch (NumberFormatException ignored) {
            }
        }
        return t;
    }
}
