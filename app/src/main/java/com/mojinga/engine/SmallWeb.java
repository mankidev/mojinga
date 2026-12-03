package com.mojinga.engine;

import com.mojinga.search.Hit;
import com.mojinga.search.Http;
import com.mojinga.search.Query;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.GZIPInputStream;

public final class SmallWeb extends Engine {
    public static final String ID = "index";
    public static final String SOURCE = "https://github.com/mankidev/quietweb/releases/latest/download/";
    private static final long MAX_AGE = 7L * 24 * 3600 * 1000;
    private static final int PER_PAGE = 10;
    private static final double STRONG = 0.65;

    private static volatile Index index;

    private static final class Index {
        final String[] hosts;
        final String[] titles;
        final String[] descs;
        final java.util.TreeMap<String, int[]> postings;

        Index(String[] hosts, String[] titles, String[] descs, java.util.TreeMap<String, int[]> postings) {
            this.hosts = hosts;
            this.titles = titles;
            this.descs = descs;
            this.postings = postings;
        }
    }

    SmallWeb() {
        super(ID, "Mojinga", 1.0, true);
    }

    public static void load(List<InputStream> ins) throws IOException {
        List<String> hosts = new ArrayList<>();
        List<String> titles = new ArrayList<>();
        List<String> descs = new ArrayList<>();
        Map<String, List<Integer>> build = new HashMap<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (InputStream in : ins) {
            BufferedReader r = new BufferedReader(new InputStreamReader(new GZIPInputStream(in), StandardCharsets.UTF_8));
            for (String line; (line = r.readLine()) != null; ) {
                String[] f = line.split("\t", -1);
                if (f.length < 5 || !seen.add(f[0])) continue;
                int id = hosts.size();
                hosts.add(f[0]);
                titles.add(f[1]);
                descs.add(f[2]);
                String[] words = f[4].split(" ");
                for (int i = 0; i < words.length && i < 64; i++) {
                    if (words[i].isEmpty()) continue;
                    build.computeIfAbsent(words[i], k -> new ArrayList<>()).add(id << 6 | i);
                }
            }
        }
        java.util.TreeMap<String, int[]> postings = new java.util.TreeMap<>();
        for (Map.Entry<String, List<Integer>> e : build.entrySet()) {
            List<Integer> l = e.getValue();
            int[] a = new int[l.size()];
            for (int i = 0; i < a.length; i++) a[i] = l.get(i);
            postings.put(e.getKey(), a);
        }
        index = new Index(hosts.toArray(new String[0]), titles.toArray(new String[0]),
                descs.toArray(new String[0]), postings);
    }

    public static void refresh(java.io.File dir, boolean metered, List<String> langs) {
        List<java.io.File> files = new ArrayList<>();
        boolean changed = false;
        for (String lang : langs) {
            String name = "index-" + lang + ".tsv.gz";
            java.io.File file = new java.io.File(dir, "quietweb-" + name);
            boolean stale = !file.exists() || System.currentTimeMillis() - file.lastModified() > MAX_AGE;
            if (stale && !metered && download(SOURCE + name, file)) changed = true;
            if (file.exists()) files.add(file);
        }
        if (files.isEmpty() || index != null && !changed) return;
        List<InputStream> ins = new ArrayList<>();
        try {
            for (java.io.File f : files) ins.add(new java.io.FileInputStream(f));
            load(ins);
        } catch (IOException | RuntimeException e) {
            for (java.io.File f : files) f.delete();
        } finally {
            for (InputStream in : ins) {
                try {
                    in.close();
                } catch (IOException ignored) {
                }
            }
        }
    }

    private static boolean download(String url, java.io.File file) {
        java.io.File part = new java.io.File(file.getPath() + ".part");
        try {
            java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
            c.setConnectTimeout(15000);
            c.setReadTimeout(30000);
            c.setRequestProperty("User-Agent", Http.USER_AGENT);
            if (c.getResponseCode() != 200) return false;
            try (InputStream in = c.getInputStream(); java.io.OutputStream out = new java.io.FileOutputStream(part)) {
                byte[] buf = new byte[65536];
                for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
            }
            try (BufferedReader r = new BufferedReader(new InputStreamReader(
                    new GZIPInputStream(new java.io.FileInputStream(part)), StandardCharsets.UTF_8))) {
                while (r.readLine() != null) {
                }
            }
            return part.renameTo(file);
        } catch (IOException | RuntimeException e) {
            return false;
        } finally {
            part.delete();
        }
    }

    public static boolean loaded() {
        return index != null;
    }

