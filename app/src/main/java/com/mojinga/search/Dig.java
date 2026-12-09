package com.mojinga.search;

import com.mojinga.engine.Engine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

public final class Dig {
    private static final List<String> ENGINES = List.of("ddg", "bing", "yep", "google", "yandex");
    private static final long SEARCH_WAIT_MS = 7000;
    private static final long TOTAL_WAIT_MS = 25_000;

    private final Meta meta;
    private final Http http;
    private final boolean saving;
    private final List<String> cores;
    private final Set<String> blocked;
    private final List<String> log = Collections.synchronizedList(new ArrayList<>());
    private volatile Map<String, Integer> endorsed = new HashMap<>();
    private volatile boolean done;

    Dig(Meta meta, Http http, boolean saving, List<String> cores, Set<String> blocked) {
        this.meta = meta;
        this.http = http;
        this.saving = saving;
        this.cores = cores;
        this.blocked = blocked;
    }

    void start(Runnable changed) {
        Thread t = new Thread(() -> {
            try {
                run(changed);
            } catch (RuntimeException e) {
                log.add("failed: " + e);
            } finally {
                done = true;
                changed.run();
            }
        }, "dig");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    public boolean done() {
        return done;
    }

    public List<String> log() {
        return new ArrayList<>(log);
    }

    Map<String, Integer> endorsed() {
        return endorsed;
    }

    private void run(Runnable changed) {
        List<Thread> threads = new ArrayList<>();
        for (String core : cores) {
            Thread t = new Thread(() -> {
                List<String> roots = forCore(core);
                synchronized (this) {
                    Map<String, Integer> next = new HashMap<>(endorsed);
                    for (String r : roots) next.merge(r, 1, Integer::sum);
                    endorsed = next;
                }
                Taste taste = Taste.active;
                if (taste != null) taste.endorse(roots, System.currentTimeMillis());
                changed.run();
            }, "dig-core");
            t.setDaemon(true);
            t.setPriority(Thread.MIN_PRIORITY);
            t.start();
            threads.add(t);
        }
        long end = System.currentTimeMillis() + TOTAL_WAIT_MS;
        for (Thread t : threads) {
            try {
                t.join(Math.max(1, end - System.currentTimeMillis()));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    private List<String> forCore(String core) {
        List<String> queries = new ArrayList<>();
        queries.add(core + " forum");
        if (!saving) {
            queries.add("best " + core + " porn sites");
            queries.add("reddit " + core);
        }
        List<List<Hit>> batches = Collections.synchronizedList(new ArrayList<>());
        List<Engine> engines = engines(new Query(queries.get(0)));
        CountDownLatch latch = new CountDownLatch(engines.size() * queries.size());
        for (String q : queries) {
            Query query = new Query(q);
            for (Engine e : engines) {
                meta.runOne(e, query, http, (status, hits) -> {
                    if (hits != null && !hits.isEmpty()) batches.add(new ArrayList<>(hits));
                    if (status.error != null) log.add("\"" + q + "\" " + status.engine + ": " + (status.blocked ? "blocked" : status.error));
                    latch.countDown();
                });
            }
        }
        try {
            latch.await(SEARCH_WAIT_MS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new ArrayList<>();
        }
        List<Result> results;
        synchronized (batches) {
            results = meta.ranker().merge(new ArrayList<>(batches));
        }
        List<String> terms = Ranker.terms(core);
        results.removeIf(r -> Outlinks.cover(Ranker.fold(r.title + " " + r.snippet + " " + r.url), terms) < 1);
        results.sort((a, b) -> Integer.compare(best(a), best(b)));
        List<String> roots = new ArrayList<>();
        if (results.isEmpty()) {
            List<String> ids = new ArrayList<>();
            for (Engine e : engines) ids.add(e.id);
            log.add("\"" + core + "\": engines " + ids + ", " + batches.size() + " batches, no matching pages");
            return roots;
        }
        Outlinks.Found f = Outlinks.collect(results, http, core, saving, null);
        for (String l : f.log) log.add("  " + core + ": " + l);
        for (Hit h : f.links) {
            String host = Sites.host(h.url);
            if (host == null || host.endsWith("reddit.com")) continue;
            if (!adult(host, h.title + " " + h.snippet + " " + h.url)) continue;
            String root = Outlinks.root(host);
            if (!roots.contains(root)) roots.add(root);
        }
        log.add("\"" + core + "\": " + engines.size() + " engines, " + results.size() + " pages, "
                + f.links.size() + " sites named, endorsed " + roots);
        return roots;
    }

    private static boolean adult(String host, String text) {
        return Ranker.adultSite(host) || LexData.SIGN.find(Ranker.fold(text)) || Ranker.adultWords(text);
    }

    private List<Engine> engines(Query q) {
        List<Engine> runnable = meta.runnable(q, Engine.Vertical.WEB);
        List<Engine> out = new ArrayList<>();
        for (String id : ENGINES) {
            for (Engine e : runnable) if (e.id.equals(id) && !blocked.contains(id)) out.add(e);
            if (out.size() >= (saving ? 1 : 2)) break;
        }
        for (Engine e : runnable) if (e.id.equals("mwmbl") && !blocked.contains(e.id)) out.add(e);
        return out;
    }

    private static int best(Result r) {
        int b = Integer.MAX_VALUE;
        for (int p : r.found.values()) b = Math.min(b, p);
        return b;
    }
}
