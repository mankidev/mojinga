package com.mojinga.ui;

import android.content.Context;
import android.net.Uri;
import android.util.LruCache;
import android.webkit.WebResourceResponse;

import com.grack.nanojson.JsonStringWriter;
import com.grack.nanojson.JsonWriter;
import com.mojinga.engine.Engine;
import com.mojinga.search.Dig;
import com.mojinga.search.Hit;
import com.mojinga.search.Http;
import com.mojinga.search.Job;
import com.mojinga.search.Meta;
import com.mojinga.search.Result;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

final class Local {
    static final String HOST = "mojinga.local";
    static final String BASE = "https://" + HOST + "/";
    private static final int MAX_RESULTS = 400;
    private static final long POLL_MS = 6000;

    private final Context ctx;
    private final Meta meta;
    private final Http http;
    private final Prefs prefs;
    private final Map<String, Job> jobs = new LinkedHashMap<String, Job>(8, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Job> eldest) {
            return size() > 24;
        }
    };
    private final LruCache<String, byte[]> icons = new LruCache<>(300);
    private final Http iconHttp = new Http(null, 2500);

    Local(Context ctx, Meta meta, Http http, Prefs prefs) {
        this.ctx = ctx.getApplicationContext();
        this.meta = meta;
        this.http = http;
        this.prefs = prefs;
    }

    static boolean owns(Uri uri) {
        return uri != null && HOST.equals(uri.getHost());
    }

    static String searchUrl(String query, String tab) {
        return BASE + "search?q=" + Uri.encode(query) + (tab == null || tab.equals("web") ? "" : "&tab=" + tab);
    }

    static String queryOf(String url) {
        if (url == null || !url.startsWith(BASE + "search")) return null;
        return Uri.parse(url).getQueryParameter("q");
    }

    synchronized void retry(String engineId) {
        for (Job j : jobs.values()) j.retry(engineId);
    }

    synchronized void dropJobs() {
        jobs.clear();
        meta.forget();
    }

    synchronized void forget() {
        jobs.clear();
        typed = null;
        icons.evictAll();
        iconLoads.clear();
    }

    List<String> picked(String page, String target) {
        if (page == null || target == null) return new java.util.ArrayList<>();
        Uri p = Uri.parse(page);
        if (!owns(p) || !"/search".equals(p.getPath())) return new java.util.ArrayList<>();
        String q = p.getQueryParameter("q");
        if (q == null) return new java.util.ArrayList<>();
        Job.Tab tab = tabOf(p.getQueryParameter("tab"));
        Job job;
        synchronized (this) {
            job = jobs.get(tab + "\n" + q.trim());
        }
        return job == null ? new java.util.ArrayList<>() : job.tasteKeys(target);
    }

    WebResourceResponse handle(Uri uri) {
        String path = uri.getPath() == null ? "/" : uri.getPath();
        try {
            switch (path) {
                case "/":
                case "":
                    return page("home.html");
                case "/search":
                    wakePolls();
                    Jank.search("search page " + uri.getQueryParameter("tab"));
                    return results(early(uri));
                case "/view":
                    return page("view.html");
                case "/api/state":
                    return state(uri);
                case "/api/pref":
                    return pref(uri);
                case "/api/site":
                    return site(uri);
                case "/api/debug":
                    return debug(uri);
                case "/api/warm":
                    warm();
                    return respond("application/json", "{}".getBytes(StandardCharsets.UTF_8), 200, "OK");
                case "/api/prefetch":
                    if ("1".equals(uri.getQueryParameter("full"))) prefetchJob(uri.getQueryParameter("q"), tabOf(uri.getQueryParameter("tab")));
                    else prefetch(uri.getQueryParameter("q"));
                    return respond("application/json", "{}".getBytes(StandardCharsets.UTF_8), 200, "OK");
                case "/api/icon":
                    return icon(uri.getQueryParameter("h"));
                case "/api/bench":
                    return bench(uri);
                case "/api/jank":
                    if (!com.mojinga.Dev.ON) return status(404, "Not Found");
                    return jank(uri);
                case "/api/subniche":
                    return subniche(uri);
                case "/api/thumb":
                    return thumb(uri.getQueryParameter("u"));
                default:
                    if (path.matches("/engines/[a-z]{2,12}\\.png")) return asset(path.substring(1), "image/png");
                    return status(404, "Not Found");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            if (Jank.ON) Jank.mark("http 503 interrupted " + path + "?" + uri.getEncodedQuery());
            return status(503, "Interrupted");
        } catch (IOException e) {
            if (Jank.ON) Jank.mark("http 500 " + e + " " + path + "?" + uri.getEncodedQuery());
            return status(500, "Error");
        } catch (RuntimeException e) {
            if (Jank.ON) {
                java.io.StringWriter sw = new java.io.StringWriter();
                e.printStackTrace(new java.io.PrintWriter(sw));
                Jank.mark("http crash " + path + " " + sw.toString().replace('\n', ' ').replace('\t', ' '));
            }
            throw e;
        }
    }

    private static volatile int navEpoch;

    static void wakePolls() {
        navEpoch++;
    }

    private interface Waiter {
        void await(long ms) throws InterruptedException;
    }

    private static boolean waitSliced(int epoch, Waiter w) throws InterruptedException {
        long end = System.currentTimeMillis() + POLL_MS;
        while (true) {
            long left = end - System.currentTimeMillis();
            if (left <= 0) return true;
            long slice = Math.min(left, 300);
            long t0 = System.currentTimeMillis();
            w.await(slice);
            if (navEpoch != epoch) {
                if (Jank.ON) Jank.mark("poll released by navigation");
                return false;
            }
            if (System.currentTimeMillis() - t0 < slice) return true;
        }
    }

    private WebResourceResponse asset(String name, String mime) {
        try (InputStream in = ctx.getAssets().open(name)) {
            return respond(mime, read(in), 200, "OK");
        } catch (IOException e) {
            return status(404, "Not Found");
        }
    }

    private WebResourceResponse page(String asset) throws IOException {
        try (InputStream in = ctx.getAssets().open(asset)) {
            return respond("text/html", read(in), 200, "OK");
        }
    }

    private WebResourceResponse pref(Uri uri) {
        String indie = uri.getQueryParameter("indie");
        if (indie != null) {
            try {
                prefs.setIndie(Double.parseDouble(indie));
            } catch (NumberFormatException ignored) {
                return status(400, "Bad Request");
            }
        }
        return respond("application/json", "{}".getBytes(StandardCharsets.UTF_8), 200, "OK");
    }

    private WebResourceResponse site(Uri uri) {
        String host = uri.getQueryParameter("h");
        String rule = uri.getQueryParameter("rule");
        if (host == null || !host.matches("[a-z0-9.-]{1,253}") || rule == null
                || !rule.matches("boost|demote|block|none")) return status(400, "Bad Request");
        prefs.setSite(host, rule);
        synchronized (this) {
            for (Job j : jobs.values()) j.unfreeze();
        }
        return respond("application/json", "{}".getBytes(StandardCharsets.UTF_8), 200, "OK");
    }

    private WebResourceResponse subniche(Uri uri) {
        String q = uri.getQueryParameter("q");
        String page = uri.getQueryParameter("u");
        List<String> tags = new java.util.ArrayList<>();
        if (q != null && page != null && android.webkit.URLUtil.isNetworkUrl(page) && com.mojinga.search.Ranker.adultWords(q)) {
            List<String> common = new java.util.ArrayList<>();
            synchronized (this) {
                for (Job.Tab t : new Job.Tab[] {Job.Tab.WEB, Job.Tab.IMAGES, Job.Tab.VIDEOS}) {
                    Job j = jobs.get(t + "\n" + q.trim());
                    List<String> n = j == null ? null : j.niches();
                    if (n != null) common.addAll(n);
                }
            }
            try {
                byte[] body = http.prefix(page, 700_000);
                org.jsoup.nodes.Document doc = org.jsoup.Jsoup.parse(new String(body, StandardCharsets.UTF_8), page);
                tags = com.mojinga.search.SubNiche.tags(doc, page, q, common);
            } catch (java.io.IOException | RuntimeException e) {
                tags = new java.util.ArrayList<>();
            }
        }
        JsonStringWriter w = JsonWriter.string().object().array("tags");
        for (String t : tags) w.value(t);
        w.end().array("queries");
        for (String t : tags) w.value(com.mojinga.search.SubNiche.query(q, t));
        String out = w.end().end().done();
        return respond("application/json", out.getBytes(StandardCharsets.UTF_8), 200, "OK");
    }

    private volatile String lastSimilar;
    private volatile Job.Tab lastSimilarTab = Job.Tab.IMAGES;
    private volatile String benchOut = "";
    private volatile Thread benchThread;
    private static final String[] BENCH = {"sourdough starter", "bike chain cleaning", "linux backup tools",
            "python string formatting", "kış lastiği", "pasta tarifi", "night sky camera settings", "mechanical keyboard"};

    private WebResourceResponse bench(Uri uri) {
        boolean running = benchThread != null && benchThread.isAlive();
        if (!running && "1".equals(uri.getQueryParameter("start"))) {
            String given = uri.getQueryParameter("q");
            String[] queries = given == null || given.trim().isEmpty() ? BENCH : given.split(",");
            String t = uri.getQueryParameter("tab");
            Job.Tab tab = tabOf(t);
            benchOut = "";
            benchThread = new Thread(() -> runBench(queries, tab), "bench");
            benchThread.start();
            running = true;
        }
        String head = "<!doctype html><meta charset=utf-8><meta name=viewport content='width=device-width'>"
                + (running ? "<meta http-equiv=refresh content=2>" : "")
                + "<style>body{background:#0e1830;color:#fff;font:13px monospace;padding:12px}a{color:#cfff0d}</style><pre>";
        String body = benchOut.isEmpty() && !running ? "<a href='/api/bench?start=1'>Start the test</a>" : esc(benchOut);
        String tail = running ? "\n... running" : "\n<a href='/api/bench?start=1'>Run again</a>";
        return respond("text/html", (head + body + tail + "</pre>").getBytes(StandardCharsets.UTF_8), 200, "OK");
    }

    private static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private void runBench(String[] queries, Job.Tab tab) {
        StringBuilder b = new StringBuilder();
        String stamp = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(new java.util.Date());
        b.append("BENCH ").append(stamp).append(" tab=").append(tab).append(" slots=").append(http.getClass().getSimpleName()).append('\n');
        benchOut = b.toString();
        List<Long> firsts = new java.util.ArrayList<>(), readies = new java.util.ArrayList<>(), dones = new java.util.ArrayList<>();
        Map<String, long[]> perEngine = new java.util.TreeMap<>();
        for (String raw : queries) {
            String q = raw.trim();
            if (q.isEmpty()) continue;
            long t0 = System.currentTimeMillis();
            Job.saver = metered();
            Job job = new Job(meta, http, q, tab);
            job.startBytes = appBytes();
            long first = -1, ready = -1, done = -1;
            int count = 0;
            try {
                while (System.currentTimeMillis() - t0 < 45000) {
                    long now = System.currentTimeMillis() - t0;
                    count = job.ranked(prefs.indie(), prefs::siteFactor, prefs.sitesRevision()).size();
                    if (count > 0 && first < 0) first = now;
                    if (job.settled() && ready < 0) ready = now;
                    if (job.done()) {
                        done = now;
                        break;
                    }
                    Thread.sleep(100);
                }
                Thread.sleep(1000);
            } catch (InterruptedException e) {
                return;
            }
            if (first >= 0) firsts.add(first);
            if (ready >= 0) readies.add(ready);
            if (done >= 0) dones.add(done);
            b.append(String.format(Locale.ROOT, "\n%-26s first %5s  ready %5s  done %5s  %d results\n", q,
                    ms(first), ms(ready), ms(done), count));
            List<Meta.Status> st = new java.util.ArrayList<>(job.statuses());
            st.sort((x, y) -> Long.compare(x.ms, y.ms));
            for (Meta.Status s : st) {
                b.append(String.format(Locale.ROOT, "   %-11s %5d ms  n=%-3d%s%s\n", s.engine, s.ms, s.count,
                        s.blocked ? " BLOCKED" : "", s.error != null ? " error: " + s.error : ""));
                long[] e = perEngine.computeIfAbsent(s.engine, k -> new long[4]);
                e[0] += s.ms;
                e[1]++;
                if (s.blocked || s.error != null || s.count == 0) e[2]++;
                e[3] = Math.max(e[3], s.ms);
            }
            benchOut = b.toString();
        }
        b.append("\nMEDIAN  first ").append(ms(median(firsts))).append("  ready ").append(ms(median(readies)))
                .append("  done ").append(ms(median(dones))).append('\n');
        b.append("\nENGINE      avg ms    worst  empty\n");
        for (Map.Entry<String, long[]> e : perEngine.entrySet()) {
            long[] v = e.getValue();
            b.append(String.format(Locale.ROOT, "%-11s %6d  %7d  %d/%d\n", e.getKey(), v[0] / Math.max(1, v[1]), v[3], v[2], v[1]));
        }
        benchOut = b.toString();
    }

    private static String ms(long v) {
        return v < 0 ? "-" : String.valueOf(v);
    }

    private static long median(List<Long> v) {
        if (v.isEmpty()) return -1;
        List<Long> s = new java.util.ArrayList<>(v);
        java.util.Collections.sort(s);
        return s.get(s.size() / 2);
    }

    private static Job.Tab tabOf(String t) {
        if ("forums".equals(t)) return Job.Tab.FORUMS;
        if ("images".equals(t)) return Job.Tab.IMAGES;
        if ("videos".equals(t)) return Job.Tab.VIDEOS;
        if ("similar".equals(t)) return Job.Tab.SIMILAR;
        return Job.Tab.WEB;
    }

    private WebResourceResponse debug(Uri uri) {
        boolean similar = "1".equals(uri.getQueryParameter("similar"));
        String q = similar ? lastSimilar : uri.getQueryParameter("q");
        if (q == null) return status(similar ? 404 : 400, similar ? "No similar search yet" : "Bad Request");
        Job.Tab tab = similar ? lastSimilarTab : tabOf(uri.getQueryParameter("tab"));
        boolean media = tab != Job.Tab.WEB && tab != Job.Tab.FORUMS;
        Job job;
        synchronized (this) {
            job = jobs.get(tab + "\n" + q.trim() + (similar ? "\nlight" : ""));
        }
        StringBuilder b = new StringBuilder();
        if (similar) b.append("SIMILAR ").append(tab).append(" query=").append(q).append('\n');
        if (job == null) {
            b.append("no job for ").append(q).append('\n');
        } else {
            b.append("done=").append(job.done()).append(" settled=").append(job.settled())
                    .append(" page=").append(job.page()).append(job.mentionSite() == null ? "" : " mentions=-site:" + job.mentionSite()).append('\n');
            for (Meta.Status s : job.statuses()) {
                b.append("ENGINE ").append(s.engine).append(" n=").append(s.count).append(" ms=").append(s.ms)
                        .append(s.blocked ? " BLOCKED" : "").append(s.error != null ? " err=" + s.error : "").append('\n');
                String note = com.mojinga.engine.Engine.note(s.engine);
                if (note != null) b.append("  last run: ").append(note).append('\n');
            }
            for (String h : meta.health()) b.append("HEALTH ").append(h).append('\n');
            long rankStart = System.nanoTime();
            List<Result> ranked = job.ranked(prefs.indie(), prefs::siteFactor, prefs.sitesRevision());
            long rankMs = (System.nanoTime() - rankStart) / 1_000_000;
            Set<String> kept = new HashSet<>();
            b.append("\nRANKED ").append(ranked.size()).append(" in ").append(rankMs).append(" ms, last full ranking ").append(job.lastRankMs).append(" ms\n");
            if (!media) b.append("TOPIC ").append(job.topic() == null ? "-" : job.topic()).append('\n');
            if (!media) {
                b.append("NICHES ").append(job.nichesPending() ? "still loading" : String.valueOf(job.niches())).append('\n');
                for (String line : job.nicheLog()) b.append("  ").append(line).append('\n');
                List<String> outlinks = job.outlinksLog();
                b.append("OUTLINKS ").append(outlinks == null ? "still loading" : "").append('\n');
                if (outlinks != null) for (String line : outlinks) b.append("  ").append(line).append('\n');
            }
            Dig dig = job.dig();
            if (dig != null) {
                b.append("DIG ").append(dig.done() ? "" : "still loading").append('\n');
                for (String line : dig.log()) b.append("  ").append(line).append('\n');
            }
            if (job.relatedQuery() != null) b.append("RELATED last=").append(job.relatedQuery()).append('\n');
            b.append("SIMILAR more=").append(job.hasMore()).append(" ").append(job.similar()).append('\n');
            if (job.adoptedMs >= 0) b.append("TYPED AHEAD search started while typing, Enter came ").append(job.adoptedMs).append(" ms later\n");
            if (job.firstShownMs >= 0) b.append("SHOWN first results ").append(job.firstShownMs).append(" ms after the search started")
                    .append(job.adoptedMs >= 0 ? ", " + Math.max(0, job.firstShownMs - job.adoptedMs) + " ms after Enter" : "")
                    .append(job.adoptedMs < 0 && job.askedMs > 500 ? ", " + Math.max(0, job.firstShownMs - job.askedMs) + " ms after this tab first asked (the search began on another tab)" : "").append('\n');
            for (String p : meta.prefetched()) b.append("PREFETCH ").append(p).append('\n');
            if (job.startBytes >= 0 && appBytes() >= 0) b.append("DATA ").append((appBytes() - job.startBytes) / 1024).append(" KB since this search started").append(Job.saver ? ", mobile data saver on" : "").append('\n');
            for (Result r : ranked) {
                kept.add(media && r.media != null ? r.media : r.url);
                b.append(" + ").append(r.host).append(" | ").append(r.title);
                if (media) {
                    b.append("\n    page ").append(r.url).append("\n    img ").append(r.media)
                            .append("\n    thumb ").append(r.thumb).append(" [").append(String.join(",", r.found.keySet())).append(']');
                }
                b.append('\n');
            }
            b.append(media ? "\nDROPPED\n" : "\nRAW\n");
            for (Hit h : job.rawHits()) {
                String host = Uri.parse(h.url == null ? "" : h.url).getHost();
                if (media) {
                    if (kept.contains(h.media != null ? h.media : h.url)) continue;
                    b.append(" - ").append(h.engine).append(' ').append(h.title).append("\n    page ").append(h.url)
                            .append("\n    thumb ").append(h.thumb).append('\n');
                    continue;
                }
                b.append(kept.contains(h.url) ? " + " : " - ").append(h.engine).append(' ')
                        .append(h.url).append(" | ").append(h.title)
                        .append(" rule=").append(prefs.siteFactor(host == null ? "" : host)).append('\n');
            }
        }
        if (http instanceof Scout) {
            b.append("\n").append(((Scout) http).describe());
        }
        return respond("text/plain; charset=utf-8", b.toString().getBytes(StandardCharsets.UTF_8), 200, "OK");
    }

    private WebResourceResponse state(Uri uri) throws InterruptedException {
        String q = uri.getQueryParameter("q");
        if (q == null || q.trim().isEmpty()) return status(400, "Bad Request");
        String t = uri.getQueryParameter("tab");
        Job.Tab tab = tabOf(t);
        double indie = prefs.indie();
        String given = uri.getQueryParameter("indie");
        if (given != null) {
            try {
                indie = Double.parseDouble(given);
            } catch (NumberFormatException ignored) {
            }
        }
        int seen = -1;
        try {
            String v = uri.getQueryParameter("v");
            if (v != null) seen = Integer.parseInt(v);
        } catch (NumberFormatException ignored) {
        }
        boolean light = "1".equals(uri.getQueryParameter("light"));
        if (seen >= 0) {
            Job existing;
            synchronized (this) {
                existing = jobs.get(tab + "\n" + q.trim() + (light ? "\nlight" : ""));
            }
            if (existing == null || existing.stoppedEarly()) {
                if (Jank.ON) Jank.mark("poll stale " + tab + " \"" + q + "\"");
                return respond("application/json", ("{\"stale\":true,\"v\":" + seen + ",\"done\":true,\"results\":[]}").getBytes(StandardCharsets.UTF_8), 200, "OK");
            }
        }
        Job job = jobFor(q, tab, light, "1".equals(uri.getQueryParameter("fresh")));
        if ("1".equals(uri.getQueryParameter("more"))) job.more();
        if (seen >= 0) {
            int epoch = navEpoch;
            int since = seen;
            if (waitSliced(epoch, ms -> job.await(since, ms))) {
                Job source = webSource(job, q);
                if (source != job && source != null && job.done() && job.version() == seen) waitSliced(epoch, source::awaitNiches);
            }
            long gap = RANK_GAP_MS - (System.currentTimeMillis() - job.rankedAt());
            if (!job.done() && job.rankedAt() > 0 && gap > 0) job.pause(Math.min(gap, RANK_GAP_MS));
        }
        long t0 = android.os.SystemClock.uptimeMillis();
        byte[] body = json(job, indie, q);
        long ms = android.os.SystemClock.uptimeMillis() - t0;
        if (job.version() != lastJankVersion) {
            lastJankVersion = job.version();
            Jank.mark("state v=" + job.version() + " json " + ms + " ms " + body.length / 1024 + " KB" + (job.done() ? " done" : ""));
            if (job.done()) {
                StringBuilder e = new StringBuilder("engines");
                for (Meta.Status st : job.statuses()) e.append(' ').append(st.engine).append('=').append(st.count).append('/').append(st.ms).append(st.blocked ? "B" : "");
                Jank.mark(e.toString());
                if (Jank.ON) logResults(job, indie, q, tab);
            }
        }
        return respond("application/json", body, 200, "OK");
    }

    private volatile int lastJankVersion = -1;

    private void logResults(Job job, double indie, String q, Object tab) {
        List<Result> results = job.ranked(indie, prefs::siteFactor, prefs.sitesRevision());
        Jank.mark("query \"" + q + "\" tab=" + tab + " results=" + results.size());
        int n = 0;
        for (Result r : results) {
            if (++n > 300) break;
            StringBuilder b = new StringBuilder("hit ").append(n).append(' ').append(String.join(",", r.found.keySet()));
            b.append(" | ").append(r.url);
            if (r.title != null && !r.title.isEmpty()) b.append(" | ").append(r.title.length() > 90 ? r.title.substring(0, 90) : r.title);
            if (r.thumb != null && !r.thumb.isEmpty() && !r.thumb.startsWith("data:")) b.append(" | img ").append(r.thumb.length() > 200 ? r.thumb.substring(0, 200) : r.thumb);
            if (r.media != null && !r.media.isEmpty() && !r.media.startsWith("data:")) b.append(" | media ").append(r.media.length() > 200 ? r.media.substring(0, 200) : r.media);
            Jank.mark(b.toString());
        }
        List<String> drops = job.drops();
        Jank.mark("dropped " + drops.size());
        int k = 0;
        for (String d : drops) {
            if (++k > 300) break;
            Jank.mark("drop " + k + " " + (d.length() > 260 ? d.substring(0, 260) : d));
        }
    }
    private static final long RANK_GAP_MS = 450;

    private WebResourceResponse jank(Uri uri) {
        String p = uri.getQueryParameter("p");
        if (p != null) {
            for (String line : p.split("\n")) if (!line.isEmpty()) Jank.page(line.length() > 160 ? line.substring(0, 160) : line);
            return respond("application/json", "{}".getBytes(StandardCharsets.UTF_8), 200, "OK");
        }
        if ("1".equals(uri.getQueryParameter("clear"))) Jank.clear();
        String mode = uri.getQueryParameter("scouts");
        if (mode != null && mode.matches("alpha|hidden|away")) {
            if (http instanceof Scout) ((Scout) http).placement(mode);
            Jank.mark("scouts " + mode);
        }
        return respond("text/plain; charset=utf-8", Jank.dump().getBytes(StandardCharsets.UTF_8), 200, "OK");
    }

    private static final long READY_WAIT_MS = 400;

    private Job early(Uri uri) {
        String q = uri.getQueryParameter("q");
        if (q == null || q.trim().isEmpty() || "1".equals(uri.getQueryParameter("fresh"))) return null;
        Job.Tab tab = tabOf(uri.getQueryParameter("tab"));
        Job job = jobFor(q, tab, false, false);
        if (tab == Job.Tab.WEB) warmImages(q, job);
        return job;
    }

    private WebResourceResponse results(Job job) throws IOException, InterruptedException {
        byte[] html;
        try (InputStream in = ctx.getAssets().open("results.html")) {
            html = read(in);
        }
        if (job == null) return respond("text/html", html, 200, "OK");
        if (job.adoptedMs >= 0) {
            long until = System.currentTimeMillis() + READY_WAIT_MS;
            while (!job.settled() && System.currentTimeMillis() < until) job.await(job.version(), until - System.currentTimeMillis());
        }
        if (!job.settled()) return respond("text/html", html, 200, "OK");
        if (Jank.ON) {
            Jank.mark("embedded v=" + job.version() + (job.done() ? " done" : ""));
            logResults(job, prefs.indie(), job.query.text, job.tab);
        }
        String data = new String(json(job, prefs.indie(), job.query.text), StandardCharsets.UTF_8)
                .replace("</", "<\\/").replace("\u2028", "\\u2028").replace("\u2029", "\\u2029");
        String page = new String(html, StandardCharsets.UTF_8);
        int at = page.indexOf("</head>");
        if (at < 0) return respond("text/html", html, 200, "OK");
        page = page.substring(0, at) + "<script>window.__mjInitial=" + data + ";</script>\n" + page.substring(at);
        return respond("text/html", page.getBytes(StandardCharsets.UTF_8), 200, "OK");
    }

    private static final long IMAGES_WARM_DELAY_MS = 5000;

    private void warmImages(String q, Job web) {
        Thread t = new Thread(() -> {
            try {
                long until = System.currentTimeMillis() + 6000;
                while (!web.settled() && System.currentTimeMillis() < until) web.await(web.version(), 500);
                Thread.sleep(IMAGES_WARM_DELAY_MS);
                if (web.stopped()) return;
                synchronized (this) {
                    if (jobs.get(Job.Tab.WEB + "\n" + q.trim()) != web) return;
                }
                jobFor(q, Job.Tab.IMAGES, false, false);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }, "warm-images");
        t.setDaemon(true);
        t.start();
    }

    private Job typed;

    private Job newJob(String q, Job.Tab tab) {
        Job.saver = metered();
        Job job = new Job(meta, http, q, tab);
        job.startBytes = appBytes();
        int top = Job.saver ? 5 : 10;
        job.onHits = hits -> {
            for (com.mojinga.search.Hit h : hits) if (h.position < top && h.url != null) loadIcon(com.mojinga.search.Sites.host(h.url));
        };
        return job;
    }

    void prefetchJob(String text, Job.Tab tab) {
        if (text == null) return;
        String t = text.trim();
        if (t.length() < 3 || t.length() > 200) return;
        String target = Omnibox.resolve(t);
        if (target == null || !owns(Uri.parse(target)) || !"/search".equals(Uri.parse(target).getPath())) return;
        String q = Uri.parse(target).getQueryParameter("q");
        if (q == null || q.trim().isEmpty()) return;
        jobFor(q, tab, false, false, true);
    }

    private Job jobFor(String q, Job.Tab tab, boolean light, boolean fresh) {
        return jobFor(q, tab, light, fresh, false);
    }

    private Job jobFor(String q, Job.Tab tab, boolean light, boolean fresh, boolean typing) {
        Job job;
        synchronized (this) {
            if (light) {
                lastSimilar = q.trim();
                lastSimilarTab = tab;
            }
            String key = tab + "\n" + q.trim() + (light ? "\nlight" : "");
            job = fresh ? null : jobs.get(key);
            if (job != null && job.stoppedEarly()) job = null;
            if (typing) {
                if (typed != null && typed != job && !typed.query.text.trim().equals(q.trim())) {
                    typed.stop();
                    if (typed.stoppedEarly()) jobs.values().remove(typed);
                }
            } else {
                boolean adopted = job != null && job == typed;
                if (adopted) {
                    typed = null;
                    job.adoptedMs = System.currentTimeMillis() - job.born;
                }
                if (!light && (job == null || job.stopped() || adopted)) stopOthers(q.trim());
            }
            if (job != null) job.resume();
            if (job == null) {
                job = newJob(q, tab);
                jobs.put(key, job);
                if (typing) typed = job;
                if (tab == Job.Tab.IMAGES && !light) job.attachVideoCovers();
                if ((tab == Job.Tab.IMAGES || tab == Job.Tab.VIDEOS) && !light) {
                    String webKey = Job.Tab.WEB + "\n" + q.trim();
                    Job web = jobs.get(webKey);
                    if (web != null) {
                        job.attachSites(web);
                    } else {
                        job.attachSites(() -> {
                            synchronized (Local.this) {
                                Job w = jobs.get(webKey);
                                if (w == null) {
                                    w = newJob(q, Job.Tab.WEB);
                                    jobs.put(webKey, w);
                                }
                                return w;
                            }
                        }, true);
                    }
                }
            }
        }
        return job;
    }

    private void stopOthers(String q) {
        java.util.Iterator<Job> it = jobs.values().iterator();
        while (it.hasNext()) {
            Job j = it.next();
            if (j.query.text.trim().equals(q)) continue;
            j.stop();
            if (j.stoppedEarly()) it.remove();
        }
    }

    private Job webSource(Job job, String q) {
        if (job.tab != Job.Tab.IMAGES && job.tab != Job.Tab.VIDEOS) return job;
        if (q == null) return null;
        synchronized (this) {
            return jobs.get(Job.Tab.WEB + "\n" + q.trim());
        }
    }

    private byte[] json(Job job, double indie, String q) {
        int version = job.version();
        boolean done = job.done();
        List<Meta.Status> statuses = job.statuses();
        List<Result> results = job.settled() ? job.ranked(indie, prefs::siteFactor, prefs.sitesRevision()) : new java.util.ArrayList<>();
        if (job.askedMs < 0) job.askedMs = System.currentTimeMillis() - job.born;
        if (!results.isEmpty() && job.firstShownMs < 0) job.firstShownMs = System.currentTimeMillis() - job.born;
        JsonStringWriter w = JsonWriter.string().object()
                .value("q", q)
                .value("lang", job.query.lang)
                .value("v", version)
                .value("job", Integer.toHexString(System.identityHashCode(job)))
                .value("done", done)
                .value("ready", job.ready())
                .value("more", job.hasMore())
                .value("page", job.page())
                .value("indie", indie)
                .array("engines");
        Map<String, Meta.Status> last = new HashMap<>();
        Map<String, Integer> counts = new HashMap<>();
        for (Meta.Status s : statuses) {
            Meta.Status prev = last.get(s.engine);
            if (prev == null || prev.error != null) last.put(s.engine, s);
            counts.merge(s.engine, s.count, Integer::sum);
        }
        for (Engine e : meta.engines(job.tab.vertical())) {
            Meta.Status s = last.get(e.id);
            w.object().value("id", e.id).value("name", e.name);
            if (e.hidden()) w.value("hidden", true);
            if (s == null && meta.blockedRest(e.id)) {
                w.value("state", "blocked").value("count", 0).value("ms", 0);
                String verify = e.verifyUrl(job.query);
                if (verify != null) w.value("verify", "/verify?e=" + e.id + "&u=" + Uri.encode(verify));
            } else if (s == null) {
                w.value("state", "wait");
            } else {
                boolean blocked = s.blocked && counts.get(e.id) == 0;
                w.value("state", blocked ? "blocked" : s.error != null && counts.get(e.id) == 0 ? "error" : "ok")
                        .value("count", counts.get(e.id))
                        .value("ms", s.ms);
                String verify = e.verifyUrl(job.query);
                if (blocked && verify != null) w.value("verify", "/verify?e=" + e.id + "&u=" + Uri.encode(verify));
                if (s.error != null && counts.get(e.id) == 0) w.value("error", s.error);
            }
            w.end();
        }
        w.end().array("results");
        int n = 0;
        for (Result r : results) {
            if (n++ >= MAX_RESULTS) break;
            w.object()
                    .value("url", r.url)
                    .value("title", r.title)
                    .value("snippet", r.snippet)
                    .value("host", r.host)
                    .value("kind", r.kind.name().toLowerCase())
                    .value("rule", prefs.siteRule(r.host))
                    .value("score", Math.round(r.score * 10000) / 10000.0);
            if (r.date != null) w.value("date", r.date);
            if (r.thumb != null) w.value("thumb", r.thumb);
            if (r.ratio > 0) w.value("ratio", Math.round(r.ratio * 1000) / 1000.0);
            if (r.media != null) w.value("media", r.media);
            if (r.duration != null) w.value("duration", r.duration);
            if (r.go != null) w.value("go", r.go);
            w.array("found");
            for (String id : r.found.keySet()) w.value(id);
            w.end().end();
        }
        w.end();
        Job source = webSource(job, q);
        if (com.mojinga.search.Taste.active != null && !results.isEmpty() && job.tab != Job.Tab.SIMILAR) job.startDig(results);
        if (done) {
            w.array("similar");
            if (source != null) for (String s : source.similar()) w.value(s);
            w.end();
        }
        if (source != null) {
            List<String> niches = source.niches();
            if (niches != null) {
                w.array("niches");
                for (String s : niches) w.value(s);
                w.end();
            }
            if (source.nichesPending()) w.value("nichesWait", true);
        }
        w.end();
        return w.done().getBytes(StandardCharsets.UTF_8);
    }

    private WebResourceResponse thumb(String url) {
        if (url == null || !url.matches("https?://.{4,2000}")) return status(400, "Bad Request");
        try {
            byte[] d = iconHttp.bytes(url, 768 * 1024);
            if (!isImage(d)) return status(415, "Unsupported Media Type");
            return respond(sniff(d), d, 200, "OK");
        } catch (IOException | IllegalArgumentException e) {
            return status(502, "Bad Gateway");
        }
    }

    private static final java.util.concurrent.ExecutorService ICON_POOL = java.util.concurrent.Executors.newFixedThreadPool(12);
    private static final long ICON_DISK_MS = 14L * 24 * 3600 * 1000;
    private static final long ICON_MISS_MS = 2L * 24 * 3600 * 1000;
    private final java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.Future<byte[]>> iconLoads =
            new java.util.concurrent.ConcurrentHashMap<>();

    void warm() {
        new Thread(meta::warm, "warm").start();
        if (http instanceof Scout) ((Scout) http).preconnect();
    }

    void prefetch(String q) {
        if (q == null) return;
        String t = q.trim();
        if (t.length() < 3 || t.length() > 200) return;
        String target = Omnibox.resolve(t);
        if (target == null || !owns(Uri.parse(target)) || !"/search".equals(Uri.parse(target).getPath())) return;
        meta.prefetch(t, metered());
    }

    boolean metered() {
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null || !cm.isActiveNetworkMetered()) return false;
            for (android.net.Network n : cm.getAllNetworks()) {
                android.net.NetworkCapabilities c = cm.getNetworkCapabilities(n);
                if (c == null || c.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN)) continue;
                if (c.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
                        && c.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_NOT_METERED)) return false;
            }
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private long appBytes() {
        int uid = android.os.Process.myUid();
        long rx = android.net.TrafficStats.getUidRxBytes(uid);
        long tx = android.net.TrafficStats.getUidTxBytes(uid);
        return rx < 0 || tx < 0 ? -1 : rx + tx;
    }

    private WebResourceResponse icon(String host) {
        if (host == null || !host.matches("[a-z0-9.-]{1,253}")) return status(400, "Bad Request");
        byte[] data = icons.get(host);
        if (data == null) data = fromDisk(host);
        if (data == null) {
            java.util.concurrent.Future<byte[]> f = loadIcon(host);
            if (f instanceof java.util.concurrent.FutureTask) ((java.util.concurrent.FutureTask<?>) f).run();
            try {
                data = f.get(20, java.util.concurrent.TimeUnit.SECONDS);
            } catch (Exception e) {
                data = new byte[0];
            } finally {
                iconLoads.remove(host, f);
            }
        }
        if (data.length == 0) return status(404, "Not Found");
        return respond(sniff(data), data, 200, "OK");
    }

    byte[] iconFor(String host) {
        java.util.concurrent.Future<byte[]> f = loadIcon(host);
        if (f == null) return null;
        try {
            return f.get(8, java.util.concurrent.TimeUnit.SECONDS);
        } catch (Exception e) {
            return null;
        } finally {
            iconLoads.remove(host, f);
        }
    }

    private java.util.concurrent.Future<byte[]> loadIcon(String host) {
        if (host == null || !host.matches("[a-z0-9.-]{1,253}")) return null;
        return iconLoads.computeIfAbsent(host, h -> {
            java.util.concurrent.FutureTask<byte[]> t = new java.util.concurrent.FutureTask<>(() -> {
            byte[] d = icons.get(h);
            if (d == null) d = fromDisk(h);
            if (d != null) return d;
            d = favicon(h);
            if (d.length == 0 && !h.startsWith("www.")) d = direct("www." + h);
            d = shrink(d);
            icons.put(h, d);
            toDisk(h, d);
            return d;
            });
            ICON_POOL.execute(t);
            return t;
        });
    }

    private static final int ICON_PX = 64;

    private static byte[] shrink(byte[] d) {
        if (d.length < 4096 || sniff(d).equals("image/svg+xml")) return d;
        try {
            android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            android.graphics.BitmapFactory.decodeByteArray(d, 0, d.length, o);
            if (o.outWidth <= ICON_PX && o.outHeight <= ICON_PX) return d;
            o.inJustDecodeBounds = false;
            o.inSampleSize = 1;
            while (o.outWidth / (o.inSampleSize * 2) >= ICON_PX && o.outHeight / (o.inSampleSize * 2) >= ICON_PX) o.inSampleSize *= 2;
            android.graphics.Bitmap b = android.graphics.BitmapFactory.decodeByteArray(d, 0, d.length, o);
            if (b == null) return d;
            int w = b.getWidth(), h = b.getHeight();
            float k = Math.min(1f, (float) ICON_PX / Math.max(w, h));
            android.graphics.Bitmap s = k < 1f ? android.graphics.Bitmap.createScaledBitmap(b, Math.max(1, Math.round(w * k)), Math.max(1, Math.round(h * k)), true) : b;
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            s.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out);
            byte[] small = out.toByteArray();
            return small.length > 0 && small.length < d.length ? small : d;
        } catch (RuntimeException | OutOfMemoryError e) {
            return d;
        }
    }

    private static final java.util.concurrent.ExecutorService ICON_FETCH = java.util.concurrent.Executors.newCachedThreadPool();

    private byte[] favicon(String host) {
        String bare = host.startsWith("www.") ? host.substring(4) : host;
        java.util.concurrent.Future<byte[]> own = ICON_FETCH.submit(() -> fetchImage("https://" + host + "/favicon.ico"));
        byte[] d = fetchImage("https://icons.duckduckgo.com/ip3/" + bare + ".ico");
        if (d != null) {
            own.cancel(true);
            return d;
        }
        d = waitFor(own, 3000);
        if (d != null) return d;
        String declared = declaredIcon(host);
        if (declared != null) d = fetchImage(declared);
        return d == null ? new byte[0] : d;
    }

    private byte[] direct(String host) {
        byte[] d = fetchImage("https://" + host + "/favicon.ico");
        if (d != null) return d;
        String declared = declaredIcon(host);
        if (declared != null) d = fetchImage(declared);
        return d == null ? new byte[0] : d;
    }

    private java.io.File iconFile(String host) {
        java.io.File dir = new java.io.File(ctx.getCacheDir(), "icons");
        if (!dir.isDirectory()) dir.mkdirs();
        return new java.io.File(dir, host);
    }

    private byte[] fromDisk(String host) {
        java.io.File f = iconFile(host);
        if (!f.isFile()) return null;
        long age = System.currentTimeMillis() - f.lastModified();
        if (age > (f.length() == 0 ? ICON_MISS_MS : ICON_DISK_MS)) return null;
        try {
            byte[] d = java.nio.file.Files.readAllBytes(f.toPath());
            icons.put(host, d);
            return d;
        } catch (IOException e) {
            return null;
        }
    }

    private void toDisk(String host, byte[] d) {
        try {
            java.nio.file.Files.write(iconFile(host).toPath(), d);
        } catch (IOException | RuntimeException ignored) {
        }
    }

    private static byte[] waitFor(java.util.concurrent.Future<byte[]> f, long ms) {
        try {
            return f.get(ms, java.util.concurrent.TimeUnit.MILLISECONDS);
        } catch (Exception e) {
            return null;
        }
    }

    private byte[] fetchImage(String url) {
        try {
            byte[] d = iconHttp.bytes(url, 256 * 1024);
            return isImage(d) ? d : null;
        } catch (IOException | IllegalArgumentException e) {
            return null;
        }
    }

    private String declaredIcon(String host) {
        String base = "https://" + host + "/";
        byte[] head;
        try {
            head = iconHttp.prefix(base, 48 * 1024);
        } catch (IOException e) {
            return null;
        }
        Document doc = Jsoup.parse(new String(head, StandardCharsets.UTF_8), base);
        String best = null;
        int bestSize = -1;
        for (Element link : doc.select("link[rel][href]")) {
            String rel = link.attr("rel").toLowerCase(Locale.ROOT);
            if (!rel.contains("icon") || rel.contains("mask-icon")) continue;
            String href = link.absUrl("href");
            if (!href.startsWith("https://") && !href.startsWith("http://")) continue;
            int size = 16;
            if (href.toLowerCase(Locale.ROOT).contains(".svg") || "image/svg+xml".equals(link.attr("type"))) size = 1000;
            else if (rel.contains("apple-touch-icon")) size = 180;
            for (String part : link.attr("sizes").split("\\s+")) {
                int x = part.toLowerCase(Locale.ROOT).indexOf('x');
                if (x > 0) {
                    try {
                        size = Math.max(size, Integer.parseInt(part.substring(0, x)));
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
            if (size > bestSize) {
                bestSize = size;
                best = href;
            }
        }
        return best;
    }

    private static boolean isImage(byte[] d) {
        if (d == null || d.length < 16) return false;
        if (d[0] == 0 && d[1] == 0 && d[2] == 1 && d[3] == 0) return true;
        return !sniff(d).equals("image/x-icon");
    }

    private static String sniff(byte[] d) {
        if (d.length > 3 && (d[0] & 0xff) == 0x89 && d[1] == 'P' && d[2] == 'N' && d[3] == 'G') return "image/png";
        if (d.length > 2 && (d[0] & 0xff) == 0xff && (d[1] & 0xff) == 0xd8) return "image/jpeg";
        if (d.length > 3 && d[0] == 'G' && d[1] == 'I' && d[2] == 'F') return "image/gif";
        if (d.length > 11 && d[8] == 'W' && d[9] == 'E' && d[10] == 'B' && d[11] == 'P') return "image/webp";
        String start = new String(d, 0, Math.min(d.length, 512), StandardCharsets.UTF_8).trim().toLowerCase(Locale.ROOT);
        if ((start.startsWith("<svg") || start.startsWith("<?xml") && start.contains("<svg")) && !start.contains("<html")) {
            return "image/svg+xml";
        }
        return "image/x-icon";
    }

    private static WebResourceResponse status(int code, String reason) {
        if (Jank.ON && code >= 400) Jank.mark("http " + code + " " + reason + " at " + new Throwable().getStackTrace()[1]);
        return respond("text/plain", new byte[0], code, reason);
    }

    private static WebResourceResponse respond(String mime, byte[] body, int code, String reason) {
        Map<String, String> headers = new HashMap<>();
        headers.put("Cache-Control", "no-store");
        headers.put("Referrer-Policy", "no-referrer");
        headers.put("X-Content-Type-Options", "nosniff");
        return new WebResourceResponse(mime, "utf-8", code, reason, headers, new ByteArrayInputStream(body));
    }

    private static byte[] read(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
        return out.toByteArray();
    }
}