    static String fold(String s) {
        String lower = s.toLowerCase(Locale.ROOT).replace('ı', 'i');
        return Normalizer.normalize(lower, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
    }

    private static final String[] SUFFIXES = {
        "lar", "ler", "da", "de", "ta", "te", "dan", "den", "tan", "ten", "nin", "nun", "in", "un", "yi", "yu",
        "ya", "ye", "si", "su", "ci", "cu", "lik", "luk", "li", "lu", "ki", "mi", "mu", "s", "es", "ing", "ed", "er"
    };

    private static boolean suffix(String rest) {
        if (rest.isEmpty()) return true;
        if (rest.length() == 1) return "iuae".indexOf(rest.charAt(0)) >= 0;
        for (String x : SUFFIXES) if (rest.startsWith(x)) return true;
        return false;
    }

    private static int visible(Index ix, int id, List<String> terms) {
        String hay = " " + fold(ix.titles[id] + " " + ix.descs[id] + " " + ix.hosts[id]).replaceAll("[^\\p{L}\\p{N}]+", " ") + " ";
        int n = 0;
        for (String t : terms) if (t.length() <= 3 ? hay.contains(" " + t + " ") : hay.contains(t)) n++;
        return n;
    }

    private static boolean named(String term, String title, String host) {
        for (String w : fold(title + " " + host).split("[^\\p{L}\\p{N}]+")) if (w.equals(term)) return true;
        return false;
    }

    @Override
    public boolean paged() {
        return true;
    }

    @Override
    public List<Hit> search(Query q, Http http) {
        List<Hit> out = list();
        Index ix = index;
        if (ix == null) return out;
        List<String> terms = new ArrayList<>();
        for (String w : fold(q.text).split("[^\\p{L}\\p{N}]+")) if (w.length() >= 2 && !terms.contains(w)) terms.add(w);
        if (terms.isEmpty() || terms.size() > 6) return out;
        Map<Integer, double[]> acc = new HashMap<>();
        for (int ti = 0; ti < terms.size(); ti++) {
            String t = terms.get(ti);
            Map<Integer, Double> best = new HashMap<>();
            Map<String, int[]> words = t.length() >= 4 ? ix.postings.subMap(t, true, t + Character.MAX_VALUE, false)
                    : java.util.Collections.singletonMap(t, ix.postings.get(t));
            int expanded = 0;
            for (Map.Entry<String, int[]> w : words.entrySet()) {
                if (w.getValue() == null || !suffix(w.getKey().substring(t.length())) || ++expanded > 40) continue;
                double exact = w.getKey().equals(t) ? 1.0 : 0.8;
                for (int v : w.getValue()) best.merge(v >>> 6, exact * (1.0 - (v & 63) / 64.0), Math::max);
            }
            for (Map.Entry<Integer, Double> b : best.entrySet()) {
                double[] a = acc.computeIfAbsent(b.getKey(), k -> new double[]{0, 0, 1, 0});
                a[0] += 1;
                if (t.length() <= 3) a[3] = 1;
                a[1] += b.getValue();
                a[2] = Math.min(a[2], b.getValue());
            }
        }
        int need = terms.size() <= 2 ? terms.size() : terms.size() - 1;
        List<int[]> ranked = new ArrayList<>();
        List<Double> scores = new ArrayList<>();
        int seenNeed = terms.size() <= 2 ? terms.size() : (terms.size() + 1) / 2;
        for (Map.Entry<Integer, double[]> e : acc.entrySet()) {
            if (e.getValue()[0] < need) continue;
            if (terms.size() >= 2 && visible(ix, e.getKey(), terms) < seenNeed) continue;
            ranked.add(new int[]{e.getKey()});
            scores.add(e.getValue()[1] + e.getValue()[0]);
        }
        if (ranked.size() < PER_PAGE && terms.size() >= 3) {
            for (Map.Entry<Integer, double[]> e : acc.entrySet()) {
                double[] a = e.getValue();
                if (a[0] != need - 1 || a[2] < STRONG || a[3] > 0) continue;
                if (visible(ix, e.getKey(), terms) < need - 1) continue;
                ranked.add(new int[]{e.getKey()});
                scores.add(a[1] + a[0] - terms.size() - 1);
            }
        }
        Integer[] order = new Integer[ranked.size()];
        for (int i = 0; i < order.length; i++) order[i] = i;
        java.util.Arrays.sort(order, (a, b) -> Double.compare(scores.get(b), scores.get(a)));
        int from = q.offset(PER_PAGE);
        for (int i = from; i < order.length && i < from + PER_PAGE; i++) {
            int id = ranked.get(order[i])[0];
            String title = ix.titles[id].isEmpty() ? ix.hosts[id] : ix.titles[id];
            if (terms.size() == 1 && terms.get(0).length() <= 3 && !named(terms.get(0), title, ix.hosts[id])) continue;
            add(out, "https://" + ix.hosts[id] + "/", title, ix.descs[id], null);
        }
        return out;
    }
}
