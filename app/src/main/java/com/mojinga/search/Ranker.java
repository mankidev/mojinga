package com.mojinga.search;

import com.mojinga.engine.Engine;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class Ranker {
    private static final double POSITION_DAMP = 8;
    private static final int PER_HOST = 2;
    private static final int MAX_LIFT = 4;
    private static final java.util.regex.Pattern DEAD = java.util.regex.Pattern.compile(
            "(?i)(page not found|404 not found|^404\\b|sayfa bulunamad|bulunamadı \\| 404|お探しのページは見つかりませんでした|ページが見つかりません)");
    private static final Set<String> LANG_SUB = Set.of("de", "fr", "es", "it", "nl", "pt", "ru", "pl", "id", "el", "ja", "ko",
            "zh", "ar", "cs", "sv", "da", "fi", "no", "nb", "hu", "ro", "uk", "vi", "th", "he", "fa", "hi", "ms", "bg", "sk", "hr",
            "sr", "sl", "lt", "lv", "et", "tr");
    private static final Set<String> PATH_LANG_SKIP = Set.of("id", "no", "hi", "ms", "et", "th", "he", "uk", "hr", "it");
    private static final java.util.regex.Pattern LANG_PATH = java.util.regex.Pattern.compile("^https?://[^/]+/([a-z]{2})(?:[-_][a-z]{2})?(?:/|$|[?#])");
    private static final java.util.regex.Pattern URL_TITLE = java.util.regex.Pattern.compile("^(https?://|www\\.)\\S+$");
    private static final java.util.regex.Pattern ADULT_OFF = java.util.regex.Pattern.compile(
            "addict|therap|counsel|recover|treat|rehab|nofap|compulsive|problematic|clinic|psycholog|psychiatr");
    private static final java.util.regex.Pattern MIRROR = java.util.regex.Pattern.compile("^xh[a-z0-9]*$");
    private static final String MIRROR_KEY = "xh.mirror";
    private static final Set<String> ADULT_SPAM_HOSTS = Set.of("telegra.ph", "graph.org");
    private static volatile Lex.Hashes adultSites = new Lex.Hashes(new long[0]);

    public static void loadAdultSites(java.io.InputStream in) throws java.io.IOException {
        long[] out = new long[1024];
        int n = 0;
        try (java.io.DataInputStream d = new java.io.DataInputStream(new java.io.BufferedInputStream(in))) {
            while (true) {
                long v;
                try {
                    v = d.readLong();
                } catch (java.io.EOFException end) {
                    break;
                }
                if (n == out.length) out = java.util.Arrays.copyOf(out, n * 2);
                out[n++] = v;
            }
        }
        adultSites = new Lex.Hashes(java.util.Arrays.copyOf(out, n));
    }

    static boolean adultSite(String host) {
        if (host == null) return false;
        String h = host.toLowerCase(java.util.Locale.ROOT);
        Lex.Hashes set = adultSites;
        while (true) {
            if (set.contains(h)) return true;
            int dot = h.indexOf('.');
            if (dot < 0 || h.indexOf('.', dot + 1) < 0) return false;
            h = h.substring(dot + 1);
        }
    }

    private static final Set<String> WEAK_INDEX = Set.of("brave", "mojeek", "mwmbl");
    private static final Set<String> LANG_JUDGES = Set.of("google", "bing", "ddg", "yandex");
    private static final java.util.regex.Pattern FARM_PATH = java.util.regex.Pattern.compile("^/(story|listings?|post|blog)\\d{5,}(/|$)");
    private static final java.util.regex.Pattern FARM_LABEL = java.util.regex.Pattern.compile("^[a-z]{4,}\\d{3,}$");
    private static final Set<String> GENERIC = Set.of("https", "http", "html", "official", "home", "page", "site",
            "website", "resmi", "sayfa", "sayfasi", "with", "from", "that", "this", "your", "daha", "fazlasi", "veya",
            "read", "more", "followers", "following", "follower", "photos", "videos", "views", "subscribers", "posts", "reels",
            "takipci", "takip", "abone", "goruntulenme", "gonderi", "profile", "profil", "channel", "kanal",
            "discover", "friends", "likes", "comments", "instagram", "twitch", "youtube", "facebook", "twitter", "tiktok",
            "reddit", "steam", "threads", "linkedin", "pinterest", "about", "available", "database", "here", "there", "these",
            "those", "have", "than", "into", "over", "just", "only", "also", "some", "such", "when", "where", "which", "them",
            "they", "were", "been", "each", "week", "month", "year", "today");
    private static final int TOPIC_WORDS = 8;

    public static volatile String lastTopic;
    public static volatile List<String> lastTopicWords;
    public static volatile boolean topics = true;
    private static final Set<String> STOP = new HashSet<>(java.util.Arrays.asList(
            "the", "a", "an", "of", "to", "in", "for", "and", "or", "on", "is", "how", "what",
            "ve", "bir", "bu", "ile", "için", "icin", "nasıl", "nasil", "ne", "nedir", "mi", "mı"));

    private final Map<String, Engine> engines = new HashMap<>();

    private static final List<String> ENGINE_ORDER = java.util.Arrays.asList(
            "direct", "google", "bing", "yandex", "yep", "ddg", "mojeek", "brave", "marginalia", "mwmbl", "awesome", "index", "links", "insite");

    private static final java.util.Set<String> WEAK_ENGINES = new java.util.HashSet<>(java.util.Arrays.asList("marginalia", "mwmbl", "index"));
    private static final int WEAK_OFFSET = 8;

    private static long slot(Result r) {
        long best = Long.MAX_VALUE;
        for (Map.Entry<String, Integer> e : r.found.entrySet()) {
            int at = ENGINE_ORDER.indexOf(e.getKey());
            if (at < 0) at = ENGINE_ORDER.size();
            int pos = Math.max(0, e.getValue()) + (WEAK_ENGINES.contains(e.getKey()) ? WEAK_OFFSET : 0);
            long key = (long) pos * 64 + at;
            if (key < best) best = key;
        }
        return best;
    }

    private static double ruleOf(Rules rules, Result r) {
        return rules == null ? 1 : rules.factor(r.host);
    }

    public Ranker(Collection<Engine> list) {
        for (Engine e : list) engines.put(e.id, e);
    }

    public List<Result> merge(Collection<List<Hit>> batches) {
        Map<String, Result> byKey = new LinkedHashMap<>();
        for (List<Hit> batch : batches) {
            for (Hit h : batch) {
                String k = Sites.key(h.url);
                Result r = byKey.get(k);
                if (r == null) {
                    r = new Result(h);
                    byKey.put(k, r);
                }
                r.absorb(h);
            }
        }
        List<Result> out = new ArrayList<>(byKey.values());
        for (Result r : out) r.kind = Sites.classify(r.url, r.title);
        return out;
    }

    public interface Rules {
        double factor(String host);
    }

    public List<Result> rank(Query q, List<Result> results, double indie) {
        return rank(q, results, indie, null);
    }

    public List<Result> rank(Query q, List<Result> results, double indie, Rules rules) {
        return rank(q, results, indie, rules, false);
    }

    public List<Result> rank(Query q, List<Result> results, double indie, Rules rules, boolean mainstreamLive) {
        return rank(q, results, indie, rules, mainstreamLive, null);
    }

    public List<Result> rank(Query q, List<Result> results, double indie, Rules rules, boolean mainstreamLive, Map<String, Integer> dug) {
        double s = Math.max(0, Math.min(1, indie));
        Ops ops = Ops.parse(q.text);
        List<String> texts = new ArrayList<>();
        for (Result r : results) texts.add(r.title + " " + r.snippet + " " + r.url);
        List<String> terms = correct(ops.terms, texts);
        String whole = String.join(" ", terms);
        List<Result> pool = new ArrayList<>();
        List<Double> rules0 = new ArrayList<>();
        boolean adultQuery = false;
        List<String> topicTerms = new ArrayList<>();
        boolean genre = false;
        for (String t : terms) {
            if (LexData.QUERY.has(t)) adultQuery = true;
            else topicTerms.add(t);
            if (LexData.GENRE_KEY.has(t)) genre = true;
        }
        for (Result r : results) {
            double rule = rules == null ? 1 : rules.factor(r.host);
            if (rule <= 0) continue;
            double cover = coverage(r, terms);
            if (!r.found.containsKey(com.mojinga.engine.SmallWeb.ID) && (cover == 0 || terms.size() >= 2 && cover < 0.34)) continue;
            if (!ops.accepts(r.title, r.snippet, r.url, r.host)) continue;
            if (farm(r) || DEAD.matcher(r.title).find() || URL_TITLE.matcher(r.title.trim()).find()) continue;
            if (adultQuery && !adultSite(r.host) && !LexData.SIGN.find(fold(r.title + " " + r.snippet + " " + r.url))) continue;
            if (adultQuery && !topicTerms.isEmpty() && coverage(r, topicTerms) == 0) continue;
            if (genre && !genreOk(r)) continue;
            pool.add(r);
            rules0.add(rule);
        }
        Map<String, Double> idf = new HashMap<>();
        for (String t : terms) {
            int df = 0;
            for (Result r : pool) if (t.length() <= 3 ? word(fold(r.title + " " + r.snippet), t) : fold(r.title + " " + r.snippet).contains(t)) df++;
            idf.put(t, Math.log(1 + (pool.size() - df + 0.5) / (df + 0.5)));
        }
        List<Result> kept = new ArrayList<>();
        for (int i = 0; i < pool.size(); i++) {
            Result r = pool.get(i);
            double rel = relevance(r, terms, idf, whole);
            r.score = score(r, rel, s, mainstreamLive) * rules0.get(i);
            if (adultQuery) r.score *= Fit.factor(Fit.of(topicTerms, r.url));
            kept.add(r);
        }
        List<String> topicWords = topic(kept, terms);
        boolean trQuery = q.turkish();
        String name = squash(String.join("", terms));
        String site = navSite(kept, terms, name);
        if (site != null) {
            StringBuilder own = new StringBuilder();
            for (Result r : kept) {
                if (!label(r.host).equals(name)) continue;
                own.append(r.title).append(' ').append(r.snippet).append(' ');
            }
            if (Lang.detect(own.toString()).equals("tr")) trQuery = true;
            if (terms.size() == 1 && topicWords != null && siteFamilies(kept, name) >= 2) {
                kept.removeIf(r -> !label(r.host).equals(name) && !aboutSite(r, site, name, topicWords));
            }
        }
        if (s >= 0.95) kept.removeIf(r -> r.kind == Sites.Kind.SEO || r.kind == Sites.Kind.PLATFORM);
        Map<Result, Integer> lifts = new HashMap<>();
        Set<Result> seenBefore = new HashSet<>();
        Set<Result> suspects = new HashSet<>();
        Taste taste = Taste.active;
        boolean tasted = taste != null && !taste.empty() || dug != null && !dug.isEmpty();
        {
            long now = System.currentTimeMillis();
            for (Result r : kept) {
                if (!adultQuery && !adultLooking(r)) continue;
                if (suspect(r.host)) suspects.add(r);
                if (!tasted) continue;
                int l = taste == null ? 0 : taste.lift(r, now);
                Integer d = dug == null ? null : dug.get(Outlinks.root(r.host));
                if (d != null) l += Math.min(d + 1, 3);
                l = Math.min(l, MAX_LIFT);
                if (l != 0) lifts.put(r, l);
                if (taste != null && taste.seen(r.host, now)) seenBefore.add(r);
            }
        }
        kept.sort((a, b) -> {
            double ra = ruleOf(rules, a), rb = ruleOf(rules, b);
            int ga = ra > 1 ? 0 : ra < 1 ? 2 : 1, gb = rb > 1 ? 0 : rb < 1 ? 2 : 1;
            if (ga != gb) return Integer.compare(ga, gb);
            int ta = suspects.contains(a) ? 2 : seenBefore.contains(a) ? 1 : 0;
            int tb = suspects.contains(b) ? 2 : seenBefore.contains(b) ? 1 : 0;
            if (ta != tb) return Integer.compare(ta, tb);
            return Long.compare(slot(a) - 64L * lifts.getOrDefault(a, 0), slot(b) - 64L * lifts.getOrDefault(b, 0));
        });
        List<Result> strong = new ArrayList<>();
        List<Result> weak = new ArrayList<>();
        String mainLang = mainLang(kept);
        int adultCount = 0;
        for (Result r : kept) if (adultLooking(r)) adultCount++;
        boolean adultContext = adultQuery || adultCount * 4 >= kept.size();
        if (adultContext) kept.removeIf(r -> !adultSite(r.host) && ADULT_OFF.matcher(fold(r.title + " " + r.snippet)).find());
        if ((adultQuery || adultCount * 2 >= kept.size()) && terms.size() >= 2) {
            kept.removeIf(r -> coverage(r, terms) < 1 && !adultSite(r.host)
                    && !LexData.SIGN.find(fold(r.title + " " + r.snippet + " " + r.url)));
        }
        Set<String> titled = new HashSet<>();
        java.util.function.Predicate<String> bad = danger;
        for (Result r : kept) {
            if (bad != null && r.host != null && bad.test(r.host)) continue;
            if (foreign(r, mainLang) && r.found.size() < 2) continue;
            if (adultContext && r.host != null && ADULT_SPAM_HOSTS.contains(r.host.replaceFirst("^www\\.", ""))) continue;
            if (adultContext && (borrowed(r) || !titled.add(siteKey(r.host) + "\n" + squash(fold(r.title))))) continue;
            String sub = langOf(r);
            boolean offLang = !trQuery && (sub != null || Lang.detect(r.title + " " + r.snippet).equals("tr"))
                    || trQuery && sub != null && !sub.equals("tr");
            boolean offAdult = !adultContext && adultLooking(r);
            (weakOnly(r) && !titled(r, terms) || foreign(r, mainLang) || offLang || offAdult ? weak : strong).add(r);
        }
        List<Result> out = spread(strong, squash(fold(whole)));
        out.addAll(weak);
        return out;
    }

    static boolean adultSet(String query, List<Result> results) {
        if (adultWords(query)) return true;
        int n = 0, adult = 0;
        for (Result r : results) {
            if (n++ >= 20) break;
            if (adultLooking(r)) adult++;
        }
        return n >= 4 && adult * 2 >= n;
    }

    static boolean adultQueryWord(String t) {
        return LexData.QUERY.has(t);
    }

    private static boolean genreOk(Result r) {
        return Lex.any(fold(r.title + " " + r.snippet + " " + r.url), LexData.GENRE, LexData.GENRE_SHORT);
    }

    public static boolean adultWords(String text) {
        for (String t : terms(text)) if (LexData.QUERY.has(t)) return true;
        return false;
    }

    private static double relevance(Result r, List<String> terms, Map<String, Double> idf, String whole) {
        if (terms.isEmpty()) return 1;
        String title = fold(r.title);
        String snippet = fold(r.snippet);
        String url = fold(r.url);
        String titleSq = squash(title);
        String snippetSq = squash(snippet);
        String urlSq = squash(url);
        double got = 0, max = 0;
        for (String t : terms) {
            double w = 0.25 + idf.get(t);
            max += w;
            double hit = 0;
            if (has(title, titleSq, t)) hit += 0.6;
            if (t.length() > 3 && snippet.contains(t)) hit += snippet.indexOf(t) != snippet.lastIndexOf(t) ? 0.3 : 0.22;
            else if (has(snippet, snippetSq, t)) hit += 0.22;
            if (has(url, urlSq, t)) hit += 0.1;
            got += w * Math.min(1, hit);
        }
        double rel = max == 0 ? 1 : got / max;
        if (terms.size() >= 2) {
            String flat = title.replaceAll("[^\\p{L}\\p{N}]+", " ");
            String flatSnippet = snippet.replaceAll("[^\\p{L}\\p{N}]+", " ");
            boolean phrasal = false;
            for (String t : terms) if (t.length() <= 3 && !t.chars().allMatch(Character::isDigit)) phrasal = true;
            if (flat.contains(whole)) rel = Math.min(1, rel * 1.2);
            else if (flatSnippet.contains(whole)) rel = Math.min(1, rel * 1.08);
            else if (phrasal && !urlSq.contains(squash(whole))) rel *= 0.7;
        }
        return rel;
    }

    private double score(Result r, double rel, double s, boolean mainstreamLive) {
        double base = 0;
        int independent = 0;
        boolean indieIndex = false;
        for (Map.Entry<String, Integer> f : r.found.entrySet()) {
            Engine e = engines.get(f.getKey());
            double w = e == null ? 0.5 : e.weight;
            base += w / (POSITION_DAMP + f.getValue());
            if (e != null && e.ownIndex) {
                independent++;
                if (!WEAK_INDEX.contains(e.id)) indieIndex = true;
            }
        }
        double agree = 1 + 0.35 * Math.max(0, independent - 1) + 0.15 * Math.max(0, r.found.size() - 1);
        double m = agree * (0.25 + 0.75 * rel);

        double pull = r.kind == Sites.Kind.SEO ? Math.min(1, s * 2) : s;
        m *= 1 - pull * (1 - penalty(r.kind));
        m *= 1 + s * bonus(r.kind);
        if (indieIndex) m *= 1 + 0.4 * s;
        boolean mainstream = r.found.containsKey("bing") || r.found.containsKey("ddg") || r.found.containsKey("google");
        if (mainstreamLive && !mainstream && indieIndex) m *= 1 + 0.3 * s;
        return base * m;
    }

    private static String navSite(List<Result> pool, List<String> terms, String name) {
        if (terms.isEmpty() || terms.size() > 2 || name.length() < 5) return null;
        for (Result r : pool) if (r.host != null && label(r.host).equals(name)) return r.host.replaceFirst("^www\\.", "");
        return null;
    }

    private static int siteFamilies(List<Result> pool, String name) {
        Set<String> fam = new HashSet<>();
        for (Result r : pool) {
            if (r.host == null || !label(r.host).equals(name)) continue;
            for (String id : r.found.keySet()) if (!WEAK_INDEX.contains(id)) fam.add(family(id));
        }
        return fam.size();
    }

    private static boolean aboutSite(Result r, String site, String name, List<String> topic) {
        if (fold(r.title + " " + r.snippet + " " + r.url).contains(site)) return true;
        Set<String> fam = new HashSet<>();
        for (String id : r.found.keySet()) if (!WEAK_INDEX.contains(id)) fam.add(family(id));
        if (fam.size() >= 2) return true;
        if (squash(fold(r.title)).equals(name) || squash(fold(lastSegment(r.url))).equals(name)) return true;
        if (!squash(fold(r.title + " " + r.snippet)).contains(name)) return false;
        return topicHits(r, topic) > 0;
    }

    private static String lastSegment(String url) {
        if (url == null) return "";
        String path = url.replaceFirst("[?#].*$", "").replaceFirst("^https?://[^/]+", "").replaceFirst("/+$", "");
        String seg = path.substring(path.lastIndexOf('/') + 1);
        try {
            return java.net.URLDecoder.decode(seg.replace("+", "%2B"), "UTF-8");
        } catch (java.io.UnsupportedEncodingException | IllegalArgumentException e) {
            return seg;
        }
    }

    private static int topicHits(Result r, List<String> topic) {
        Set<String> have = words(r.title + " " + r.snippet + " " + r.url, java.util.Collections.emptyList(), "");
        int hit = 0;
        for (String w : topic) {
            String stem = w.length() > 5 ? w.substring(0, 5) : w;
            for (String h : have) {
                if (h.startsWith(stem)) {
                    hit++;
                    break;
                }
            }
        }
        return hit;
    }

    private static List<String> topic(List<Result> pool, List<String> terms) {
        lastTopic = null;
        lastTopicWords = null;
        if (!topics || terms.isEmpty() || terms.size() > 2 || pool.size() < 6) return null;
        String name = squash(String.join("", terms));
        List<Result> anchors = new ArrayList<>();
        Set<String> siteLabels = new HashSet<>();
        for (Result r : pool) {
            Set<String> families = new HashSet<>();
            for (Map.Entry<String, Integer> f : r.found.entrySet()) {
                if (f.getValue() < 5 && !WEAK_INDEX.contains(f.getKey())) families.add(family(f.getKey()));
            }
            boolean named = name.length() >= 4 && label(r.host).equals(name);
            if (families.size() >= 2 || named && !families.isEmpty()) anchors.add(r);
            if (named && !families.isEmpty()) siteLabels.add(name);
        }
        if (anchors.isEmpty()) return null;
        Map<String, Integer> df = new HashMap<>();
        for (Result a : anchors) for (String w : words(a.title + " " + a.snippet, terms, name)) df.merge(w, 1, Integer::sum);
        int need = anchors.size() >= 3 ? 2 : 1;
        List<String> topic = new ArrayList<>();
        for (Map.Entry<String, Integer> e : df.entrySet()) if (e.getValue() >= need) topic.add(e.getKey());
        topic.sort((a, b) -> df.get(b).equals(df.get(a)) ? Integer.compare(b.length(), a.length()) : Integer.compare(df.get(b), df.get(a)));
        if (topic.size() > TOPIC_WORDS) topic = new ArrayList<>(topic.subList(0, TOPIC_WORDS));
        if (topic.size() < 2) return null;
        Set<Result> anchored = new HashSet<>(anchors);
        int others = 0, related = 0;
        for (Result r : pool) {
            if (anchored.contains(r) || siteLabels.contains(label(r.host))) continue;
            others++;
            if (topicHits(r, topic) > 0) related++;
        }
        if (others >= 5 && related == 0) return null;
        for (Result r : pool) {
            if (anchored.contains(r) || siteLabels.contains(label(r.host))) {
                r.score *= 1.15;
                continue;
            }
            int hit = topicHits(r, topic);
            r.score *= hit == 0 ? 0.7 : 1 + 0.1 * Math.min(hit, 3);
        }
        StringBuilder from = new StringBuilder();
        for (Result a : anchors) from.append(from.length() == 0 ? "" : ",").append(a.host);
        lastTopic = String.join(" ", topic) + " (from " + from + ")";
        lastTopicWords = new ArrayList<>(topic);
        return topic;
    }

    static Set<String> words(String text, List<String> terms, String name) {
        Set<String> out = new HashSet<>();
        for (String w : fold(text).split("[^\\p{L}\\p{N}]+")) {
            if (w.length() < 4 || STOP.contains(w) || GENERIC.contains(w) || w.chars().allMatch(Character::isDigit)) continue;
            if (!name.isEmpty() && (w.contains(name) || name.contains(w))) continue;
            boolean term = false;
            for (String t : terms) if (w.contains(t)) term = true;
            if (!term) out.add(w);
        }
        return out;
    }

    private static String family(String engine) {
        if (engine.equals("ddg")) return "bing";
        return engine;
    }

    private static final java.util.regex.Pattern SIGNATURE = java.util.regex.Pattern.compile("(?:\\s[|\\-–—@·:]\\s*|\\son\\s|\\sat\\s)([^|\\-–—@·:]*)$");
    private static final java.util.regex.Pattern BRAND = java.util.regex.Pattern.compile(
            "\\b([a-z0-9][a-z0-9-]{2,})\\.(com|net|org|xxx|tv|porn|sex|info|cc|me|co|club|pro|online|top|vip|fun|xyz|to|io)\\b");

    public static volatile java.util.function.Predicate<String> danger;
    private static final java.util.regex.Pattern SHADY_TLD = java.util.regex.Pattern.compile(
            "\\.(info|xyz|top|icu|buzz|click|cfd|sbs|rest|lol|monster|quest|bond|cyou|life|live|fun|site|online|space|website|pw|tk|ml|ga|cf|gq|su)$");

    static boolean suspect(String host) {
        if (host == null) return false;
        String h = host.toLowerCase(Locale.ROOT).replaceFirst("^(www|m)\\.", "");
        if (adultSite(h)) return false;
        if (h.matches("\\d+\\.\\d+\\.\\d+\\.\\d+") || SHADY_TLD.matcher(h).find()) return true;
        if (h.split("\\.").length >= 4) return true;
        String l = label(h);
        int digits = 0;
        for (int i = 0; i < l.length(); i++) if (Character.isDigit(l.charAt(i))) digits++;
        if (l.length() <= 3 && digits > 0) return true;
        if (l.length() >= 6 && digits * 3 >= l.length()) return true;
        return l.split("-").length >= 4;
    }

    static boolean borrowed(Result r) {
        if (r.title == null || r.host == null) return false;
        java.util.regex.Matcher sig = SIGNATURE.matcher(r.title.toLowerCase(Locale.ROOT).trim());
        if (!sig.find()) return false;
        java.util.regex.Matcher m = BRAND.matcher(sig.group(1));
        String own = squash(fold(label(r.host)));
        String root = Outlinks.root(r.host);
        boolean other = false;
        while (m.find()) {
            String brand = squash(m.group(1));
            if (Outlinks.root(m.group(0)).equals(root) || own.contains(brand) || brand.contains(own)) return false;
            other = true;
        }
        return other;
    }

    static String label(String host) {
        String[] p = host.split("\\.");
        int n = p.length;
        if (n < 2) return host;
        boolean second = n >= 3 && p[n - 1].length() == 2 && p[n - 2].matches("co|com|net|org|gov|edu|ac|gen|web|bel|biz|info|tv");
        return second ? p[n - 3] : p[n - 2];
    }

    static boolean farm(Result r) {
        try {
            java.net.URI u = java.net.URI.create(r.url);
            String path = u.getRawPath() == null ? "" : u.getRawPath();
            if (FARM_PATH.matcher(path).find()) return true;
            String host = u.getHost() == null ? "" : u.getHost();
            String[] labels = host.split("\\.");
            return labels.length >= 3 && FARM_LABEL.matcher(labels[0]).matches();
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    static String langOf(Result r) {
        String sub = langSub(r.host);
        if (sub != null || r.url == null) return sub;
        java.util.regex.Matcher m = LANG_PATH.matcher(r.url.toLowerCase(java.util.Locale.ROOT));
        if (!m.find() || PATH_LANG_SKIP.contains(m.group(1)) || !LANG_SUB.contains(m.group(1))) return null;
        return m.group(1);
    }

    public static String siteKey(String host) {
        if (host == null) return "";
        String h = host.toLowerCase(java.util.Locale.ROOT).replaceFirst("^(www\\d*|m)\\.", "");
        String[] p = h.split("\\.");
        if (p.length >= 3 && p[0].length() == 2) {
            h = h.substring(3);
            p = h.split("\\.");
        }
        int n = p.length;
        boolean second = n >= 3 && p[n - 1].length() == 2 && p[n - 2].matches("co|com|net|org|gov|edu|ac|gen|web|bel|biz|info|tv");
        if (n < 2 || n > (second ? 3 : 2)) return h;
        String l = label(h);
        if (MIRROR.matcher(l).matches()) return MIRROR_KEY;
        String bare = l.replaceFirst("\\d+$", "");
        if (bare.length() < 4) bare = l;
        return bare.length() >= 5 ? bare : h;
    }

    public static String brandKey(String title) {
        if (title == null) return null;
        String t = title.trim();
        int cut = Math.max(t.lastIndexOf(" | "), t.lastIndexOf(" - "));
        if (cut < 0) return null;
        String b = squash(fold(t.substring(cut + 3))).replaceFirst("(com|net|org)$", "");
        return b.length() >= 4 && b.length() <= 20 && b.matches("[a-z0-9]+") ? b : null;
    }

    static String langSub(String host) {
        if (host == null) return null;
        String[] p = host.toLowerCase(java.util.Locale.ROOT).split("\\.");
        if (p.length < 3 || !LANG_SUB.contains(p[0])) return null;
        return p[0];
    }

    private static boolean adultLooking(Result r) {
        return adultSite(r.host) || Lex.any(fold(r.title), LexData.TITLE_HEAD, LexData.TITLE);
    }

    private static String mainLang(List<Result> kept) {
        Map<String, Integer> votes = new HashMap<>();
        int n = 0;
        for (Result r : kept) {
            if (!judged(r)) continue;
            votes.merge(Lang.detect(r.title + " " + r.snippet), 1, Integer::sum);
            if (++n >= 30) break;
        }
        if (n < 6) return null;
        for (Map.Entry<String, Integer> e : votes.entrySet()) if (e.getValue() * 10 >= n * 7) return e.getKey();
        return null;
    }

    private static boolean judged(Result r) {
        for (String id : r.found.keySet()) if (LANG_JUDGES.contains(id)) return true;
        return false;
    }

    private static boolean foreign(Result r, String mainLang) {
        return mainLang != null && !judged(r) && !Lang.detect(r.title + " " + r.snippet).equals(mainLang);
    }

    private static boolean weakOnly(Result r) {
        for (String id : r.found.keySet()) if (!WEAK_INDEX.contains(id)) return false;
        return !r.found.isEmpty();
    }

    private static boolean titled(Result r, List<String> terms) {
        if (terms.isEmpty()) return true;
        String title = fold(r.title);
        String titleSq = squash(title);
        for (String t : terms) if (has(title, titleSq, t)) return true;
        return false;
    }

    private static double penalty(Sites.Kind k) {
        switch (k) {
            case SEO: return 0.25;
            case PLATFORM: return 0.35;
            case NEWS: return 0.8;
            default: return 1;
        }
    }

    private static double bonus(Sites.Kind k) {
        switch (k) {
            case SMALL: return 0.6;
            case FORUM: return 0.7;
            case BLOG: return 0.6;
            case WIKI: return 0.2;
            default: return 0;
        }
    }

    private static double coverage(Result r, List<String> terms) {
        if (terms.isEmpty()) return 1;
        String hay = fold(r.title + " " + r.snippet + " " + r.url);
        String squashed = squash(hay);
        int hit = 0;
        for (String t : terms) if (t.length() <= 3 ? word(hay, t) : hay.contains(t) || squashed.contains(t)) hit++;
        return hit / (double) terms.size();
    }

    public static List<String> correct(List<String> terms, List<String> texts) {
        if (terms.isEmpty() || texts.isEmpty()) return terms;
        List<String> folded = new ArrayList<>();
        for (String t : texts) folded.add(fold(t == null ? "" : t));
        List<String> squashed = new ArrayList<>();
        for (String f : folded) squashed.add(squash(f));
        List<String[]> words = null;
        List<String> out = new ArrayList<>(terms);
        for (int i = 0; i < out.size(); i++) {
            String t = out.get(i);
            if (t.length() < 5 || t.chars().allMatch(Character::isDigit)) continue;
            int exact = 0;
            for (int k = 0; k < folded.size(); k++) if (folded.get(k).contains(t) || squashed.get(k).contains(t)) exact++;
            if (exact * 10 >= folded.size()) continue;
            if (words == null) {
                words = new ArrayList<>();
                for (String f : folded) words.add(NON_WORD.split(f));
            }
            Map<String, Integer> votes = new HashMap<>();
            for (String[] ws : words) {
                java.util.Set<String> mine = new java.util.HashSet<>();
                for (String w : ws) {
                    if (Math.abs(w.length() - t.length()) <= 2 && close(t, w)) mine.add(w);
                }
                for (String w : mine) votes.merge(w, 1, Integer::sum);
            }
            String best = null;
            int top = 0;
            for (Map.Entry<String, Integer> e : votes.entrySet()) {
                if (e.getValue() > top) {
                    top = e.getValue();
                    best = e.getKey();
                }
            }
            if (best != null && top > exact && top >= 2 && top * 5 >= folded.size()) out.set(i, best);
        }
        return out;
    }

    static boolean close(String a, String b) {
        if (a.equals(b)) return false;
        int limit = a.length() >= 8 ? 2 : 1;
        int[] prev = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) prev[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            int[] cur = new int[b.length() + 1];
            cur[0] = i;
            int low = cur[0];
            for (int j = 1; j <= b.length(); j++) {
                int sub = prev[j - 1] + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1);
                cur[j] = Math.min(sub, Math.min(prev[j] + 1, cur[j - 1] + 1));
                low = Math.min(low, cur[j]);
            }
            if (low > limit) return false;
            prev = cur;
        }
        return prev[b.length()] <= limit;
    }

    static String squash(String folded) {
        int n = folded.length();
        StringBuilder b = null;
        for (int i = 0; i < n; ) {
            int c = folded.codePointAt(i);
            int w = Character.charCount(c);
            if (wordChar(c)) {
                if (b != null) b.appendCodePoint(c);
            } else if (b == null) {
                b = new StringBuilder(n);
                b.append(folded, 0, i);
            }
            i += w;
        }
        return b == null ? folded : b.toString();
    }

    private static boolean wordChar(int c) {
        if (c < 128) return c >= 'a' && c <= 'z' || c >= '0' && c <= '9' || c >= 'A' && c <= 'Z';
        if (Character.isLetter(c)) return true;
        int t = Character.getType(c);
        return t == Character.DECIMAL_DIGIT_NUMBER || t == Character.LETTER_NUMBER || t == Character.OTHER_NUMBER;
    }

    private static boolean has(String text, String squashed, String t) {
        if (t.length() <= 3) return word(text, t);
        return text.contains(t) || t.length() >= 5 && squashed.contains(t);
    }

    static boolean word(String text, String t) {
        int from = 0;
        while (true) {
            int i = text.indexOf(t, from);
            if (i < 0) return false;
            int end = i + t.length();
            boolean left = i == 0 || !Character.isLetterOrDigit(text.charAt(i - 1));
            boolean right = end >= text.length() || !Character.isLetterOrDigit(text.charAt(end));
            if (left && right) return true;
            from = i + 1;
        }
    }

    public static List<String> terms(String q) {
        List<String> out = new ArrayList<>();
        for (String w : fold(q).split("[^\\p{L}\\p{N}]+")) {
            if (w.length() < 2 || STOP.contains(w)) continue;
            out.add(w);
        }
        return out;
    }

    private static final java.util.regex.Pattern MARKS = java.util.regex.Pattern.compile("\\p{M}+");
    private static final java.util.regex.Pattern NON_WORD = java.util.regex.Pattern.compile("[^\\p{L}\\p{N}]+");
    private static final int FOLD_CACHE_MAX = 8000;
    private static final java.util.concurrent.ConcurrentHashMap<String, String> FOLDED = new java.util.concurrent.ConcurrentHashMap<>();

    public static String fold(String s) {
        String known = FOLDED.get(s);
        if (known != null) return known;
        String lower = s.toLowerCase(Locale.ROOT).replace('ı', 'i');
        boolean ascii = true;
        for (int i = 0; i < lower.length() && ascii; i++) if (lower.charAt(i) > 127) ascii = false;
        String out = ascii ? lower : MARKS.matcher(Normalizer.normalize(lower, Normalizer.Form.NFD)).replaceAll("");
        if (FOLDED.size() > FOLD_CACHE_MAX) FOLDED.clear();
        FOLDED.put(s, out);
        return out;
    }

    private static List<Result> spread(List<Result> sorted, String subject) {
        Map<String, List<Result>> byHost = new LinkedHashMap<>();
        for (Result r : sorted) byHost.computeIfAbsent(siteKey(r.host), k -> new ArrayList<>()).add(r);
        Set<Result> top = new HashSet<>();
        Set<Result> late = new HashSet<>();
        for (Map.Entry<String, List<Result>> e : byHost.entrySet()) {
            if (about(e.getKey(), subject)) {
                top.addAll(e.getValue());
                continue;
            }
            List<Result> named = new ArrayList<>();
            List<Result> other = new ArrayList<>();
            for (Result r : e.getValue()) (named(r, subject) ? named : other).add(r);
            int room = PER_HOST;
            for (Result r : named) if (room > 0) { top.add(r); room--; }
            for (Result r : other) if (room > 0) { top.add(r); room--; }
            for (int i = 0; i < named.size() && i < PER_HOST * 3; i++) if (!top.contains(named.get(i))) late.add(named.get(i));
        }
        List<Result> out = new ArrayList<>();
        for (Result r : sorted) if (top.contains(r) || late.contains(r)) out.add(r);
        return out;
    }

    private static boolean named(Result r, String subject) {
        return subject.length() >= 4 && r.title != null && squash(fold(r.title)).contains(subject);
    }

    private static boolean about(String host, String subject) {
        if (host.equals(MIRROR_KEY)) return subject.length() >= 4 && (LexData.BRAND.find(subject) || LexData.BRAND_PART.has(subject));
        int dot = host.indexOf('.');
        String label = squash(fold(dot < 0 ? host : host.substring(0, dot)));
        if (label.length() < 4 || subject.length() < 4) return false;
        return subject.contains(label) || label.contains(subject);
    }
}
