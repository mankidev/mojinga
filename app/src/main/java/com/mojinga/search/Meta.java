package com.mojinga.search;

import com.mojinga.engine.Engine;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class Meta {
    public static final class Status {
        public final String engine;
        public final int count;
        public final long ms;
        public final String error;
        public final boolean blocked;

        Status(String engine, int count, long ms, String error, boolean blocked) {
            this.engine = engine;
            this.count = count;
            this.ms = ms;
            this.error = error;
            this.blocked = blocked;
        }
    }

    public interface Sink {
        void deliver(Status status, List<Hit> hits);
    }

    private final List<Engine> engines;
    private final Ranker ranker;
    private final ExecutorService pool;

    public Meta(List<Engine> engines) {
        this.engines = engines;
        this.ranker = new Ranker(engines);
        this.pool = Executors.newCachedThreadPool(r -> {
            Thread t = new Thread(r, "mojinga-engine");
            t.setPriority(Thread.NORM_PRIORITY - 2);
            t.setDaemon(true);
            return t;
        });
    }

    public List<Engine> engines() {
        return engines;
    }

    public Ranker ranker() {
        return ranker;
    }

    public List<Engine> engines(Engine.Vertical v) {
        List<Engine> out = new java.util.ArrayList<>();
        for (Engine e : engines) if (e.vertical() == v) out.add(e);
        return out;
    }

    public List<Engine> runnable(Query q, Engine.Vertical v) {
        List<Engine> out = new java.util.ArrayList<>();
        for (Engine e : engines) if (e.vertical() == v && !e.passive() && (q.page == 1 || e.paged()) && !resting(e.id)) out.add(e);
        return out;
    }

    private static final long REST_MS = 5_000;
    private static final long REST_MAX_MS = 120_000;
    private static final long BLOCK_REST_MS = 60_000;
    private static final long BLOCK_REST_MAX_MS = 1_800_000;
    private static final long GOOGLE_BLOCK_REST_MS = 600_000;
    private long googleBlockedUntil;
    private int googleBlocks;

    private static boolean google(String id) {
        return id.startsWith("google");
    }
    private static final long LIMIT_NEW_MS = 7000;
    private static final long LIMIT_MIN_MS = 6000;
    private static final long LIMIT_MAX_MS = 9000;

    private static final class Health {
        double avg;
        int fails;
        long restUntil;
        String why;
    }

    private final java.util.Map<String, Health> health = new java.util.HashMap<>();

    private long limit(String id) {
        synchronized (health) {
            Health h = health.get(id);
            if (h == null || h.avg == 0) return LIMIT_NEW_MS;
            return Math.max(LIMIT_MIN_MS, Math.min(LIMIT_MAX_MS, (long) (3 * h.avg) + 2000));
        }
    }

    private void succeeded(String id, long ms, int count) {
        synchronized (health) {
            Health h = health.computeIfAbsent(id, k -> new Health());
            h.fails = 0;
            h.restUntil = 0;
            if (google(id)) {
                googleBlockedUntil = 0;
                googleBlocks = 0;
            }
            if (count > 0) h.avg = h.avg == 0 ? ms : 0.7 * h.avg + 0.3 * ms;
        }
    }

    private void failed(String id, boolean blocked, String why) {
        synchronized (health) {
            Health h = health.computeIfAbsent(id, k -> new Health());
            h.fails++;
            long base = blocked ? BLOCK_REST_MS : REST_MS;
            long max = blocked ? BLOCK_REST_MAX_MS : REST_MAX_MS;
            h.restUntil = System.currentTimeMillis() + Math.min(max, base << Math.min(h.fails - 1, 12));
            h.why = why;
            if (blocked && google(id)) {
                googleBlocks++;
                googleBlockedUntil = Math.max(googleBlockedUntil, System.currentTimeMillis()
                        + Math.min(BLOCK_REST_MAX_MS, GOOGLE_BLOCK_REST_MS << Math.min(googleBlocks - 1, 2)));
                Trace.log("google rest " + (googleBlockedUntil - System.currentTimeMillis()) / 1000 + " s after " + id + " blocked");
            }
        }
    }

    public boolean blockedRest(String id) {
        synchronized (health) {
            return google(id) && googleBlockedUntil > System.currentTimeMillis();
        }
    }

    public boolean resting(String id) {
        synchronized (health) {
            Health h = health.get(id);
            if (google(id) && googleBlockedUntil > System.currentTimeMillis()) return true;
            return h != null && h.restUntil > System.currentTimeMillis();
        }
    }

    public void wake(String id) {
        synchronized (health) {
            Health h = health.get(id);
            if (h != null) h.restUntil = 0;
            if (google(id)) googleBlockedUntil = 0;
        }
    }

    public List<String> health() {
        long now = System.currentTimeMillis();
        List<String> out = new java.util.ArrayList<>();
        synchronized (health) {
            for (java.util.Map.Entry<String, Health> en : new java.util.TreeMap<>(health).entrySet()) {
                Health h = en.getValue();
                String line = en.getKey() + " avg " + Math.round(h.avg) + " ms, limit " + limit(en.getKey()) + " ms, fails " + h.fails;
                if (h.restUntil > now) line += ", resting " + (h.restUntil - now) / 1000 + " s (" + h.why + ")";
                out.add(line);
            }
        }
        return out;
    }

    public void run(Query q, Engine.Vertical v, Http http, Sink sink) {
        for (Engine e : runnable(q, v)) runOne(e, q, http, sink);
    }

    public void runOne(Engine e, Query q, Http http, Sink sink) {
        pool.execute(() -> {
            long t0 = System.nanoTime();
            try {
                List<Hit> hits;
                try {
                    hits = fetch(e, q, http).get(limit(e.id), java.util.concurrent.TimeUnit.MILLISECONDS);
                } catch (java.util.concurrent.ExecutionException first) {
                    boolean mine = !(http instanceof Http.Guarded) || !((Http.Guarded) http).stopped();
                    if (!(first.getCause() instanceof Http.Stopped) || !mine) throw first;
                    long left = Math.max(1000, limit(e.id) - ms(t0));
                    hits = fetch(e, q, http).get(left, java.util.concurrent.TimeUnit.MILLISECONDS);
                }
                if (q.page > 1) {
                    List<Hit> moved = new java.util.ArrayList<>();
                    for (Hit h : hits) {
                        moved.add(h.at(h.position + q.offset(10)));
                    }
                    hits = moved;
                }
                succeeded(e.id, ms(t0), hits.size());
                sink.deliver(new Status(e.id, hits.size(), ms(t0), null, false), hits);
            } catch (java.util.concurrent.TimeoutException te) {
                String why = "no answer in " + ms(t0) + " ms";
                failed(e.id, false, why);
                sink.deliver(new Status(e.id, 0, ms(t0), why, false), null);
            } catch (java.util.concurrent.ExecutionException ee) {
                Throwable c = ee.getCause();
                String why = String.valueOf(c == null ? ee.getMessage() : c.getMessage());
                boolean blocked = c instanceof Http.Blocked;
                if (!(c instanceof Http.Stopped)) failed(e.id, blocked, why);
                sink.deliver(new Status(e.id, 0, ms(t0), why, blocked), null);
            } catch (Exception ex) {
                sink.deliver(new Status(e.id, 0, ms(t0), String.valueOf(ex.getMessage()), false), null);
            }
        });
    }

    private static final long CACHE_MS = 600_000;
    private static final java.util.Set<String> EARLY = java.util.Set.of("bing", "ddg", "mwmbl");
    private static final java.util.Set<String> PREFETCH = java.util.Set.of("mwmbl");

    private static final class Pending {
        final long at = System.currentTimeMillis();
        final java.util.concurrent.CompletableFuture<List<Hit>> hits = new java.util.concurrent.CompletableFuture<>();
    }

    private final java.util.Map<String, Pending> cache = new java.util.HashMap<>();

    private java.util.concurrent.CompletableFuture<List<Hit>> fetch(Engine e, Query q, Http http) {
        String key = e.id + "\n" + q.text + "\n" + q.page + "\n" + q.lang + "\n" + Engine.safeOff;
        long now = System.currentTimeMillis();
        Pending p;
        synchronized (cache) {
            cache.values().removeIf(v -> now - v.at > CACHE_MS);
            Pending old = cache.get(key);
            if (old != null) return old.hits;
            p = new Pending();
            cache.put(key, p);
        }
        Pending mine = p;
        pool.execute(() -> {
            try {
                mine.hits.complete(e.search(q, http));
            } catch (Exception ex) {
                synchronized (cache) {
                    cache.remove(key, mine);
                }
                mine.hits.completeExceptionally(ex);
            }
        });
        return mine.hits;
    }

    private final Http plain = new Http(null, 4000);
    private static final long WARM_EVERY_MS = 60_000;
    private static final String[] WARM = {
            "ddg", "https://html.duckduckgo.com/favicon.ico",
            "bing", "https://www.bing.com/favicon.ico",
            "bingimg", "https://www.bing.com/favicon.ico",
            "mwmbl", "https://api.mwmbl.org/api/v1/search/?s="};
    private long warmedAt;

    public void warm() {
        synchronized (this) {
            long now = System.currentTimeMillis();
            if (now - warmedAt < WARM_EVERY_MS) return;
            warmedAt = now;
        }
        java.util.Set<String> urls = new java.util.LinkedHashSet<>();
        for (int i = 0; i < WARM.length; i += 2) {
            for (Engine e : engines) if (e.id.equals(WARM[i])) urls.add(WARM[i + 1]);
        }
        for (String url : urls) {
            pool.execute(() -> {
                try {
                    plain.bytes(url, 65536);
                } catch (java.io.IOException ignored) {
                }
            });
        }
    }
    private final java.util.LinkedList<String> prefetched = new java.util.LinkedList<>();

    public void prefetch(String text, boolean saver) {
        Query q = new Query(text);
        Http http = plain;
        synchronized (prefetched) {
            prefetched.addFirst(System.currentTimeMillis() + "\t" + text);
            while (prefetched.size() > 6) prefetched.removeLast();
        }
        for (Engine e : engines) {
            if (e.vertical() != Engine.Vertical.WEB || !PREFETCH.contains(e.id)) continue;
            fetch(e, q, http);
        }
    }

    public List<String> prefetched() {
        long now = System.currentTimeMillis();
        List<String> out = new java.util.ArrayList<>();
        synchronized (prefetched) {
            for (String p : prefetched) {
                int tab = p.indexOf('\t');
                out.add(((now - Long.parseLong(p.substring(0, tab))) / 1000) + " s ago: " + p.substring(tab + 1));
            }
        }
        return out;
    }

    public void forget() {
        synchronized (cache) {
            cache.clear();
        }
    }

    private static long ms(long t0) {
        return (System.nanoTime() - t0) / 1_000_000;
    }

    public void close() {
        pool.shutdownNow();
    }
}
