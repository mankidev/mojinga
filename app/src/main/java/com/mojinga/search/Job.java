package com.mojinga.search;

import com.mojinga.engine.Engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class Job {
    public enum Tab {
        WEB, FORUMS, IMAGES, VIDEOS, SIMILAR;

        public Engine.Vertical vertical() {
            if (this == SIMILAR) return Engine.Vertical.SIMILAR;
            return this == IMAGES ? Engine.Vertical.IMAGES : this == VIDEOS ? Engine.Vertical.VIDEOS : Engine.Vertical.WEB;
        }
    }

    private static final int MAX_PAGES = 5;
    private static final long SETTLE_MIN_MS = 1000;
    private static final long SETTLE_MAX_MS = 4500;
    private static final long IMAGES_GOOGLE_WAIT_MS = 2000;
    private static final long READY_MS = 4000;
    private static final int FREEZE_WEB = 6;
    private static final long EARLY_SHOW_MS = 700;
    private static final long ANY_SHOW_MS = 900;
    private static final int ANY_SHOW_HITS = 8;
    private static final long CACHED_MS = 60;
    private static final Set<String> FAST = Set.of("bing", "ddg", "mwmbl");
    private int fastExpected;
    private static final int FREEZE_MEDIA = 24;
    private static final long FREEZE_WAIT_MS = 8000;
    private static final int MAX_RELATED = 8;
    private static final Set<String> WEAK_MEDIA = Set.of("openverse", "sepia");
    private static final int MAX_EXPLORE = 8;
    private static final Map<String, Integer> EXCLUDE_CAP = Map.of("google", 29, "ddg", 15);
    private static final Map<String, Integer> NICHE_EXCLUDE = Map.of("google", 29, "ddg", 15, "bing", 8);
    private static final Set<String> RELATED_ENGINES = Set.of("google", "bing", "ddg", "yandex");
    private static final Set<String> MAINSTREAM = Set.of("google", "bing", "ddg");
    private static final Set<String> PREFETCH = Set.of("google", "bing", "ddg");
    private static final long AFTER_FIRST_MS = 3000;
    private static final long OUTLINKS_WAIT_MS = 6000;
    private static final long OUTLINKS_MIN_MS = 4000;
    private static final java.util.concurrent.ScheduledExecutorService TIMER =
            java.util.concurrent.Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "job-timer");
                t.setDaemon(true);
                return t;
            });
    public static volatile boolean saver;
    public volatile long startBytes = -1;
    private static final Set<String> MENTION_ENGINES = Set.of("google", "bing", "ddg");

    public final Query query;
    public final Tab tab;
    private final Meta meta;
    private final Http http;
    private final List<List<Hit>> pages = new ArrayList<>();
    private final List<List<Result>> merged = new ArrayList<>();
    private final List<Meta.Status> statuses = new ArrayList<>();
    private int expected;
    private int extraExpected;
    private int extraDone;
    private int lastPageHits;
    private int shown;
    private int shownAtMore;
    private int version;
    private final long started = System.currentTimeMillis();
    public final long born = started;
    public volatile long firstShownMs = -1;
    public volatile long adoptedMs = -1;
    public volatile long askedMs = -1;
    private volatile boolean stopped;
    public volatile java.util.function.Consumer<List<Hit>> onHits;
    private volatile boolean stoppedEarly;
    private long pageStarted = started;
    private List<String> frozen;
    private int lastPage = 1;
    private int restPage;
    private String mentionSite;
    private final boolean saving = saver;
    private int firstExpected;
    private int firstDone;
    private boolean afterFirstDone;
    private final List<Hit> firstHits = new ArrayList<>();
    private String topic;
    private List<String> topicWords;
    private List<String> related;
    private int relatedNext;
    private boolean relating;
    private boolean exploring;
    private int exploreRounds;
    private final Map<String, String> exploreStats = new java.util.TreeMap<>();
    private int explorePending;
    private final Map<String, String> exploreQueries = new HashMap<>();
    private int exploreFound;
    private final Set<String> googleHosts = new java.util.LinkedHashSet<>();
    private final Set<String> otherHosts = new java.util.LinkedHashSet<>();
    private final Set<String> seenKeys = new HashSet<>();
    private final Set<String> staleEngines = new HashSet<>();
    private final Set<String> nicheStale = new HashSet<>();
    private final Set<String> shownDomains = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private final Set<String> blockedEngines = new HashSet<>();

    public Job(Meta meta, Http http, String text, Tab tab) {
        this.meta = meta;
        this.http = new Http.Guarded(http, () -> stopped);
        this.query = new Query(text);
        this.tab = tab;
        pages.add(new ArrayList<>());
        merged.add(null);
        expected = start(1, 0, null);
        firstExpected = expected;
        if (tab == Tab.WEB) TIMER.schedule(() -> {
            synchronized (Job.this) {
                afterFirst();
            }
        }, AFTER_FIRST_MS, java.util.concurrent.TimeUnit.MILLISECONDS);
        if (tab == Tab.WEB) TIMER.schedule(() -> {
            synchronized (Job.this) {
                if (strongFirst() >= 1) startNiches();
            }
        }, NICHE_START_MS, java.util.concurrent.TimeUnit.MILLISECONDS);
        if (tab == Tab.WEB || tab == Tab.FORUMS) startOutlinks();
        if (tab == Tab.WEB) startSuggest();
    }

    private volatile List<String> suggested = new ArrayList<>();

    private void startSuggest() {
        if (Ops.link(query.text) != null) return;
        String url = "https://suggestqueries.google.com/complete/search?client=firefox&hl=" + (query.turkish() ? "tr" : java.util.Locale.getDefault().getLanguage())
                + "&q=" + java.net.URLEncoder.encode(query.text.trim(), java.nio.charset.StandardCharsets.UTF_8);
        Thread t = new Thread(() -> {
            try {
                com.grack.nanojson.JsonArray list = com.grack.nanojson.JsonParser.array().from(http.get(url, new HashMap<>())).getArray(1);
                List<String> out = new ArrayList<>();
                for (int i = 0; list != null && i < list.size(); i++) {
                    String s = list.getString(i);
                    if (s != null && !s.isBlank()) out.add(s.trim());
                }
                suggested = out;
            } catch (java.io.IOException | com.grack.nanojson.JsonParserException | RuntimeException ignored) {
            }
        }, "suggest");
        t.setDaemon(true);
        t.start();
    }

    private volatile List<String> outlinksLog;

    public List<String> outlinksLog() {
        List<String> l = outlinksLog;
        if (l == null) return null;
        synchronized (l) {
            return new ArrayList<>(l);
        }
    }

    private void startOutlinks() {
        Ops ops = Ops.parse(query.text);
        if (ops.url != null || !ops.sites.isEmpty()) return;
        int others = expected;
        expected += 2;
        Thread t = new Thread(() -> {
            long t0 = System.nanoTime();
            boolean[] sent = {false};
            List<Hit> links = new ArrayList<>();
            try {
                long end = System.currentTimeMillis() + OUTLINKS_WAIT_MS;
                int v = -1;
                while (System.currentTimeMillis() < end) {
                    synchronized (this) {
                        if (statuses.size() >= others || settled() && System.currentTimeMillis() - started >= OUTLINKS_MIN_MS) break;
                    }
                    await(v, 400);
                    v = version();
                }
                Outlinks.Found f = Outlinks.collect(web(0.5, null), http, query.text, saving, hits -> {
                    if (tab == Tab.FORUMS) hits.removeIf(h -> !Sites.forumLike(h.url));
                    sent[0] = true;
                    deliver(0, new Meta.Status(Outlinks.INSITE, hits.size(), (System.nanoTime() - t0) / 1_000_000, null, false), hits);
                });
                links = f.links;
                outlinksLog = f.log;
                if (tab == Tab.FORUMS) links.removeIf(h -> !Sites.forumLike(h.url));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (RuntimeException ignored) {
            } finally {
                if (outlinksLog == null) outlinksLog = new ArrayList<>(List.of("stopped before finishing"));
                long ms = (System.nanoTime() - t0) / 1_000_000;
                if (!sent[0]) deliver(0, new Meta.Status(Outlinks.INSITE, 0, ms, null, false), new ArrayList<>());
                deliver(0, new Meta.Status(Outlinks.LINKS, links.size(), ms, null, false), links);
            }
        }, "mojinga-outlinks");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    private void afterFirst() {
        if (afterFirstDone) return;
        afterFirstDone = true;
        if (tab != Tab.WEB) return;
        if (mentionSite == null && !firstHits.isEmpty()) mentions(new ArrayList<>(firstHits));
        if (!saving && pages.size() == 1 && lastPage == 1 && !prefetchPlanned) {
            prefetchPlanned = true;
            TIMER.schedule(() -> {
                synchronized (Job.this) {
                    if (!stopped && pages.size() == 1 && lastPage == 1) prefetch();
                }
            }, PREFETCH_DELAY_MS, java.util.concurrent.TimeUnit.MILLISECONDS);
        }
        version++;
        notifyAll();
    }

    private static final long PREFETCH_DELAY_MS = 4000;
    private boolean prefetchPlanned;

    private void prefetch() {
        pages.add(new ArrayList<>());
        merged.add(null);
        lastPage = 2;
        lastPageHits = 0;
        int n = start(2, 1, true);
        if (n == 0) {
            pages.remove(1);
            merged.remove(1);
            lastPage = 1;
            return;
        }
        extraExpected += n;
        restPage = 2;
    }

    private int start(int page, int index, Boolean prefetched) {
        List<Query> qs = new ArrayList<>();
        qs.add(query.page(page));
        if (tab == Tab.FORUMS) qs.add(new Query(query.text + " forum", page));
        int n = 0;
        for (Query q : qs) {
            for (Engine e : meta.runnable(q, tab.vertical())) {
                if (prefetched != null && PREFETCH.contains(e.id) != prefetched) continue;
                if (blockedEngines.contains(e.id)) continue;
                if (page > 1 && staleEngines.contains(e.id)) continue;
                n++;
                if (index == 0 && FAST.contains(e.id)) fastExpected++;
                meta.runOne(e, q, http, (status, batch) -> deliver(index, status, batch));
            }
        }
        return n;
    }

    private synchronized void deliver(int index, Meta.Status status, List<Hit> batch) {
        if (Trace.on()) {
            Trace.log("engine " + status.engine + " tab=" + tab + " part=" + index + " n=" + status.count + " ms=" + status.ms
                    + (status.error != null ? " error=" + status.error : "") + (status.blocked ? " BLOCKED" : "") + " q=\"" + query.text + "\"");
            if (batch != null) {
                for (Hit h : batch) {
                    Trace.log("raw " + h.engine + " " + h.position + " | " + h.url + " | " + h.title
                            + (h.media != null && !h.media.startsWith("data:") ? " | media " + (h.media.length() > 160 ? h.media.substring(0, 160) : h.media) : ""));
                }
            }
        }
        if (status.blocked) blockedEngines.add(status.engine);
        java.util.function.Consumer<List<Hit>> seen = onHits;
        if (seen != null && batch != null && !batch.isEmpty() && tab.vertical() == Engine.Vertical.WEB) seen.accept(batch);
        if (index == 0) {
            statuses.add(status);
        } else {
            extraDone++;
        }
        if (batch != null && tab == Tab.WEB) {
            for (Hit h : batch) {
                String bare = bare(Sites.host(h.url));
                if (bare.isEmpty()) continue;
                if (status.engine.equals("google")) googleHosts.add(bare);
                else otherHosts.add(bare);
            }
        }
        if (batch != null) {
            int fresh = 0;
            for (Hit h : batch) if (seenKeys.add(Sites.key(h.url))) fresh++;
            if (index > 0 && !nichePages.contains(index)) {
                lastPageHits += fresh;
                if (fresh == 0 && !batch.isEmpty() && !relating && !nichePages.contains(index)) staleEngines.add(status.engine);
            }
            if (nichePages.contains(index) && fresh == 0 && !batch.isEmpty()) nicheStale.add(status.engine);
            pages.get(index).addAll(batch);
        }
        if (index == 0 && tab == Tab.WEB) {
            if (batch != null && mentionSite == null) {
                if (afterFirstDone) mentions(batch);
                else firstHits.addAll(batch);
            }
            boolean first = !afterFirstDone;
            if (++firstDone >= firstExpected) {
                if (first) afterFirst();
                startNiches();
            } else if (!nichesStarted && (strongFirst() >= 2
                    || strongFirst() >= 1 && System.currentTimeMillis() - started >= NICHE_START_MS)) {
                startNiches();
            }
        }
        merged.set(index, null);
        version++;
        notifyAll();
    }

    private void mentions(List<Hit> batch) {
        List<String> terms = Ranker.terms(query.text);
        if (terms.isEmpty() || terms.size() > 2 || Ops.parse(query.text).any()) return;
        String name = Ranker.squash(String.join("", terms));
        if (name.length() < 5) return;
        for (Hit h : batch) {
            String host = Sites.host(h.url);
            if (!Ranker.label(host).equals(name)) continue;
            mentionSite = host.substring(host.indexOf(name));
            Query mq = new Query(query.text + " -site:" + mentionSite);
            for (Engine e : meta.runnable(mq, Engine.Vertical.WEB)) {
                if (!MENTION_ENGINES.contains(e.id)) continue;
                expected++;
                String site = mentionSite;
                meta.runOne(e, mq, http, (status, more) -> {
                    if (more != null) more.removeIf(m -> Sites.host(m.url).endsWith(site));
                    deliver(0, status, more);
                });
            }
            return;
        }
    }

    public synchronized String mentionSite() {
        return mentionSite;
    }

    public synchronized boolean more() {
        if (!ready() || !hasMore()) return false;
        if (!afterFirstDone) {
            afterFirstDone = true;
            if (tab == Tab.WEB && mentionSite == null && !firstHits.isEmpty()) mentions(new ArrayList<>(firstHits));
        }
        if (!relating && !exploring && pagingLeft() && lastPage >= 2 && !lastWasNiche && nicheLeft()) {
            lastWasNiche = true;
            if (moreNiches()) return true;
        }
        lastWasNiche = false;
        if (relating || exploring || !pagingLeft()) {
            if (!relating && nicheLeft()) return moreNiches();
            if (!relating && exploreLeft()) return moreExplore();
            return moreRelated();
        }
        shownAtMore = shown;
        int page;
        Boolean prefetched = null;
        if (restPage > 0) {
            page = restPage;
            restPage = 0;
            prefetched = false;
        } else {
            page = ++lastPage;
        }
        pages.add(new ArrayList<>());
        merged.add(null);
        lastPageHits = 0;
        int n = start(page, pages.size() - 1, prefetched);
        extraExpected += n;
        pageStarted = System.currentTimeMillis();
        version++;
        notifyAll();
        return n > 0;
    }

    public synchronized boolean hasMore() {
        if (!relating && !exploring && pagingLeft()) return true;
        if (tab != Tab.WEB || pages.get(0).isEmpty()) return false;
        if (!relating && nicheLeft()) return true;
        if (!relating && exploreLeft()) return true;
        return relatedNext < Math.min(saving ? 4 : MAX_RELATED, relatedWords().size());
    }

    private boolean pagingLeft() {
        if (restPage > 0) return true;
        if (lastPage >= MAX_PAGES) return false;
        if (pages.size() == 1) return !pages.get(0).isEmpty() && !meta.runnable(query.page(2), tab.vertical()).isEmpty();
        return lastPageHits >= 3 && shown - shownAtMore >= 3;
    }

    private List<String> relatedWords() {
        if (related != null) return related;
        List<String> fresh = relatedNow();
        if (relating) related = fresh;
        return fresh;
    }

    private List<String> relatedNow() {
        List<String> terms = Ranker.terms(query.text);
        String name = Ranker.squash(String.join("", terms));
        List<String> out = new ArrayList<>();
        for (String r : Engine.related(query.text)) {
            if (!r.equalsIgnoreCase(query.text) && !junkQuery(r) && mentionsAll(r, terms) && !out.contains(r)) out.add(r);
        }
        if (out.size() >= 3) return out.size() > MAX_RELATED ? new ArrayList<>(out.subList(0, MAX_RELATED)) : out;
        for (String r : keywordQueries()) if (!out.contains(r)) out.add(r);
        return out.size() > MAX_RELATED ? new ArrayList<>(out.subList(0, MAX_RELATED)) : out;
    }

    static final java.util.regex.Pattern TAG_HREF = java.util.regex.Pattern.compile(
            "/(tags?|categor(y|ies)|genres?|niches?|search|keywords?|topics?|kategori(ler)?|etiket(ler)?|tur(ler)?|kategorie[n]?|generos?|categorias?|categorie|etiquetas?)/|[?&](search|s|q|k|tags?|category|genre|kategori|etiket|tur)=|/wiki/(Category|Kategori|Kategorie):",
            java.util.regex.Pattern.CASE_INSENSITIVE);
    static final Set<String> TAG_SORT = Set.of("views", "relevance", "rating", "duration", "date", "added", "length",
            "most popular", "most viewed today", "best", "hottest", "featured", "recommended", "upload date", "comments");
    static final Set<String> PLAIN_WORDS = Set.of("free", "best", "new", "hd", "top", "online", "watch", "video", "videos",
            "latest", "popular", "full", "hot", "tube", "clip", "clips", "movie", "movies", "views",
            "relevance", "site", "sites", "list", "page", "archive", "archives", "stream", "download");
    static final Set<String> TAG_UI = Set.of("next", "prev", "previous", "more", "show more", "see more", "load more",
            "view all", "see all", "this week", "this month", "most viewed", "most recent", "most relevant", "top rated", "newest", "latest", "longest",
            "popular", "random", "trending", "faq", "home", "categories", "category", "tags", "tag", "genres", "genre",
            "channels", "photos", "videos", "free videos", "short videos", "premium videos", "gifs", "live", "login",
            "log in", "sign up", "sign in", "search", "year", "month", "week", "today", "all", "hd", "vr", "hits",
            "next page", "media", "link", "links", "archived", "archive", "help", "contact", "about", "privacy",
            "terms", "news", "blog", "forum", "forums", "images", "community", "store", "shop", "menu", "english",
            "alle", "neueste", "beste", "beliebt", "deutsch", "suche", "weiter", "tumu", "en yeni", "en iyi", "populer",
            "ara", "ileri", "turkce", "tous", "nouveau", "populaires", "recherche", "suivant", "todos", "nuevos",
            "populares", "buscar", "siguiente", "video", "tube",
            "amateur", "amateure", "new", "best", "hot", "top", "full");
    static final java.util.regex.Pattern TAG_UI_START = java.util.regex.Pattern.compile(
            "^(all|view|browse|see|more|show|find|go to|back to|load) ");
    private static final int NICHE_PAGES = 4;
    private static final int NICHE_PER_PAGE = 6;
    private static final int MAX_NICHES = 14;
    private static final long NICHE_WAIT_MS = 7000;
    private static final int NICHE_BYTES = 500_000;
    private static final int SAVER_NICHE_PAGES = 2;
    private static final int SAVER_NICHE_BYTES = 250_000;
    private boolean nichesStarted;
    private boolean nichesDone;
    private final Map<String, String> phraseTagShown = new HashMap<>();
    private final Map<String, Set<Integer>> phraseTagPages = new HashMap<>();
    static final java.util.regex.Pattern PERSON_HREF = java.util.regex.Pattern.compile(
            "/(models?|performers?|actors?|actress(es)?|celebs?|celebrities|orientation)(/|$)");
    private static final java.util.regex.Pattern PERSON_CLASS = java.util.regex.Pattern.compile("(?i)performer|model|actor|actress|celeb");
    private static final int MAX_PER_SITE = 3;
    private static final long NICHE_START_MS = 2500;
    private final Set<String> nicheUsed = new HashSet<>();
    private boolean lastWasNiche;
    private List<String> nicheRanked;
    private final Set<Integer> nichePages = new HashSet<>();
    private static final int MAX_NICHE_SEARCHES = 8;
    private static final int SAVER_NICHE_SEARCHES = 3;
    private final List<String> nicheLog = new ArrayList<>();
    private List<String> niches;

    private static final Set<String> STRONG_ENGINES = Set.of("google", "bing", "ddg", "yandex", "yep");
    private static final int NICHE_CANDIDATES = 10;

    private int strongFirst() {
        Set<String> got = new HashSet<>();
        for (Meta.Status st : statuses) if (st.count > 0 && STRONG_ENGINES.contains(st.engine)) got.add(st.engine);
        return got.size();
    }

    private void startNiches() {
        if (nichesStarted || Ops.link(query.text) != null) return;
        int max = saving ? SAVER_NICHE_PAGES : NICHE_PAGES;
        List<String> terms = Ranker.terms(query.text);
        Map<String, Set<String>> engines = new HashMap<>();
        Map<String, Integer> best = new HashMap<>();
        Map<String, String> urlOf = new HashMap<>();
        for (Hit h : pages.get(0)) {
            if (h.url == null || h.go != null || !mentionsAll(h.title + " " + h.snippet + " " + h.url, terms)) continue;
            String key = Sites.key(h.url);
            engines.computeIfAbsent(key, k -> new HashSet<>()).add(h.engine);
            best.merge(key, h.position, Math::min);
            urlOf.putIfAbsent(key, h.url);
        }
        Map<String, Double> score = new HashMap<>();
        for (String k : urlOf.keySet()) {
            Set<String> by = engines.get(k);
            boolean strong = false;
            for (String e : by) if (STRONG_ENGINES.contains(e)) strong = true;
            score.put(k, 3.0 * by.size() + (strong ? 2 : 0) + (TAG_HREF.matcher(urlOf.get(k)).find() ? 2 : 0)
                    - Math.min(best.get(k), 30) / 10.0);
        }
        List<String> keys = new ArrayList<>(urlOf.keySet());
        keys.sort((a, b) -> Double.compare(score.get(b), score.get(a)));
        List<String> urls = new ArrayList<>();
        Set<String> hosts = new HashSet<>();
        for (String k : keys) {
            String u = urlOf.get(k);
            if (Sites.heavy(Sites.host(u))) continue;
            if (urls.size() < NICHE_CANDIDATES && hosts.add(bare(Sites.host(u)))) urls.add(u);
        }
        if (urls.isEmpty()) {
            if (nicheLog().isEmpty()) log("no result page mentions the query yet");
            return;
        }
        nichesStarted = true;
        if (saving) log("mobile data: " + max + " pages, " + SAVER_NICHE_BYTES / 1000 + " KB each at most");
        Thread t = new Thread(() -> collectNiches(urls, max), "niches");
        t.setPriority(Thread.MIN_PRIORITY);
        t.setDaemon(true);
        t.start();
    }

    private void collectNiches(List<String> urls, int want) {
        List<List<String>> found = new ArrayList<>();
        for (int i = 0; i < urls.size(); i++) found.add(new ArrayList<>());
        java.util.concurrent.atomic.AtomicInteger next = new java.util.concurrent.atomic.AtomicInteger();
        java.util.concurrent.atomic.AtomicInteger good = new java.util.concurrent.atomic.AtomicInteger();
        long deadline = System.currentTimeMillis() + NICHE_WAIT_MS;
        int workers = saving ? want : want + 2;
        java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(workers);
        for (int w = 0; w < workers; w++) {
            Thread t = new Thread(() -> {
                try {
                    while (good.get() < want && System.currentTimeMillis() < deadline) {
                        int at = next.getAndIncrement();
                        if (at >= urls.size()) return;
                        String url = urls.get(at);
                        String first = url;
                        try {
                            long t0 = System.currentTimeMillis();
                            byte[] body = http.prefix(url, saving ? SAVER_NICHE_BYTES : NICHE_BYTES);
                            org.jsoup.nodes.Document doc = org.jsoup.Jsoup.parse(new String(body, java.nio.charset.StandardCharsets.UTF_8), url);
                            String lang = pageLang(doc, url);
                            if (lang != null && !wantedLang(lang)) {
                                String alt = englishAlt(doc, url);
                                if (alt == null) alt = guessAlt(url, lang);
                                if (alt == null) {
                                    log("page " + url + " is " + lang + ", no English version");
                                    continue;
                                }
                                body = http.prefix(alt, saving ? SAVER_NICHE_BYTES : NICHE_BYTES);
                                doc = org.jsoup.Jsoup.parse(new String(body, java.nio.charset.StandardCharsets.UTF_8), alt);
                                String again = pageLang(doc, alt);
                                if (again != null && !wantedLang(again)) {
                                    log("page " + url + " is " + lang + ", other version is " + again);
                                    continue;
                                }
                                log("page " + url + " is " + lang + ", using " + alt);
                                url = alt;
                            }
                            List<String> topic = Fit.topic(query.text);
                            Fit.note(first, topic, doc);
                            double fit = Fit.of(topic, first);
                            List<String> tags = tagsOf(doc, url, query);
                            notePhraseTags(tags, at);
                            if (!tags.isEmpty()) {
                                List<List<String>> sofar = new ArrayList<>();
                                synchronized (found) {
                                    found.set(at, tags);
                                    for (List<String> l : found) if (!l.isEmpty()) sofar.add(new ArrayList<>(l));
                                }
                                good.incrementAndGet();
                                List<String> partial = mergeNiches(sofar);
                                synchronized (Job.this) {
                                    if (!nichesDone) {
                                        nicheRanked = partial;
                                        niches = keepOrder(niches, partial);
                                        version++;
                                        Job.this.notifyAll();
                                    }
                                }
                            }
                            log("page " + url + " " + body.length / 1024 + " KB " + (System.currentTimeMillis() - t0) + " ms -> " + tags
                                    + (fit < 0 ? "" : String.format(java.util.Locale.ROOT, " topic %.0f%%", fit * 100)));
                        } catch (java.io.IOException | RuntimeException e) {
                            log("page " + url + " failed: " + e);
                        }
                    }
                } finally {
                    latch.countDown();
                }
            }, "niche");
            t.setDaemon(true);
            t.start();
        }
        try {
            latch.await(NICHE_WAIT_MS + 1000, java.util.concurrent.TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        List<List<String>> lists = new ArrayList<>();
        synchronized (found) {
            for (List<String> l : found) if (!l.isEmpty()) lists.add(new ArrayList<>(l));
        }
        List<String> out = mergeNiches(lists);
        synchronized (this) {
            nicheRanked = out;
            niches = keepOrder(niches, out);
            nichesDone = true;
            version++;
            notifyAll();
        }
    }

    private boolean wantedLang(String lang) {
        return lang.equals("en") || lang.equals("tr");
    }

    private static String pageLang(org.jsoup.nodes.Document doc, String url) {
        String l = doc.select("html").attr("lang");
        if (l.isEmpty()) {
            for (org.jsoup.nodes.Element e : doc.select("link[rel=alternate][hreflang]")) {
                if (e.absUrl("href").equals(url)) {
                    l = e.attr("hreflang");
                    break;
                }
            }
        }
        if (l.isEmpty()) l = doc.select("meta[property=og:locale]").attr("content");
        l = l.trim().toLowerCase(java.util.Locale.ROOT).replace('_', '-');
        if (l.isEmpty() || l.startsWith("x-")) return null;
        int dash = l.indexOf('-');
        return dash > 0 ? l.substring(0, dash) : l;
    }

    private static String guessAlt(String url, String lang) {
        java.net.URI u;
        try {
            u = new java.net.URI(url);
        } catch (java.net.URISyntaxException e) {
            return null;
        }
        String host = u.getHost();
        String path = u.getRawPath() == null ? "" : u.getRawPath();
        if (host == null) return null;
        boolean changed = false;
        int dot = host.indexOf('.');
        if (dot == 2 && host.indexOf('.', dot + 1) > 0) {
            host = host.substring(dot + 1);
            changed = true;
        }
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^/" + lang + "(-[a-z]{2})?(/|$)").matcher(path);
        if (m.find()) {
            path = "/" + path.substring(m.end());
            changed = true;
        }
        if (!changed) return null;
        String query = u.getRawQuery();
        return u.getScheme() + "://" + host + path + (query == null ? "" : "?" + query);
    }

    private static String englishAlt(org.jsoup.nodes.Document doc, String url) {
        String fallback = null;
        for (org.jsoup.nodes.Element e : doc.select("link[rel=alternate][hreflang]")) {
            String h = e.attr("hreflang").trim().toLowerCase(java.util.Locale.ROOT);
            String u = e.absUrl("href");
            if (u.isEmpty() || u.equals(url)) continue;
            if (h.equals("en") || h.startsWith("en-")) return u;
            if (h.equals("x-default") && fallback == null) fallback = u;
        }
        return fallback;
    }

    private static String domain(String host) {
        String[] p = bare(host == null ? "" : host.toLowerCase(java.util.Locale.ROOT)).split("\\.");
        int n = p.length;
        if (n <= 2) return String.join(".", p);
        boolean second = p[n - 1].length() == 2 && p[n - 2].matches("co|com|net|org|gov|edu|ac|gen|web|bel|biz|info|tv");
        int keep = second ? 3 : 2;
        return String.join(".", java.util.Arrays.copyOfRange(p, n - keep, n));
    }

    private static String label(String domain) {
        int dot = domain.indexOf('.');
        return dot < 0 ? domain : domain.substring(0, dot);
    }

    static boolean tagUi(String t) {
        return TAG_UI.contains(t) || LexData.TAG_UI.has(t);
    }

    static boolean plainWord(String w) {
        return PLAIN_WORDS.contains(w) || LexData.PLAIN.has(w);
    }

    static boolean noTag(String f) {
        return Lex.any(f, LexData.NO_TAG_HEAD, LexData.NO_TAG);
    }

    private static boolean person(org.jsoup.nodes.Element a) {
        String href = a.attr("href");
        if (PERSON_HREF.matcher(href).find()) return true;
        String[] seg = href.split("/", -1);
        for (int i = 1; i < seg.length; i++) if (LexData.PERSON_SEG.has(seg[i])) return true;
        org.jsoup.nodes.Element e = a;
        for (int i = 0; i < 3 && e != null; i++, e = e.parent()) {
            if (PERSON_CLASS.matcher(e.className()).find()) return true;
            if (LexData.PERSON_CLASS.find(e.className().toLowerCase(java.util.Locale.ROOT))) return true;
        }
        return false;
    }

    static List<String> tagsOf(org.jsoup.nodes.Document doc, String url, Query query) {
        java.util.Locale locale = query.turkish() ? java.util.Locale.forLanguageTag("tr") : java.util.Locale.ROOT;
        List<String> terms = Ranker.terms(query.text);
        String self = Ranker.fold(query.text).trim();
        String site = Ranker.fold(bare(Sites.host(url)));
        List<String> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        String home = bare(Sites.host(url));
        Map<String, Integer> linked = new HashMap<>();
        for (org.jsoup.nodes.Element a : doc.select("a[href]")) linked.merge(Ranker.fold(a.text()).trim(), 1, Integer::sum);
        String text = " " + Ranker.fold(doc.body() == null ? "" : doc.body().text()).replaceAll("[^\\p{L}\\p{N}]+", " ") + " ";
        Map<String, Integer> extra = new HashMap<>();
        for (org.jsoup.nodes.Element a : doc.select("a[href]")) {
            if (!TAG_HREF.matcher(a.attr("href")).find() || person(a)) continue;
            String target = bare(Sites.host(a.absUrl("href")));
            if (!target.equals(home) && !target.endsWith("." + home) && !home.endsWith("." + target)) continue;
            String t = a.text().toLowerCase(locale).replaceAll("\\(.*?\\)", " ");
            int slash = t.indexOf(" / ");
            if (slash > 0) t = t.substring(0, slash);
            t = t.replaceAll("^#", "").replaceAll("\\s+", " ").trim();
            if (t.length() < 3 || t.length() > 28 || !t.matches("[\\p{L}][\\p{L} '&-]*[\\p{L}]")) continue;
            if (t.split(" ").length > 3 || tagUi(t) || TAG_SORT.contains(t) || TAG_UI_START.matcher(t).find()) continue;
            String f = Ranker.fold(t);
            if (noTag(f)) continue;
            if (f.equals(self) || !seen.add(f) || tagUi(f) || terms.containsAll(Ranker.terms(f))) continue;
            boolean brand = false;
            for (String w : f.split("[^\\p{L}]+")) {
                if (w.length() >= 4 && !terms.contains(w) && site.contains(w)) brand = true;
            }
            if (brand) continue;
            String needle = " " + f.replaceAll("[^\\p{L}\\p{N}]+", " ").trim() + " ";
            int hits = 0;
            for (int k = text.indexOf(needle); k >= 0 && hits < 50; k = text.indexOf(needle, k + 1)) hits++;
            int more = hits - linked.getOrDefault(f, 1);
            if (more < 1) continue;
            extra.put(t, more);
            out.add(t);
        }
        out.sort((x, y) -> Integer.compare(extra.get(y), extra.get(x)));
        return out;
    }

    private static List<String> keepOrder(List<String> shown, List<String> fresh) {
        if (shown == null) return fresh;
        List<String> out = new ArrayList<>(shown);
        for (String t : fresh) if (!out.contains(t) && out.size() < MAX_NICHES) out.add(t);
        return out;
    }

    private static List<String> mergeNiches(List<List<String>> lists) {
        Map<String, Integer> pagesHaving = new HashMap<>();
        Map<String, String> shown = new HashMap<>();
        for (List<String> l : lists) {
            for (String t : l) {
                String f = Ranker.fold(t);
                pagesHaving.merge(f, 1, Integer::sum);
                shown.putIfAbsent(f, t);
            }
        }
        List<String> out = new ArrayList<>();
        Set<String> used = new HashSet<>();
        for (List<String> l : lists) {
            for (String t : l) {
                String f = Ranker.fold(t);
                if (pagesHaving.get(f) >= 2 && used.add(f)) out.add(shown.get(f));
            }
        }
        int[] taken = new int[lists.size()];
        int[] kept = new int[lists.size()];
        boolean added = true;
        while (out.size() < MAX_NICHES && added) {
            added = false;
            for (int i = 0; i < lists.size() && out.size() < MAX_NICHES; i++) {
                List<String> l = lists.get(i);
                while (kept[i] < NICHE_PER_PAGE && taken[i] < l.size()) {
                    String t = l.get(taken[i]++);
                    if (used.add(Ranker.fold(t))) {
                        out.add(t);
                        kept[i]++;
                        added = true;
                        break;
                    }
                }
            }
        }
        return out.size() > MAX_NICHES ? new ArrayList<>(out.subList(0, MAX_NICHES)) : out;
    }

    private void log(String line) {
        synchronized (nicheLog) {
            nicheLog.add(line);
        }
    }

    public List<String> nicheLog() {
        synchronized (nicheLog) {
            return new ArrayList<>(nicheLog);
        }
    }

    public synchronized List<String> niches() {
        return niches;
    }

    private Dig dig;
    private boolean queryNoted;

    public void startDig(List<Result> ranked) {
        Taste t = Taste.active;
        if (t == null || ranked.isEmpty() || Ops.link(query.text) != null || !Ranker.adultSet(query.text, ranked)) return;
        List<String> keys = Taste.queryKeys(query.text);
        if (keys.isEmpty()) return;
        long now = System.currentTimeMillis();
        Dig d = null;
        synchronized (this) {
            if (queryNoted) return;
            queryNoted = true;
            if (tab == Tab.WEB) {
                String core = keys.get(0);
                List<String> cores = new ArrayList<>();
                cores.add(core);
                for (String k : t.top(saving ? 1 : 2, false, now)) {
                    if (!core.contains(k) && !k.contains(core)) cores.add(core + " " + k);
                }
                d = new Dig(meta, http, saving, cores, new HashSet<>(blockedEngines));
                dig = d;
            }
        }
        t.credit(keys, Taste.QUERY, now);
        if (d != null) {
            d.start(() -> {
                synchronized (Job.this) {
                    version++;
                    Job.this.notifyAll();
                }
            });
        }
    }

    public synchronized Dig dig() {
        return dig;
    }

    public List<String> tasteKeys(String url) {
        Taste t = Taste.active;
        if (t == null || url == null) return new ArrayList<>();
        String key = Sites.key(url);
        String title = null;
        String snippet = "";
        List<String> vocab = new ArrayList<>();
        synchronized (this) {
            for (List<Hit> page : pages) {
                for (Hit h : page) {
                    if (title == null && (Sites.key(h.url).equals(key) || h.media != null && h.media.equals(url))) {
                        title = h.title;
                        snippet = h.snippet == null ? "" : h.snippet;
                    }
                }
            }
            if (nicheRanked != null) vocab.addAll(nicheRanked);
        }
        if (title == null) return new ArrayList<>();
        String host = Sites.host(url);
        boolean adult = Ranker.adultWords(query.text) || Ranker.adultSite(host)
                || LexData.SIGN.find(Ranker.fold(title + " " + snippet + " " + url));
        if (!adult) return new ArrayList<>();
        vocab.addAll(t.known());
        vocab.addAll(Taste.queryKeys(query.text));
        List<String> keys = Taste.keysOf(title, snippet, url, vocab);
        for (String w : Taste.titleKeys(title)) if (!keys.contains(w)) keys.add(w);
        return keys;
    }

    private List<String> nicheQueries() {
        List<String> out = relatedQueries();
        if (nicheRanked == null) return out;
        String base = query.text.trim();
        List<String> terms = Ranker.terms(base);
        List<String> order = new ArrayList<>(nicheRanked);
        Taste t = Taste.active;
        if (t != null && Ranker.adultWords(base)) {
            long now = System.currentTimeMillis();
            order.sort((a, b) -> Double.compare(Math.max(0, t.weight(Taste.tag(b), now)), Math.max(0, t.weight(Taste.tag(a), now))));
        }
        for (String tag : order) addQuery(out, withQuery(base, terms, tag));
        return out;
    }

    private static String withQuery(String base, List<String> terms, String tag) {
        StringBuilder q = new StringBuilder(base);
        boolean added = false;
        for (String w : tag.split("[\\s-]+")) {
            if (w.isEmpty() || terms.contains(Ranker.fold(w))) continue;
            q.append(' ').append(w);
            added = true;
        }
        return added ? q.toString() : null;
    }

    private static final java.util.regex.Pattern JUNK_QUERY = java.util.regex.Pattern.compile(
            "[/\\\\\u2026\u203a\u00bb<>{}=_@|]|\\.\\.\\.|https?:|www\\.|\\p{L}{26,}");

    static boolean junkQuery(String q) {
        return JUNK_QUERY.matcher(q).find();
    }

    private void addQuery(List<String> out, String q) {
        if (q == null || junkQuery(q)) return;
        Set<String> mine = wordSet(q);
        Set<String> self = wordSet(query.text);
        if (mine.isEmpty() || mine.equals(self)) return;
        if (Ranker.adultWords(query.text) && !Ranker.adultWords(q)) return;
        boolean extra = false;
        for (String w : mine) if (!self.contains(w) && !plainWord(w)) extra = true;
        if (!extra && mine.containsAll(self)) return;
        for (String o : out) if (wordSet(o).equals(mine)) return;
        out.add(q);
    }

    private static Set<String> wordSet(String text) {
        Set<String> out = new HashSet<>();
        for (String w : Ranker.fold(text).split("[^\\p{L}\\p{N}]+")) if (!w.isEmpty()) out.add(w);
        return out;
    }

    private void notePhraseTags(List<String> tags, int page) {
        List<String> terms = Ranker.terms(query.text);
        if (terms.isEmpty()) return;
        synchronized (phraseTagPages) {
            for (String t : tags) {
                String f = Ranker.fold(t).replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
                List<String> words = java.util.Arrays.asList(f.split(" "));
                if (!words.containsAll(terms) || words.size() <= terms.size()) continue;
                phraseTagPages.computeIfAbsent(f, k -> new HashSet<>()).add(page);
                phraseTagShown.putIfAbsent(f, t);
            }
        }
    }

    private List<String> relatedQueries() {
        String base = query.text.trim();
        String self = Ranker.fold(base).replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
        List<String> terms = Ranker.terms(base);
        List<String> out = new ArrayList<>();
        synchronized (phraseTagPages) {
            List<String> keys = new ArrayList<>(phraseTagPages.keySet());
            keys.sort((x, y) -> {
                int c = Integer.compare(phraseTagPages.get(y).size(), phraseTagPages.get(x).size());
                return c != 0 ? c : Integer.compare(x.length(), y.length());
            });
            for (String k : keys) addQuery(out, phraseTagShown.get(k));
        }
        if (nicheRanked != null && !pages.isEmpty()) {
            List<String> texts = new ArrayList<>();
            for (Hit h : pages.get(0)) texts.add(" " + Ranker.fold(h.title + " " + (h.snippet == null ? "" : h.snippet)).replaceAll("[^\\p{L}\\p{N}]+", " ") + " ");
            for (String t : nicheRanked) {
                String needle = " " + Ranker.fold(t).replaceAll("[^\\p{L}\\p{N}]+", " ").trim() + " ";
                int seen = 0;
                for (String x : texts) if (x.contains(needle)) seen++;
                if (seen >= 2) addQuery(out, withQuery(base, terms, t));
            }
        }
        for (String p : phraseQueries()) if (!Ranker.fold(p).startsWith(self)) addQuery(out, p);
        return out;
    }

    private String nextNicheQuery() {
        if (tab != Tab.WEB || nicheRanked == null) return null;
        if (nicheUsed.size() >= (saving ? SAVER_NICHE_SEARCHES : MAX_NICHE_SEARCHES)) return null;
        for (String q : nicheQueries()) if (!nicheUsed.contains(q)) return q;
        return null;
    }

    private boolean nicheLeft() {
        return nextNicheQuery() != null;
    }

    private List<String> crowdedDomains() {
        String subject = Ranker.squash(Ranker.fold(query.text));
        Map<String, Integer> count = new HashMap<>();
        for (List<Hit> page : pages) {
            for (Hit h : page) {
                String d = domain(Sites.host(h.url));
                String l = label(d);
                if (d.isEmpty() || !shownDomains.contains(d) || l.length() >= 4 && subject.length() >= 4 && (subject.contains(l) || l.contains(subject))) continue;
                count.merge(d, 1, Integer::sum);
            }
        }
        List<String> out = new ArrayList<>(count.keySet());
        out.sort((a, b) -> Integer.compare(count.get(b), count.get(a)));
        return out;
    }

    private boolean moreNiches() {
        int n = 0;
        String text;
        List<String> crowded = crowdedDomains();
        while (n == 0 && (text = nextNicheQuery()) != null) {
            nicheUsed.add(text);
            Query nq = new Query(text);
            pages.add(new ArrayList<>());
            merged.add(null);
            int index = pages.size() - 1;
            nichePages.add(index);
            int excluded = 0;
            int words = text.trim().split("\\s+").length;
            for (Engine e : meta.runnable(nq, tab.vertical())) {
                if (blockedEngines.contains(e.id) || !STRONG_ENGINES.contains(e.id) || nicheStale.contains(e.id)) continue;
                Query eq = nq;
                Integer cap = NICHE_EXCLUDE.get(e.id);
                if (cap != null && !crowded.isEmpty()) {
                    int take = Math.min(crowded.size(), Math.max(0, e.id.equals("google") ? 31 - words : cap));
                    StringBuilder b = new StringBuilder(text.trim());
                    for (String d : crowded.subList(0, take)) b.append(" -site:").append(d);
                    Query xq = new Query(b.toString());
                    if (take > 0 && meta.runnable(xq, tab.vertical()).contains(e)) {
                        eq = xq;
                        excluded = Math.max(excluded, take);
                    }
                }
                n++;
                meta.runOne(e, eq, http, (status, batch) -> deliver(index, status, batch));
            }
            if (n == 0) {
                pages.remove(index);
                merged.remove(index);
                nichePages.remove(index);
            } else {
                log("search \"" + text + "\" on " + n + " engines" + (excluded > 0 ? ", excluding up to " + excluded + " sites" : ""));
            }
        }
        extraExpected += n;
        pageStarted = System.currentTimeMillis();
        version++;
        notifyAll();
        return n > 0;
    }

    public synchronized void awaitNiches(long ms) throws InterruptedException {
        long end = System.currentTimeMillis() + ms;
        List<String> before = niches;
        while (stepsPending() && niches == before) {
            long left = end - System.currentTimeMillis();
            if (left <= 0) return;
            wait(left);
        }
    }

    public synchronized boolean nichesPending() {
        return stepsPending();
    }

    private boolean stepsPending() {
        return nichesStarted && !nichesDone;
    }

    public synchronized List<String> similar() {
        if (pages.isEmpty() || Ops.link(query.text) != null) return new ArrayList<>();
        List<String> out = relatedQueries();
        if (out.isEmpty()) {
            for (String p : phraseQueries()) addQuery(out, p);
            for (String k : keywordQueries()) addQuery(out, k);
        }
        if (out.size() < 4) for (String s : suggested) if (out.size() < MAX_RELATED) addQuery(out, s);
        return out.size() > MAX_RELATED ? new ArrayList<>(out.subList(0, MAX_RELATED)) : out;
    }

    private List<String> phraseQueries() {
        List<String> terms = Ranker.terms(query.text);
        String self = Ranker.fold(query.text).replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
        java.util.Locale locale = query.turkish() ? java.util.Locale.forLanguageTag("tr") : java.util.Locale.ROOT;
        Map<String, Set<String>> hostsOf = new HashMap<>();
        Map<String, Map<String, Integer>> shownOf = new HashMap<>();
        for (int i = 0; i < pages.size(); i++) {
            if (nichePages.contains(i)) continue;
            for (Hit h : pages.get(i)) {
                if (h.title == null || h.url == null) continue;
                String host = bare(Sites.host(h.url));
                String site = Ranker.fold(label(domain(host)));
                String title = h.title.replaceAll("[\\(\\[].*?[\\)\\]]", " ");
                for (String seg : title.split("\\s+[-\u2013\u2014|:\u2022\u00b7\u00bb]\\s+|[|\u2022\u00bb,;?!]|\\.\\s")) {
                    String clean = seg.replaceAll("[\"\u201c\u201d\u00ab]", "").replaceAll("\\s+", " ").trim();
                    String key = Ranker.fold(clean).replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
                    int n = key.isEmpty() ? 0 : key.split(" ").length;
                    if (n < 2 || n > 5 || key.equals(self) || key.matches(".*\\d{3,}.*")) continue;
                    if (site.length() >= 4 && key.replace(" ", "").contains(site)) continue;
                    hostsOf.computeIfAbsent(key, k -> new HashSet<>()).add(host);
                    shownOf.computeIfAbsent(key, k -> new HashMap<>()).merge(clean.toLowerCase(locale), 1, Integer::sum);
                }
            }
        }
        List<String> keys = new ArrayList<>();
        for (Map.Entry<String, Set<String>> e : hostsOf.entrySet()) {
            int hosts = e.getValue().size();
            boolean about = false;
            for (String w : e.getKey().split(" ")) if (terms.contains(w)) about = true;
            if (hosts >= 3 || hosts >= 2 && about) keys.add(e.getKey());
        }
        keys.sort((x, y) -> {
            int c = Integer.compare(hostsOf.get(y).size(), hostsOf.get(x).size());
            return c != 0 ? c : Integer.compare(x.length(), y.length());
        });
        List<String> out = new ArrayList<>();
        for (String k : keys) {
            String shown = k;
            int best = 0;
            for (Map.Entry<String, Integer> e : shownOf.get(k).entrySet()) {
                if (e.getValue() > best) {
                    best = e.getValue();
                    shown = e.getKey();
                }
            }
            if (!out.contains(shown)) out.add(shown);
        }
        return out;
    }

    private List<String> keywordQueries() {
        List<String> terms = Ranker.terms(query.text);
        String name = Ranker.squash(String.join("", terms));
        java.util.Locale locale = query.turkish() ? java.util.Locale.forLanguageTag("tr") : java.util.Locale.ROOT;
        List<String> words = new ArrayList<>();
        if (topicWords != null) words.addAll(topicWords);
        Map<String, Integer> df = new HashMap<>();
        Map<String, Set<String>> titleHosts = new HashMap<>();
        Map<String, Map<String, Integer>> forms = new HashMap<>();
        for (Hit h : pages.get(0)) {
            if (!mentionsAll(h.title + " " + h.snippet + " " + h.url, terms)) continue;
            String host = bare(Sites.host(h.url));
            for (String w : Ranker.words(h.title, terms, name)) {
                df.merge(w, 1, Integer::sum);
                titleHosts.computeIfAbsent(w, k -> new HashSet<>()).add(host);
            }
            for (String raw : (h.title + " " + (h.snippet == null ? "" : h.snippet)).split("[^\\p{L}\\p{N}]+")) {
                if (raw.length() < 4) continue;
                forms.computeIfAbsent(Ranker.fold(raw), k -> new HashMap<>()).merge(raw.toLowerCase(locale), 1, Integer::sum);
            }
        }
        List<String> common = new ArrayList<>();
        for (Map.Entry<String, Integer> e : df.entrySet()) if (e.getValue() >= 2 && !words.contains(e.getKey())) common.add(e.getKey());
        common.sort((x, y) -> Integer.compare(df.get(y), df.get(x)));
        words.addAll(common);
        words.removeIf(w -> titleHosts.getOrDefault(w, java.util.Collections.emptySet()).size() < 2);
        String base = query.text.trim();
        List<String> out = new ArrayList<>();
        for (String w : words) {
            Map<String, Integer> f = forms.get(w);
            String shown = w;
            if (f != null) {
                int best = 0;
                for (Map.Entry<String, Integer> e : f.entrySet()) {
                    if (e.getValue() > best) {
                        best = e.getValue();
                        shown = e.getKey();
                    }
                }
            }
            String r = base + " " + shown;
            if (!out.contains(r)) out.add(r);
        }
        return out;
    }

    private static boolean mentionsAll(String text, List<String> terms) {
        String f = Ranker.fold(text);
        String sq = Ranker.squash(f);
        for (String t : terms) if (!f.contains(t) && !sq.contains(t)) return false;
        return !terms.isEmpty();
    }

    private boolean exploreLeft() {
        if (tab != Tab.WEB || Ops.parse(query.text).any()) return false;
        if (exploreRounds >= (saving ? 3 : MAX_EXPLORE) || googleHosts.isEmpty() && otherHosts.isEmpty()) return false;
        if (!exploring) return true;
        return explorePending > 0 || exploreFound >= 2;
    }

    private boolean moreExplore() {
        exploring = true;
        shownAtMore = shown;
        exploreRounds++;
        exploreStats.clear();
        exploreFound = 0;
        int words = Math.max(1, query.text.trim().split("\\s+").length);
        List<String> order = new ArrayList<>(googleHosts);
        for (String h : otherHosts) if (!order.contains(h)) order.add(h);
        Set<String> drop = new HashSet<>(order);
        pages.add(new ArrayList<>());
        merged.add(null);
        int index = pages.size() - 1;
        lastPageHits = 0;
        int n = 0;
        for (Engine e : meta.runnable(new Query(query.text), Engine.Vertical.WEB)) {
            Integer cap = EXCLUDE_CAP.get(e.id);
            if (cap == null || blockedEngines.contains(e.id)) continue;
            int take = Math.min(order.size(), Math.max(0, e.id.equals("google") ? 31 - words : cap));
            String text = exploreQueries.get(e.id);
            if (text == null) {
                StringBuilder q = new StringBuilder(query.text.trim());
                for (String h : order.subList(0, take)) q.append(" -site:").append(h);
                text = q.toString();
                exploreQueries.put(e.id, text);
            }
            Query xq = new Query(text, exploreRounds);
            if (!meta.runnable(xq, Engine.Vertical.WEB).contains(e)) continue;
            n++;
            String id = e.id;
            int round = exploreRounds;
            exploreStats.put(id, "excluding " + take + ", waiting");
            meta.runOne(e, xq, http, (status, batch) -> {
                int back = batch == null ? 0 : batch.size();
                if (batch != null) batch.removeIf(h -> drop.contains(bare(Sites.host(h.url))));
                synchronized (Job.this) {
                    if (round != exploreRounds) {
                        deliver(index, status, batch);
                        return;
                    }
                    explorePending--;
                    if (batch != null) {
                        Set<String> fresh = new HashSet<>();
                        for (Hit h : batch) fresh.add(bare(Sites.host(h.url)));
                        exploreFound += fresh.size();
                    }
                    exploreStats.put(id, "excluding " + take + ", back " + back + ", new " + (batch == null ? 0 : batch.size())
                            + (status.error == null ? "" : ", " + status.error));
                }
                deliver(index, status, batch);
            });
        }
        if (n == 0) {
            pages.remove(index);
            merged.remove(index);
            exploreRounds = MAX_EXPLORE;
            return moreRelated();
        }
        explorePending = n;
        extraExpected += n;
        pageStarted = System.currentTimeMillis();
        version++;
        notifyAll();
        return true;
    }

    static String bare(String host) {
        if (host == null) return "";
        return host.startsWith("www.") ? host.substring(4) : host;
    }

    private boolean moreRelated() {
        if (!relating) {
            relating = true;
            related = null;
        }
        List<String> words = relatedWords();
        int n = 0;
        while (n == 0 && relatedNext < words.size()) {
            Query rq = new Query(words.get(relatedNext++));
            pages.add(new ArrayList<>());
            merged.add(null);
            int index = pages.size() - 1;
            lastPageHits = 0;
            for (Engine e : meta.runnable(rq, tab.vertical())) {
                if (blockedEngines.contains(e.id) || !RELATED_ENGINES.contains(e.id)) continue;
                n++;
                meta.runOne(e, rq, http, (status, batch) -> deliver(index, status, batch));
            }
            if (n == 0) {
                pages.remove(index);
                merged.remove(index);
            }
        }
        extraExpected += n;
        pageStarted = System.currentTimeMillis();
        version++;
        notifyAll();
        return n > 0;
    }

    public synchronized String relatedQuery() {
        String ex = exploreRounds == 0 ? null : "new sites round " + exploreRounds + " " + exploreStats;
        if (relating && relatedNext > 0) return related.get(relatedNext - 1) + (ex == null ? "" : " | last " + ex);
        return ex;
    }

    static final String VIDEO_COVERS = "googlevid";

    public void attachVideoCovers() {
        if (tab != Tab.IMAGES) return;
        Engine engine = null;
        for (Engine e : meta.runnable(query, Engine.Vertical.VIDEOS)) if (e.id.equals(VIDEO_COVERS)) engine = e;
        if (engine == null) return;
        Engine run = engine;
        synchronized (this) {
            expected++;
        }
        Thread t = new Thread(() -> {
            long t0 = System.nanoTime();
            List<Hit> hits = new ArrayList<>();
            String error = null;
            try {
                for (Hit h : run.search(query, http)) {
                    if (h.go != null || h.thumb == null) continue;
                    hits.add(new Hit(VIDEO_COVERS, hits.size(), h.url, h.title, null, null, h.thumb, h.thumb, h.duration, null));
                }
            } catch (java.io.IOException | RuntimeException e) {
                error = e.getClass().getSimpleName() + ": " + e.getMessage();
            }
            deliver(0, new Meta.Status(VIDEO_COVERS, hits.size(), (System.nanoTime() - t0) / 1_000_000, error, false), hits);
        }, "mojinga-videocovers");
        t.setDaemon(true);
        t.start();
    }

    public void attachSites(Job web) {
        attachSites(() -> web, false);
    }

    public void attachSites(java.util.function.Supplier<Job> later, boolean afterOwn) {
        if (tab.vertical() == Engine.Vertical.WEB) return;
        int own;
        synchronized (this) {
            own = expected;
            expected += 2;
        }
        Thread t = new Thread(() -> {
            long t0 = System.nanoTime();
            List<Hit> hits = new ArrayList<>();
            Set<String> sent = new HashSet<>();
            boolean[] early = {false};
            int[] firstCount = {0};
            try {
                if (afterOwn) {
                    long until = System.currentTimeMillis() + 8000;
                    synchronized (this) {
                        while (statuses.size() < own && System.currentTimeMillis() < until) wait(250);
                    }
                }
                Job web = later.get();
                long end = System.currentTimeMillis() + 6000;
                int v = -1;
                while (!web.settled() && System.currentTimeMillis() < end) {
                    web.await(v, 400);
                    v = web.version();
                }
                hits = SiteMedia.collect(web.ranked(0.5), http, tab == Tab.VIDEOS, Ops.parse(query.text).terms, first -> {
                    for (Hit h : first) sent.add(h.media != null ? h.media : h.thumb);
                    early[0] = true;
                    firstCount[0] = first.size();
                    deliver(0, new Meta.Status(SiteMedia.ID, first.size(), (System.nanoTime() - t0) / 1_000_000, null, false), first);
                });
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (RuntimeException ignored) {
            }
            List<Hit> rest = new ArrayList<>();
            for (Hit h : hits) if (!sent.contains(h.media != null ? h.media : h.thumb)) rest.add(h.at(firstCount[0] + rest.size()));
            if (!early[0]) deliver(0, new Meta.Status(SiteMedia.ID, 0, (System.nanoTime() - t0) / 1_000_000, null, false), new ArrayList<>());
            deliver(0, new Meta.Status(SiteMedia.ID, rest.size(), (System.nanoTime() - t0) / 1_000_000, null, false), rest);
        }, "mojinga-sites");
        t.setDaemon(true);
        t.start();
    }

    public synchronized boolean retry(String engineId) {
        boolean blocked = false;
        for (Meta.Status st : statuses) {
            if (st.engine.equals(engineId) && st.blocked) blocked = true;
        }
        if (!blocked && !meta.blockedRest(engineId)) return false;
        meta.wake(engineId);
        statuses.removeIf(st -> st.engine.equals(engineId));
        List<Query> qs = new ArrayList<>();
        qs.add(query);
        if (tab == Tab.FORUMS) qs.add(new Query(query.text + " forum"));
        for (Engine e : meta.runnable(query, tab.vertical())) {
            if (!e.id.equals(engineId)) continue;
            for (Query q : qs) meta.runOne(e, q, http, (status, batch) -> deliver(0, status, batch));
        }
        version++;
        notifyAll();
        return true;
    }

    public synchronized boolean settled() {
        if (done()) return true;
        long age = System.currentTimeMillis() - started;
        if (age >= SETTLE_MAX_MS) return true;
        if (tab == Tab.IMAGES && expected > 1 && statuses.stream().noneMatch(st -> st.engine.equals("googleimg"))) {
            boolean other = statuses.stream().anyMatch(st -> st.engine.equals("bingimg") && st.count > 0);
            return age >= (other ? IMAGES_GOOGLE_WAIT_MS : 9000);
        }
        int main = 0, fast = 0, any = 0;
        boolean cached = false;
        for (Meta.Status st : statuses) {
            any += st.count;
            if (MAINSTREAM.contains(st.engine) && st.count > 0) {
                main++;
                if (st.ms < CACHED_MS) cached = true;
            }
            if (FAST.contains(st.engine)) fast++;
        }
        if (cached || main >= 2 || main >= 1 && fastExpected > 0 && fast >= fastExpected) return true;
        if (main >= 1 && age >= EARLY_SHOW_MS) return true;
        if (any >= ANY_SHOW_HITS && age >= ANY_SHOW_MS) return true;
        return age >= SETTLE_MIN_MS && statuses.size() * 10 >= expected * 6;
    }

    public synchronized void stop() {
        if (stopped) return;
        stoppedEarly = !done();
        stopped = true;
    }

    public boolean stopped() {
        return stopped;
    }

    public boolean stoppedEarly() {
        return stopped && stoppedEarly;
    }

    public void resume() {
        stopped = false;
    }

    public synchronized void unfreeze() {
        frozen = null;
    }

    public synchronized List<Hit> rawHits() {
        List<Hit> out = new ArrayList<>();
        for (List<Hit> p : pages) out.addAll(p);
        return out;
    }

    public synchronized int page() {
        return pages.size();
    }

    public synchronized int version() {
        return version;
    }

    public synchronized boolean done() {
        return statuses.size() >= expected && extraDone >= extraExpected;
    }

    public synchronized boolean ready() {
        return done() || settled() && System.currentTimeMillis() - pageStarted >= READY_MS;
    }

    public synchronized void pause(long ms) throws InterruptedException {
        long end = System.currentTimeMillis() + ms;
        while (!done()) {
            long left = end - System.currentTimeMillis();
            if (left <= 0) return;
            wait(left);
        }
    }

    public synchronized void await(int seen, long ms) throws InterruptedException {
        long end = System.currentTimeMillis() + ms;
        boolean wasSettled = settled();
        boolean wasReady = ready();
        while (version == seen && (!done() || stepsPending())) {
            if (!wasSettled && settled() || !wasReady && ready()) return;
            long left = end - System.currentTimeMillis();
            if (left <= 0) return;
            wait(wasSettled && wasReady ? left : Math.min(left, 250));
        }
    }

    public synchronized List<Meta.Status> statuses() {
        return new ArrayList<>(statuses);
    }

    public List<Result> ranked(double indie) {
        return ranked(indie, null);
    }

    public List<Result> ranked(double indie, Ranker.Rules rules) {
        return ranked(indie, rules, 0);
    }

    private static final long RANK_CACHE_MS = 2000;
    private String rankKey;
    private List<Result> rankCache;
    private long rankAt;
    public volatile long lastRankMs = -1;

    private List<Result> webCached(double indie, Ranker.Rules rules, int rulesRev) {
        String key;
        long now = System.currentTimeMillis();
        synchronized (this) {
            key = version + "/" + indie + "/" + rulesRev + "/" + (rules == null) + "/"
                    + (dig == null ? -1 : System.identityHashCode(dig.endorsed()));
            if (key.equals(rankKey) && now - rankAt < RANK_CACHE_MS) return new ArrayList<>(rankCache);
        }
        long t0 = System.nanoTime();
        List<Result> fresh = web(indie, rules);
        lastRankMs = (System.nanoTime() - t0) / 1_000_000;
        synchronized (this) {
            rankKey = key;
            rankCache = fresh;
            rankAt = now;
        }
        return new ArrayList<>(fresh);
    }

    private volatile long rankedAt;

    public long rankedAt() {
        return rankedAt;
    }

    public List<Result> ranked(double indie, Ranker.Rules rules, int rulesRev) {
        boolean media = tab.vertical() != Engine.Vertical.WEB;
        List<Result> out = hold(media ? media(rules) : webCached(indie, rules, rulesRev), media ? FREEZE_MEDIA : FREEZE_WEB);
        rankedAt = System.currentTimeMillis();
        synchronized (this) {
            shown = out.size();
        }
        for (Result r : out) shownDomains.add(domain(r.host));
        return out;
    }

    private static String keyOf(Result r) {
        return r.media != null ? r.media : r.key;
    }

    private List<Result> hold(List<Result> fresh, int size) {
        List<String> keep;
        synchronized (this) {
            if (frozen == null) {
                if (fresh.isEmpty() || !settled() || !freezable()) return fresh;
                frozen = new ArrayList<>();
                for (int i = 0; i < Math.min(size, fresh.size()); i++) frozen.add(keyOf(fresh.get(i)));
                return fresh;
            }
            keep = frozen;
        }
        Map<String, Result> byKey = new HashMap<>();
        for (Result r : fresh) byKey.put(keyOf(r), r);
        List<Result> out = new ArrayList<>(fresh.size());
        Set<String> placed = new HashSet<>();
        for (String k : keep) {
            Result r = byKey.get(k);
            if (r != null && placed.add(k)) out.add(r);
        }
        for (Result r : fresh) {
            if (placed.add(keyOf(r))) out.add(r);
        }
        return out;
    }

    private synchronized boolean freezable() {
        if (done() || tab.vertical() != Engine.Vertical.WEB) return true;
        if (System.currentTimeMillis() - started >= FREEZE_WAIT_MS) return true;
        for (Meta.Status st : statuses) if (MAINSTREAM.contains(st.engine) && st.count > 0) return true;
        return false;
    }

    public synchronized String topic() {
        return topic;
    }

    private List<Result> web(double indie, Ranker.Rules rules) {
        List<List<Result>> bases = new ArrayList<>();
        boolean mainstreamLive = false;
        Map<String, Integer> dug;
        synchronized (this) {
            dug = dig == null ? null : dig.endorsed();
            for (int i = 0; i < pages.size(); i++) {
                if (merged.get(i) == null) {
                    List<List<Hit>> one = new ArrayList<>();
                    one.add(new ArrayList<>(pages.get(i)));
                    merged.set(i, meta.ranker().merge(one));
                }
                bases.add(merged.get(i));
            }
            for (Meta.Status st : statuses) {
                if ((st.engine.equals("bing") || st.engine.equals("ddg") || st.engine.equals("google")) && st.count > 0) mainstreamLive = true;
            }
        }
        List<Result> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (List<Result> base : bases) {
            List<Result> ranked = meta.ranker().rank(query, base, indie, rules, mainstreamLive, dug);
            if (base == bases.get(0)) {
                String t = Ranker.lastTopic;
                List<String> tw = Ranker.lastTopicWords;
                synchronized (this) {
                    topic = t;
                    if (tw != null && related == null) topicWords = tw;
                }
            }
            for (Result r : ranked) {
                if (tab == Tab.FORUMS && r.kind != Sites.Kind.FORUM && !r.host.endsWith("reddit.com")) continue;
                if (seen.add(Sites.key(r.url))) out.add(r);
            }
        }
        dropShadows(out);
        if (tab == Tab.WEB) capSites(out, query.text);
        String link = tab == Tab.WEB ? Ops.link(query.text) : null;
        if (link != null) {
            String key = Sites.key(link);
            Result own = null;
            for (Result r : out) if (r.key.equals(key)) own = r;
            if (own == null) {
                String path = link.replaceFirst("(?i)^https?://[^/]+/?", "").replaceFirst("[?#].*$", "").replaceFirst("/$", "");
                String name = path;
                try {
                    name = java.net.URLDecoder.decode(path.replace("+", "%2B"), "UTF-8");
                } catch (java.io.UnsupportedEncodingException | IllegalArgumentException e) {
                    name = path;
                }
                own = new Result(new Hit("", 0, link, name.isEmpty() ? Sites.host(link) : name, null, null));
                own.kind = Sites.classify(own.url, own.title);
            } else {
                out.remove(own);
            }
            out.add(0, own);
        }
        return out;
    }

    static void dropShadows(List<Result> out) {
        Map<String, List<Result>> real = new HashMap<>();
        for (Result r : out) {
            if (r.go == null && r.url != null && !r.url.contains("#mjg-")) real.computeIfAbsent(Ranker.siteKey(r.host), k -> new ArrayList<>()).add(r);
        }
        out.removeIf(r -> {
            if (r.go == null || r.url == null) return false;
            List<Result> same = real.get(Ranker.siteKey(r.host));
            if (same == null) return false;
            String base = bareUrl(r.url);
            String t = titleKey(r.title);
            for (Result o : same) {
                if (base.equals(bareUrl(o.url))) return true;
                if (t.length() >= 6 && t.equals(titleKey(o.title))) return true;
            }
            return false;
        });
    }

    private static String bareUrl(String url) {
        return url.toLowerCase(java.util.Locale.ROOT).replaceFirst("#.*$", "").replaceFirst("^https?://(www\\.|m\\.)?", "")
                .replaceFirst("/+$", "");
    }

    private static String titleKey(String title) {
        if (title == null) return "";
        String t = Ranker.fold(title).split("\\s+[|\u2013\u2014\u00b7-]\\s+")[0];
        return t.replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
    }

    private static String withoutLang(String url) {
        String u = url.toLowerCase(java.util.Locale.ROOT).replaceFirst("^https?://(www\\.)?", "")
                .replaceFirst("^([^/]+)/[a-z]{2}(?:[-_][a-z]{2})?(?=/|$|[?#])", "$1");
        return u.replaceFirst("/+(?=$|[?#])", "");
    }

    public static void capSites(List<Result> out, String text) {
        String subject = Ranker.squash(Ranker.fold(text));
        boolean tr = new Query(text).turkish();
        Set<String> plain = new HashSet<>();
        for (Result r : out) if (Ranker.langOf(r) == null) plain.add(Ranker.siteKey(r.host));
        out.removeIf(r -> {
            String lang = Ranker.langOf(r);
            return lang != null && !(tr && lang.equals("tr")) && plain.contains(Ranker.siteKey(r.host));
        });
        if (tr) {
            Set<String> local = new HashSet<>();
            for (Result r : out) if ("tr".equals(Ranker.langOf(r))) local.add(withoutLang(r.url));
            out.removeIf(r -> Ranker.langOf(r) == null && local.contains(withoutLang(r.url)));
        }
        Set<String> keys = new HashSet<>();
        for (Result r : out) keys.add(Ranker.siteKey(r.host));
        Map<String, Integer> count = new HashMap<>();
        java.util.Iterator<Result> it = out.iterator();
        while (it.hasNext()) {
            Result r = it.next();
            String k = Ranker.siteKey(r.host);
            String b = Ranker.brandKey(r.title);
            if (b != null && !b.equals(k) && keys.contains(b)) k = b;
            String l = k.indexOf('.') < 0 ? k : k.substring(0, k.indexOf('.'));
            if (l.length() >= 4 && subject.length() >= 4 && (subject.contains(l) || l.contains(subject))) continue;
            if (count.merge(k, 1, Integer::sum) > MAX_PER_SITE) it.remove();
        }
    }

    private static final java.util.regex.Pattern YT_PAGE = java.util.regex.Pattern.compile(
            "^https?://(?:www\\.|m\\.)?(?:youtube\\.com/(?:watch\\?(?:.*&)?v=|shorts/)|youtu\\.be/)([A-Za-z0-9_-]{11})");
    private static final java.util.regex.Pattern YT_IMG = java.util.regex.Pattern.compile(
            "^https?://i\\d?\\.ytimg\\.com/(?:vi|vi_webp)/([A-Za-z0-9_-]{11})/");

    private Hit ownCover(Hit h) {
        if (tab != Tab.IMAGES || h.media == null) return h;
        java.util.regex.Matcher p = YT_PAGE.matcher(h.url);
        java.util.regex.Matcher m = YT_IMG.matcher(h.media);
        if (!p.find() || !m.find() || p.group(1).equals(m.group(1))) return h;
        String own = "https://i.ytimg.com/vi/" + p.group(1) + "/hqdefault.jpg";
        return new Hit(h.engine, h.position, h.url, h.title, h.snippet, h.date, own, own, h.duration, h.go);
    }

    private List<Result> media(Ranker.Rules rules) {
        List<List<Hit>> snapshot = new ArrayList<>();
        synchronized (this) {
            for (List<Hit> p : pages) snapshot.add(new ArrayList<>(p));
        }
        List<Result> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        Map<String, Integer> perPage = new HashMap<>();
        List<String> drops = new ArrayList<>();
        List<Hit> later = new ArrayList<>();
        boolean similar = tab == Tab.SIMILAR;
        Ops ops = Ops.parse(similar ? "" : query.text);
        List<String> texts = new ArrayList<>();
        for (List<Hit> page : snapshot) for (Hit h : page) texts.add(h.title + " " + h.url);
        List<String> terms = Ranker.correct(ops.terms, texts);
        Map<String, int[]> tally = new HashMap<>();
        List<Hit> covers = new ArrayList<>();
        for (List<Hit> page : snapshot) {
            for (Hit h : page) {
                if (tab == Tab.IMAGES && h.engine.equals(VIDEO_COVERS)) {
                    covers.add(h);
                    continue;
                }
                int[] t = tally.computeIfAbsent(h.engine, k -> new int[2]);
                t[1]++;
                if (matches(h, terms)) t[0]++;
            }
        }
        Set<String> strict = new HashSet<>();
        for (Map.Entry<String, int[]> e : tally.entrySet()) {
            if (e.getValue()[0] * 10 >= e.getValue()[1] * 3) strict.add(e.getKey());
        }
        boolean othersMatch = false;
        for (Map.Entry<String, int[]> e : tally.entrySet()) {
            if (!e.getKey().startsWith("bing") && !WEAK_MEDIA.contains(e.getKey()) && e.getValue()[0] >= 3) othersMatch = true;
        }
        if (othersMatch) {
            strict.add(ALL_WORDS);
            for (Map.Entry<String, int[]> e : tally.entrySet()) {
                if (e.getKey().startsWith("bing") && e.getValue()[0] * 10 < e.getValue()[1]) strict.add(e.getKey());
            }
        }
        for (List<Hit> page : snapshot) {
            Map<String, List<Hit>> byEngine = new java.util.LinkedHashMap<>();
            List<Engine> vertical = meta.engines(tab.vertical());
            if (!vertical.isEmpty()) byEngine.put(vertical.get(0).id, new ArrayList<>());
            byEngine.put(SiteMedia.ID, new ArrayList<>());
            for (Engine e : vertical) byEngine.putIfAbsent(e.id, new ArrayList<>());
            boolean hadWeak = byEngine.remove("openverse") != null | byEngine.remove("sepia") != null;
            List<Hit> weak = hadWeak ? new ArrayList<>() : null;
            for (Hit h : page) {
                List<Hit> l = byEngine.get(h.engine);
                if (l != null) l.add(h);
                else if (weak != null && WEAK_MEDIA.contains(h.engine)) weak.add(h);
            }
            for (List<Hit> l : byEngine.values()) l.sort((a, b) -> Integer.compare(a.position, b.position));
            for (List<Hit> l : byEngine.values()) {
                Set<String> owned = new HashSet<>();
                for (Hit h : l) if (ownCoverOf(h)) owned.add(pageKey(h.url));
                if (owned.isEmpty()) continue;
                List<Hit> first = new ArrayList<>(), rest = new ArrayList<>();
                for (Hit h : l) (ownCoverOf(h) || !owned.contains(pageKey(h.url)) ? first : rest).add(h);
                l.clear();
                l.addAll(first);
                l.addAll(rest);
            }
            List<List<Hit>> order = new ArrayList<>(byEngine.values());
            boolean any = true;
            for (int round = 0; any || weak != null; round++) {
                if (!any) {
                    weak.sort((a, b) -> Integer.compare(a.position, b.position));
                    order = java.util.Collections.singletonList(weak);
                    weak = null;
                    round = 0;
                }
                any = false;
                for (List<Hit> l : order) {
                    if (round >= l.size()) continue;
                    any = true;
                    Hit h = ownCover(l.get(round));
                    if (ops.url != null && h.engine.startsWith("bing") && !matches(h, terms)) {
                        drops.add("url-words " + h.engine + " | " + h.url + " | " + h.title);
                        continue;
                    }
                    if (!relevant(h, terms, strict)) {
                        int[] t = tally.get(h.engine);
                        boolean trusted = !h.engine.startsWith("bing") && !WEAK_MEDIA.contains(h.engine)
                                && t != null && t[1] > 0 && t[0] * 10 >= t[1] * 3;
                        if (trusted) later.add(h);
                        else drops.add("relevance " + h.engine + " | " + h.url + " | " + h.title);
                        continue;
                    }
                    if (!ops.accepts(h.title, "", h.url, Sites.host(h.url))) {
                        drops.add("operators " + h.engine + " | " + h.url + " | " + h.title);
                        continue;
                    }
                    String key = h.media != null ? h.media : Sites.key(h.url);
                    if (seen.contains(key)) continue;
                    String pageId = pageKey(h.url);
                    if (!h.engine.equals(SiteMedia.ID) && perPage.getOrDefault(pageId, 0) >= capFor(pageId)) {
                        drops.add("page-cap " + h.engine + " | " + h.url + " | " + h.title);
                        continue;
                    }
                    seen.add(key);
                    if (!h.engine.equals(SiteMedia.ID)) perPage.merge(pageId, 1, Integer::sum);
                    Result r = meta.ranker().merge(java.util.Collections.singletonList(
                            java.util.Collections.singletonList(h))).get(0);
                    if (rules != null && rules.factor(r.host) <= 0) {
                        drops.add("site-rule " + h.engine + " | " + h.url + " | " + h.title);
                        continue;
                    }
                    out.add(r);
                }
            }
        }
        covers.sort((a, b) -> Integer.compare(a.position, b.position));
        for (Hit h : covers) {
            if (!ops.accepts(h.title, "", h.url, Sites.host(h.url))) {
                drops.add("operators " + h.engine + " | " + h.url + " | " + h.title);
                continue;
            }
            if (seen.contains(h.media)) continue;
            String pageId = pageKey(h.url);
            if (perPage.getOrDefault(pageId, 0) >= capFor(pageId)) {
                drops.add("page-cap " + h.engine + " | " + h.url + " | " + h.title);
                continue;
            }
            seen.add(h.media);
            perPage.merge(pageId, 1, Integer::sum);
            Result r = meta.ranker().merge(java.util.Collections.singletonList(java.util.Collections.singletonList(h))).get(0);
            if (rules != null && rules.factor(r.host) <= 0) {
                drops.add("site-rule " + h.engine + " | " + h.url + " | " + h.title);
                continue;
            }
            out.add(r);
        }
        for (Hit h : later) {
            if (!ops.accepts(h.title, "", h.url, Sites.host(h.url))) {
                drops.add("operators " + h.engine + " | " + h.url + " | " + h.title);
                continue;
            }
            String key = h.media != null ? h.media : Sites.key(h.url);
            if (seen.contains(key)) continue;
            String pageId = pageKey(h.url);
            if (perPage.getOrDefault(pageId, 0) >= capFor(pageId)) {
                drops.add("page-cap " + h.engine + " | " + h.url + " | " + h.title);
                continue;
            }
            seen.add(key);
            perPage.merge(pageId, 1, Integer::sum);
            Result r = meta.ranker().merge(java.util.Collections.singletonList(java.util.Collections.singletonList(h))).get(0);
            if (rules != null && rules.factor(r.host) <= 0) {
                drops.add("site-rule " + h.engine + " | " + h.url + " | " + h.title);
                continue;
            }
            out.add(r);
        }
        lastDrops = drops;
        return out;
    }

    private volatile List<String> lastDrops = java.util.Collections.emptyList();

    public List<String> drops() {
        return lastDrops;
    }

    private static final int MAX_PER_PAGE = 2;
    private static final java.util.regex.Pattern TIKTOK_VIDEO = java.util.regex.Pattern.compile("/@[^/]*/video/(\\d{10,25})");

    private static final java.util.regex.Pattern SINGLE_COVER = java.util.regex.Pattern.compile(
            "^(tiktok\\.com/video/|youtube\\.com/(watch|shorts)|youtu\\.be/|instagram\\.com/(reel|p|tv)/)");

    static int capFor(String pageId) {
        return SINGLE_COVER.matcher(pageId).find() ? 1 : MAX_PER_PAGE;
    }

    private static final java.util.regex.Pattern COVER_ID = java.util.regex.Pattern.compile("[?&]itemId=(\\d{10,25})");

    static boolean ownCoverOf(Hit h) {
        if (h.media == null) return false;
        java.util.regex.Matcher c = COVER_ID.matcher(h.media);
        return c.find() && h.url.contains("/video/" + c.group(1));
    }

    private static final java.util.regex.Pattern INSTAGRAM_POST = java.util.regex.Pattern.compile("/(reels?|p|tv)/([A-Za-z0-9_-]{5,})");

    static String pageKey(String url) {
        String host = Sites.host(url);
        if (host != null && (host.equals("tiktok.com") || host.endsWith(".tiktok.com"))) {
            java.util.regex.Matcher m = TIKTOK_VIDEO.matcher(url);
            if (m.find()) return "tiktok.com/video/" + m.group(1);
        }
        if (host != null && (host.equals("instagram.com") || host.endsWith(".instagram.com"))) {
            java.util.regex.Matcher m = INSTAGRAM_POST.matcher(url);
            if (m.find()) return "instagram.com/" + (m.group(1).equals("p") ? "p" : "reel") + "/" + m.group(2);
        }
        return Sites.key(url);
    }

    private boolean relevant(Hit h, List<String> terms, Set<String> strict) {
        if (terms.isEmpty() || h.engine.equals(SiteMedia.ID)) return true;
        if (h.engine.startsWith("bing") && strict.contains(ALL_WORDS) && terms.size() >= 2 && terms.size() <= 4) return allIn(h, terms);
        if (h.engine.startsWith("bing") && !strict.contains(h.engine)) return true;
        if (h.engine.equals("sepia")) return allWords(h.title, terms);
        return matches(h, terms);
    }

    private static final String ALL_WORDS = "\nall";

    private static boolean allIn(Hit h, List<String> terms) {
        String hay = Ranker.fold(h.title + " " + h.url);
        for (String t : terms) if (t.length() <= 3 ? !Ranker.word(hay, t) : !hay.contains(t)) return false;
        return true;
    }

    private static boolean allWords(String title, List<String> terms) {
        String hay = Ranker.fold(title);
        for (String t : terms) if (!Ranker.word(hay, t)) return false;
        return true;
    }

    private static boolean matches(Hit h, List<String> terms) {
        if (terms.isEmpty()) return true;
        String hay = Ranker.fold(h.title + " " + h.url);
        String squashed = Ranker.squash(hay);
        int hit = 0;
        for (String t : terms) {
            if (t.length() <= 3 ? Ranker.word(hay, t) : hay.contains(t) || t.length() >= 5 && squashed.contains(t)) hit++;
        }
        return hit * 2 >= terms.size();
    }
}
