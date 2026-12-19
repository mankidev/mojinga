package com.mojinga.engine;

import com.grack.nanojson.JsonArray;
import com.grack.nanojson.JsonObject;
import com.grack.nanojson.JsonParser;
import com.grack.nanojson.JsonParserException;
import com.mojinga.search.Hit;
import com.mojinga.search.Http;
import com.mojinga.search.Query;
import com.mojinga.search.Ranker;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class Awesome extends Engine {
    private static final int README_BYTES = 400_000;
    private static final int MAX_HITS = 15;
    private static final int MIN_STARS = 30;
    private static final Pattern ENTRY = Pattern.compile(
            "^\\s*[-*+]\\s+(?:\\*\\*)?\\[([^\\]]{1,120})\\]\\((https?://[^)\\s]+)\\)(?:\\*\\*)?\\s*(.*)$");
    private static final Pattern ROW = Pattern.compile(
            "^\\s*\\|\\s*(?:\\*\\*)?\\[([^\\]]{1,120})\\]\\((https?://[^)\\s]+)\\)(?:\\*\\*)?\\s*\\|(.*)$");
    private static final Pattern HEADING = Pattern.compile("^#{1,6}\\s+(.+?)\\s*#*\\s*$");
    private static final Pattern MD_LINK = Pattern.compile("!?\\[([^\\]]*)\\]\\([^)]*\\)");
    private static final Pattern SKIP_URL = Pattern.compile(
            "(?i)img\\.shields\\.io|badge|travis-ci|creativecommons\\.org|github\\.com/sindresorhus/awesome|\\.(png|jpe?g|gif|svg)(\\?|$)");

    Awesome() {
        super("awesome", "Awesome lists", 0.6, true);
    }

    @Override
    public List<Hit> search(Query q, Http http) throws IOException {
        List<Hit> out = list();
        if (q.page > 1 || q.turkish() || q.text.matches(".*[:\"].*|(^|.*\\s)-.*")) return out;
        List<String> terms = Ranker.terms(q.text);
        if (terms.isEmpty() || terms.size() > 4) return out;
        JsonObject repo = find(http, terms);
        if (repo == null && terms.size() >= 2) repo = find(http, terms.subList(0, terms.size() >= 3 ? 2 : 1));
        if (repo == null) return out;
        String full = repo.getString("full_name", "");
        String branch = repo.getString("default_branch", "master");
        String readme = readme(http, full, branch);
        if (readme == null) return out;
        String title = repo.getString("name", full);
        add(out, "https://github.com/" + full, title, clean(repo.getString("description", "")), null);
        String about = repo.getString("name", "").replace('-', ' ') + " " + repo.getString("description", "");
        List<String> focus = new ArrayList<>();
        for (String t : terms) if (count(about, List.of(t)) == 0) focus.add(t);
        int[] matched = {0};
        List<String[]> picked = entries(readme, full, focus.isEmpty() ? terms : focus, matched);
        if (!focus.isEmpty() && matched[0] < 3) return list();
        for (String[] e : picked) {
            if (out.size() > MAX_HITS) break;
            add(out, e[0], e[1], e[2], null);
        }
        return out;
    }

    private static JsonObject find(Http http, List<String> terms) throws IOException {
        Map<String, String> json = new HashMap<>();
        json.put("Accept", "application/vnd.github+json");
        String body = http.get("https://api.github.com/search/repositories?q="
                + enc("awesome " + String.join(" ", terms) + " in:name,description,topics") + "&per_page=10", json);
        try {
            JsonArray items = JsonParser.object().from(body).getArray("items");
            if (items == null) return null;
            JsonObject best = null;
            double top = 0;
            for (int i = 0; i < items.size(); i++) {
                JsonObject r = items.getObject(i);
                if (r == null || r.getInt("stargazers_count", 0) < MIN_STARS) continue;
                String name = Ranker.fold(r.getString("name", ""));
                if (!name.startsWith("awesome")) continue;
                StringBuilder about = new StringBuilder(name.replace('-', ' ')).append(' ').append(r.getString("description", ""));
                JsonArray topics = r.getArray("topics");
                if (topics != null) for (int t = 0; t < topics.size(); t++) about.append(' ').append(topics.getString(t, "").replace('-', ' '));
                if (!covers(about.toString(), terms)) continue;
                double score = 3 * count(name.replace('-', ' ') + " " + name.replace("-", ""), terms) + 2 * Math.log10(r.getInt("stargazers_count", 0));
                if (score > top) {
                    top = score;
                    best = r;
                }
            }
            return best;
        } catch (JsonParserException e) {
            throw new IOException("GitHub sent bad JSON", e);
        }
    }

    private static String readme(Http http, String full, String branch) throws IOException {
        for (String name : new String[]{"README.md", "readme.md", "Readme.md"}) {
            try {
                byte[] b = http.prefix("https://raw.githubusercontent.com/" + full + "/" + branch + "/" + name, README_BYTES);
                if (b.length > 0) return new String(b, StandardCharsets.UTF_8);
            } catch (Http.Blocked | Http.Stopped e) {
                throw e;
            } catch (IOException ignored) {
            }
        }
        return null;
    }

    private static List<String[]> entries(String readme, String full, List<String> terms, int[] matched) {
        List<String[]> found = new ArrayList<>();
        List<Integer> scores = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        String section = "";
        String own = "github.com/" + full.toLowerCase(java.util.Locale.ROOT);
        for (String line : readme.split("\n")) {
            Matcher h = HEADING.matcher(line);
            if (h.matches()) {
                section = clean(h.group(1));
                continue;
            }
            Matcher m = ENTRY.matcher(line);
            if (!m.matches()) m = ROW.matcher(line);
            if (!m.matches()) continue;
            String url = m.group(2).replaceFirst("[.,;]+$", "");
            String lower = url.toLowerCase(java.util.Locale.ROOT);
            if (SKIP_URL.matcher(url).find() || lower.contains(own) || !seen.add(lower.replaceFirst("/+$", ""))) continue;
            String name = clean(m.group(1));
            String desc = clean(m.group(3).replaceFirst("^[-–—:]\\s*", "").replaceAll(":[a-z0-9_+-]+:", "").replaceAll("\\s*\\|.*$", ""));
            if (name.isEmpty()) continue;
            String snippet = desc.isEmpty() ? section : desc;
            found.add(new String[]{url, name, snippet});
            int score = count(name + " " + desc + " " + section, terms);
            if (score > 0) matched[0]++;
            scores.add(score);
        }
        Integer[] order = new Integer[found.size()];
        for (int i = 0; i < order.length; i++) order[i] = i;
        java.util.Arrays.sort(order, (a, b) -> Integer.compare(scores.get(b), scores.get(a)));
        List<String[]> out = new ArrayList<>();
        for (Integer i : order) out.add(found.get(i));
        return out;
    }

    private static String clean(String s) {
        String t = MD_LINK.matcher(s).replaceAll("$1");
        return t.replaceAll("[*_`]+", "").replaceAll("\\s+", " ").trim();
    }

    private static boolean covers(String text, List<String> terms) {
        Set<String> words = words(text);
        for (String t : terms) if (!has(words, t)) return false;
        return true;
    }

    private static int count(String text, List<String> terms) {
        Set<String> words = words(text);
        int n = 0;
        for (String t : terms) if (has(words, t)) n++;
        return n;
    }

    private static Set<String> words(String text) {
        Set<String> out = new HashSet<>();
        for (String w : Ranker.fold(text).split("[^\\p{L}\\p{N}]+")) if (!w.isEmpty()) out.add(w);
        return out;
    }

    private static boolean has(Set<String> words, String term) {
        String stem = term.length() > 5 ? term.substring(0, 5) : term;
        for (String w : words) if (w.startsWith(stem) || term.startsWith(w) && w.length() >= 3) return true;
        return false;
    }

    private static String enc(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8");
        } catch (java.io.UnsupportedEncodingException e) {
            return s;
        }
    }
}
