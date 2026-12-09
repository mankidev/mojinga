package com.mojinga.block;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

public final class Filters {
    public static final int SCRIPT = 1, IMAGE = 2, STYLESHEET = 4, XHR = 8, FRAME = 16, MEDIA = 32, FONT = 64, OTHER = 128, PING = 256;
    public static final int DOCUMENT = 512, POPUP = 1024;
    public static final int ANY = 511, WEBSOCKET = 2048;
    public static final int UNKNOWN = SCRIPT | XHR | OTHER | PING | FONT | MEDIA;
    public static final int NONE = 0, BLOCK = 1, ALLOW = 2;

    private static final Set<String> COMMON = new HashSet<>(java.util.Arrays.asList(
            "com", "net", "org", "www", "http", "https", "js", "html", "php", "jpg", "png", "gif", "css", "io", "co", "static", "cdn", "min"));

    private static final class Rule {
        boolean ads;
        int action;
        int party;
        int mask;
        boolean ghide;
        String[] dom, ndom, to, nto;
        String body;
        boolean hostAnchor, startAnchor, endAnchor;
        String[] parts;
        Pattern regex;
        String src;
        String lit;
        boolean matchCase;
    }

    private final Set<String> adHosts = new HashSet<>(100000);
    private final Set<String> trackerHosts = new HashSet<>(100000);
    private final Map<String, List<Rule>> byHost = new HashMap<>();
    private final Map<String, List<Rule>> byToken = new HashMap<>();
    private final List<Rule> loose = new ArrayList<>();
    private final Map<Integer, List<Rule>> grams = new HashMap<>();
    private final Map<String, List<Rule>> byPage = new HashMap<>();
    private final long[] tokenBits = new long[1 << 14];
    private final long[] gramBits = new long[1 << 12];
    private final Map<String, List<Rule>> byTo = new HashMap<>();

    private final Map<String, String> genericSimple = new HashMap<>();
    private final Map<String, String[]> genericExcluded = new HashMap<>();
    private final List<String> genericComplex = new ArrayList<>();
    private final Map<String, List<String>> specific = new HashMap<>();
    private final Map<String, Set<String>> specificOff = new HashMap<>();
    private final Set<String> globalOff = new HashSet<>();

    private final Map<String, List<String>> scriptlets = new HashMap<>();
    private final Map<String, Set<String>> scriptletsOff = new HashMap<>();

    public int networkRules, cosmeticRules, scriptletRules;
    public static List<String> trace;

    public void loadNetwork(InputStream in) throws IOException {
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8), 1 << 16)) {
            String line;
            while ((line = r.readLine()) != null) {
                String[] f = split(line, 4);
                if (f == null) continue;
                addNetwork(f[0], f[1], f[2], f[3]);
                networkRules++;
            }
        }
    }

    public void loadCosmetic(InputStream in) throws IOException {
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8), 1 << 16)) {
            String line;
            while ((line = r.readLine()) != null) {
                String[] f = split(line, 4);
                if (f == null || f[3].isEmpty()) continue;
                addCosmetic(f[0], f[1], f[2], f[3]);
                cosmeticRules++;
            }
        }
    }

    public void loadScriptlets(InputStream in) throws IOException {
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8), 1 << 16)) {
            String line;
            while ((line = r.readLine()) != null) {
                String[] f = split(line, 4);
                if (f == null || f[1].isEmpty()) continue;
                boolean off = f[0].equals("x");
                for (String d : f[1].split(",")) {
                    if (off) scriptletsOff.computeIfAbsent(d, k -> new HashSet<>()).add(f[3]);
                    else scriptlets.computeIfAbsent(d, k -> new ArrayList<>(2)).add(f[3]);
                }
                scriptletRules++;
            }
        }
    }

    private static String[] split(String line, int n) {
        String[] out = new String[n];
        int start = 0;
        for (int i = 0; i < n - 1; i++) {
            int tab = line.indexOf('\t', start);
            if (tab < 0) return null;
            out[i] = line.substring(start, tab);
            start = tab + 1;
        }
        out[n - 1] = line.substring(start);
        return out;
    }

    private void addNetwork(String cat, String action, String pattern, String opts) {
        boolean ads = cat.equals("a");
        if (opts.isEmpty() && action.equals("b") && isHostRule(pattern)) {
            (ads ? adHosts : trackerHosts).add(pattern.substring(2, pattern.length() - 1));
            return;
        }
        Rule r = new Rule();
        r.src = action + " " + pattern + (opts.isEmpty() ? "" : "$" + opts);
        r.ads = ads;
        r.action = action.equals("e") ? 1 : action.equals("i") ? 2 : 0;
        int types = 0;
        boolean pop = false, doc = false, all = false, re = false;
        if (!opts.isEmpty()) {
            for (String o : opts.split(";")) {
                int eq = o.indexOf('=');
                String k = o.substring(0, eq), v = o.substring(eq + 1);
                switch (k) {
                    case "p": r.party = v.equals("1") ? 1 : 3; break;
                    case "ty": for (String t : v.split("\\|")) types |= type(t); break;
                    case "d": r.dom = v.split("\\|"); break;
                    case "nd": r.ndom = v.split("\\|"); break;
                    case "t": r.to = v.split("\\|"); break;
                    case "nt": r.nto = v.split("\\|"); break;
                    case "pop": pop = true; break;
                    case "doc": doc = true; break;
                    case "all": all = true; break;
                    case "gh": r.ghide = true; break;
                    case "re": re = true; break;
                    case "mc": r.matchCase = true; break;
                    default: break;
                }
            }
        }
        if (all) r.mask = ANY | DOCUMENT | POPUP;
        else if (types == 0 && !pop && !doc) r.mask = r.ghide ? 0 : ANY;
        else r.mask = types | (pop ? POPUP : 0) | (doc ? DOCUMENT : 0);
        if (re) {
            try {
                r.regex = Pattern.compile(pattern.substring(1, pattern.length() - 1), r.matchCase ? 0 : Pattern.CASE_INSENSITIVE);
            } catch (RuntimeException e) {
                return;
            }
            addLoose(r, regexLiteral(pattern.substring(1, pattern.length() - 1)));
            return;
        }
        String body = pattern;
        if (body.startsWith("||")) {
            r.hostAnchor = true;
            body = body.substring(2);
        } else if (body.startsWith("|")) {
            r.startAnchor = true;
            body = body.substring(1);
        }
        if (body.endsWith("|")) {
            r.endAnchor = true;
            body = body.substring(0, body.length() - 1);
        }
        while (body.startsWith("*") && !r.hostAnchor) {
            body = body.substring(1);
            r.startAnchor = false;
        }
        while (body.endsWith("*")) {
            body = body.substring(0, body.length() - 1);
            r.endAnchor = false;
        }
        r.body = body;
        r.parts = body.split("\\*", -1);
        if (r.hostAnchor) {
            int end = 0;
            while (end < body.length() && isHostChar(body.charAt(end))) end++;
            boolean bounded = end == body.length() || body.charAt(end) == '^' || body.charAt(end) == '/' || body.charAt(end) == ':';
            if (end > 0 && bounded && body.indexOf('.') > 0 && body.indexOf('.') < end) {
                String host = body.substring(0, end);
                byHost.computeIfAbsent(host, k -> new ArrayList<>(1)).add(r);
                return;
            }
        }
        String token = token(body, r.hostAnchor || r.startAnchor, r.endAnchor);
        if (token == null) addLoose(r, globLiteral(r.parts));
        else {
            int th = token.hashCode();
            tokenBits[(th >>> 6) & (tokenBits.length - 1)] |= 1L << (th & 63);
            byToken.computeIfAbsent(token, k -> new ArrayList<>(1)).add(r);
        }
    }

    private void addLoose(Rule r, String lit) {
        if (lit == null || lit.length() < 3) {
            if (r.dom != null) for (String d : r.dom) byPage.computeIfAbsent(d, k -> new ArrayList<>(1)).add(r);
            else if (r.to != null) for (String d : r.to) byTo.computeIfAbsent(d, k -> new ArrayList<>(1)).add(r);
            else loose.add(r);
            return;
        }
        r.lit = lit.toLowerCase(java.util.Locale.ROOT);
        int g = gram(r.lit, bestGram(r.lit));
        gramBits[(g >>> 6) & (gramBits.length - 1)] |= 1L << (g & 63);
        grams.computeIfAbsent(g, k -> new ArrayList<>(1)).add(r);
    }

    private static final Set<String> COMMON_GRAMS = new HashSet<>(java.util.Arrays.asList(
            "htt", "ttp", "tps", "www", "com", "net", "org", "cdn", "api", "js?", "ww."));

    private static int bestGram(String lit) {
        int best = 0, bestScore = -1;
        for (int i = 0; i + 3 <= lit.length(); i++) {
            String w = lit.substring(i, i + 3);
            int score = 0;
            for (int k = 0; k < 3; k++) if (Character.isLetter(w.charAt(k))) score += 2;
                else if (Character.isDigit(w.charAt(k))) score += 1;
            if (COMMON_GRAMS.contains(w)) score -= 6;
            if (score >= bestScore) {
                bestScore = score;
                best = i;
            }
        }
        return best;
    }

    private static int gram(String s, int i) {
        return (s.charAt(i) & 0xffff) * 31 * 31 + (s.charAt(i + 1) & 0xffff) * 31 + (s.charAt(i + 2) & 0xffff);
    }

    private static String globLiteral(String[] parts) {
        String best = null;
        for (String p : parts) {
            for (String f : p.split("\\^")) {
                if (best == null || f.length() > best.length()) best = f;
            }
        }
        return best;
    }

    static String regexLiteral(String src) {
        String best = "";
        StringBuilder cur = new StringBuilder();
        int depth = 0;
        int i = 0, n = src.length();
        while (i < n) {
            char c = src.charAt(i);
            char lit = 0;
            int next = i + 1;
            if (c == '\\') {
                if (i + 1 >= n) break;
                char e = src.charAt(i + 1);
                next = i + 2;
                if (!Character.isLetterOrDigit(e)) lit = e;
            } else if (c == '[') {
                int j = i + 1;
                while (j < n && src.charAt(j) != ']') j += src.charAt(j) == '\\' ? 2 : 1;
                next = j + 1;
            } else if (c == '{') {
                int j = src.indexOf('}', i);
                next = j < 0 ? n : j + 1;
            } else if (c == '(') {
                depth++;
            } else if (c == ')') {
                depth--;
            } else if (c == '|') {
                if (depth == 0) return null;
            } else if ("^$.*+?".indexOf(c) < 0) {
                lit = Character.toLowerCase(c);
            }
            char q = next < n ? src.charAt(next) : 0;
            boolean optional = q == '?' || q == '*' || q == '{';
            if (lit != 0 && depth == 0 && !optional) {
                cur.append(lit);
                if (q == '+') best = pick(best, cur);
            } else {
                best = pick(best, cur);
            }
            i = next;
        }
        return pick(best, cur);
    }

    private static String pick(String best, StringBuilder cur) {
        String c = cur.toString();
        cur.setLength(0);
        if (c.length() <= best.length() || "https://www.".contains(c) || "http://www.".contains(c)) return best;
        return c;
    }

    private static boolean isHostRule(String p) {
        if (!p.startsWith("||") || !p.endsWith("^") || p.length() < 5) return false;
        for (int i = 2; i < p.length() - 1; i++) if (!isHostChar(p.charAt(i))) return false;
        return true;
    }

    private static boolean isHostChar(char c) {
        return c >= 'a' && c <= 'z' || c >= '0' && c <= '9' || c == '.' || c == '-';
    }

    private static boolean isTokenChar(char c) {
        return c >= 'a' && c <= 'z' || c >= '0' && c <= '9' || c == '%';
    }

    private static String token(String body, boolean anchoredStart, boolean anchoredEnd) {
        String best = null;
        int i = 0, n = body.length();
        while (i < n) {
            if (!isTokenChar(body.charAt(i))) {
                i++;
                continue;
            }
            int s = i;
            while (i < n && isTokenChar(body.charAt(i))) i++;
            boolean leftOk = s == 0 ? anchoredStart : body.charAt(s - 1) != '*';
            boolean rightOk = i == n ? anchoredEnd : body.charAt(i) != '*';
            String t = body.substring(s, i);
            if (!leftOk || !rightOk || t.length() < 2 || t.indexOf('%') >= 0) continue;
            if (best == null || better(t, best)) best = t;
        }
        return best;
    }

    private static boolean better(String a, String b) {
        boolean ca = COMMON.contains(a), cb = COMMON.contains(b);
        if (ca != cb) return cb;
        return a.length() > b.length();
    }

    private static int type(String t) {
        switch (t) {
            case "script": return SCRIPT;
            case "image": return IMAGE;
            case "stylesheet": return STYLESHEET;
            case "xhr": return XHR;
            case "frame": return FRAME;
            case "media": return MEDIA;
            case "font": return FONT;
            case "ping": return PING;
            case "websocket": return WEBSOCKET;
            default: return OTHER;
        }
    }

    private void addCosmetic(String kind, String doms, String ndoms, String sel) {
        String[] yes = doms.isEmpty() ? new String[0] : doms.split(",");
        String[] no = ndoms.isEmpty() ? null : ndoms.split(",");
        if (kind.equals("x")) {
            if (yes.length == 0) globalOff.add(sel);
            for (String d : yes) specificOff.computeIfAbsent(d, k -> new HashSet<>()).add(sel);
            return;
        }
        if (yes.length == 0) {
            if (no != null) genericExcluded.put(sel, no);
            if (simple(sel)) genericSimple.put(sel, sel);
            else genericComplex.add(sel);
            return;
        }
        for (String d : yes) specific.computeIfAbsent(d, k -> new ArrayList<>(2)).add(sel);
    }

    private static boolean simple(String sel) {
        if (sel.length() < 2 || sel.charAt(0) != '.' && sel.charAt(0) != '#') return false;
        for (int i = 1; i < sel.length(); i++) {
            char c = sel.charAt(i);
            if (!(Character.isLetterOrDigit(c) || c == '-' || c == '_')) return false;
        }
        return true;
    }

    public int match(String url, String host, String pageHost, int type, boolean adsOn, boolean trackersOn) {
        if (url == null || host == null) return NONE;
        String u = url.toLowerCase(java.util.Locale.ROOT);
        String h = host.toLowerCase(java.util.Locale.ROOT);
        String ph = pageHost == null ? null : pageHost.toLowerCase(java.util.Locale.ROOT);
        boolean third = ph == null || !base(h).equals(base(ph));
        int[] state = new int[3];
        if ((type & (DOCUMENT | POPUP)) == 0) {
            String d = h;
            while (true) {
                if (adsOn && adHosts.contains(d) || trackersOn && trackerHosts.contains(d)) {
                    state[0] = 1;
                    if (trace != null) trace.add("host " + d);
                    break;
                }
                int dot = d.indexOf('.');
                if (dot < 0) break;
                d = d.substring(dot + 1);
            }
        }
        String d = h;
        while (true) {
            List<Rule> list = byHost.get(d);
            if (list != null) check(list, url, u, h, ph, third, type, adsOn, trackersOn, state);
            int dot = d.indexOf('.');
            if (dot < 0) break;
            d = d.substring(dot + 1);
        }
        int i = 0, n = u.length();
        while (i < n) {
            if (!isTokenChar(u.charAt(i))) {
                i++;
                continue;
            }
            int s = i;
            int th = 0;
            while (i < n && isTokenChar(u.charAt(i))) th = 31 * th + u.charAt(i++);
            if (i - s < 2 || (tokenBits[(th >>> 6) & (tokenBits.length - 1)] & (1L << (th & 63))) == 0) continue;
            List<Rule> list = byToken.get(u.substring(s, i));
            if (list != null) check(list, url, u, h, ph, third, type, adsOn, trackersOn, state);
        }
        for (int g = 0; g + 3 <= n; g++) {
            int gk = gram(u, g);
            if ((gramBits[(gk >>> 6) & (gramBits.length - 1)] & (1L << (gk & 63))) == 0) continue;
            List<Rule> list = grams.get(gk);
            if (list != null) check(list, url, u, h, ph, third, type, adsOn, trackersOn, state);
        }
        if (ph != null) for (String k : cachedKeys(ph)) {
            List<Rule> list = byPage.get(k);
            if (list != null) check(list, url, u, h, ph, third, type, adsOn, trackersOn, state);
        }
        if (!byTo.isEmpty()) for (String k : cachedKeys(h)) {
            List<Rule> list = byTo.get(k);
            if (list != null) check(list, url, u, h, ph, third, type, adsOn, trackersOn, state);
        }
        check(loose, url, u, h, ph, third, type, adsOn, trackersOn, state);
        if (state[2] == 1) return BLOCK;
        if (state[0] == 1) return state[1] == 1 ? ALLOW : BLOCK;
        return state[1] == 1 ? ALLOW : NONE;
    }

    private void check(List<Rule> list, String orig, String u, String h, String ph, boolean third, int type, boolean adsOn, boolean trackersOn, int[] state) {
        for (Rule r : list) {
            if ((r.mask & type) == 0) continue;
            if (r.lit != null && !u.contains(r.lit)) continue;
            if (r.action == 1) {
                if (state[1] == 1) continue;
            } else {
                if (r.ads ? !adsOn : !trackersOn) continue;
                if (r.action == 0 && state[0] == 1) continue;
                if (r.action == 2 && state[2] == 1) continue;
            }
            if (r.party == 1 && third || r.party == 3 && !third) continue;
            if (r.dom != null && (ph == null || !anyDomain(ph, r.dom))) continue;
            if (r.ndom != null && ph != null && anyDomain(ph, r.ndom)) continue;
            if (r.to != null && !anyDomain(h, r.to)) continue;
            if (r.nto != null && anyDomain(h, r.nto)) continue;
            if (!matches(r, r.matchCase ? orig : u, h)) continue;
            if (r.action == 1) state[1] = 1;
            else if (r.action == 2) state[2] = 1;
            else state[0] = 1;
            if (trace != null) trace.add(r.src);
        }
    }

    public synchronized String explain(String url, String host, String pageHost, int type, boolean adsOn, boolean trackersOn) {
        List<String> t = new ArrayList<>();
        trace = t;
        try {
            match(url, host, pageHost, type, adsOn, trackersOn);
        } finally {
            trace = null;
        }
        return t.isEmpty() ? "" : t.get(t.size() - 1);
    }

    public boolean pageAllowed(String url, String host) {
        return exception(url, host, DOCUMENT, false);
    }

    public boolean genericHidden(String url, String host) {
        return exception(url, host, 0, true);
    }

    private boolean exception(String url, String host, int type, boolean ghide) {
        if (url == null || host == null) return false;
        String u = url.toLowerCase(java.util.Locale.ROOT);
        String h = host.toLowerCase(java.util.Locale.ROOT);
        List<List<Rule>> lists = new ArrayList<>();
        String d = h;
        while (true) {
            List<Rule> list = byHost.get(d);
            if (list != null) lists.add(list);
            int dot = d.indexOf('.');
            if (dot < 0) break;
            d = d.substring(dot + 1);
        }
        int i = 0, n = u.length();
        while (i < n) {
            if (!isTokenChar(u.charAt(i))) {
                i++;
                continue;
            }
            int s = i;
            while (i < n && isTokenChar(u.charAt(i))) i++;
            List<Rule> list = byToken.get(u.substring(s, i));
            if (list != null) lists.add(list);
        }
        for (int g = 0; g + 3 <= n; g++) {
            List<Rule> list = grams.get(gram(u, g));
            if (list != null) lists.add(list);
        }
        for (String k : keys(h)) {
            List<Rule> list = byPage.get(k);
            if (list != null) lists.add(list);
            list = byTo.get(k);
            if (list != null) lists.add(list);
        }
        lists.add(loose);
        for (List<Rule> list : lists) {
            for (Rule r : list) {
                if (r.action != 1) continue;
                if (ghide ? !r.ghide : (r.mask & type) == 0) continue;
                if (r.dom != null && !anyDomain(h, r.dom)) continue;
                if (r.ndom != null && anyDomain(h, r.ndom)) continue;
                if (matches(r, r.matchCase ? url : u, h)) return true;
            }
        }
        return false;
    }

    private static boolean matches(Rule r, String u, String h) {
        if (r.regex != null) return r.regex.matcher(u).find();
        if (r.hostAnchor) {
            int hs = u.indexOf("://");
            if (hs < 0) return false;
            hs += 3;
            int he = hs;
            while (he < u.length() && u.charAt(he) != '/' && u.charAt(he) != '?' && u.charAt(he) != '#') he++;
            for (int p = hs; p < he; p++) {
                if (p == hs || u.charAt(p - 1) == '.') {
                    if (glob(r, u, p, true)) return true;
                }
            }
            return false;
        }
        if (r.startAnchor) return glob(r, u, 0, true);
        return glob(r, u, 0, false);
    }

    private static boolean glob(Rule r, String u, int pos, boolean anchored) {
        String[] parts = r.parts;
        int n = parts.length;
        int p = pos;
        for (int k = 0; k < n; k++) {
            String part = parts[k];
            boolean last = k == n - 1;
            if (part.isEmpty()) {
                if (last && r.endAnchor) return true;
                continue;
            }
            if (last && r.endAnchor) {
                int at = u.length() - part.length();
                if (part.endsWith("^") && at + 1 >= p && partAt(part, u, at + 1, true)) {
                    return !(k == 0 && anchored) || at + 1 == p;
                }
                if (at < p) return false;
                if (k == 0 && anchored && at != p) return false;
                return partAt(part, u, at, true);
            }
            if (k == 0 && anchored) {
                if (!partAt(part, u, p, last)) return false;
                p += part.length();
                continue;
            }
            int found = -1;
            for (int s = p; s <= u.length(); s++) {
                if (partAt(part, u, s, last)) {
                    found = s;
                    break;
                }
            }
            if (found < 0) return false;
            p = found + part.length();
        }
        return true;
    }

    private static boolean partAt(String part, String u, int at, boolean last) {
        int len = u.length();
        for (int i = 0; i < part.length(); i++) {
            char c = part.charAt(i);
            int j = at + i;
            if (c == '^') {
                if (j == len) return last && i == part.length() - 1;
                if (j > len) return false;
                char x = u.charAt(j);
                if (Character.isLetterOrDigit(x) || x == '_' || x == '-' || x == '.' || x == '%') return false;
                continue;
            }
            if (j >= len || u.charAt(j) != c) return false;
        }
        return true;
    }

    static boolean anyDomain(String host, String[] list) {
        for (String d : list) if (domainMatch(host, d)) return true;
        return false;
    }

    static boolean domainMatch(String host, String d) {
        if (d.endsWith(".*")) {
            String e = d.substring(0, d.length() - 2);
            int at = 0;
            while (true) {
                if (host.startsWith(e + ".", at) && (at == 0 || host.charAt(at - 1) == '.')) {
                    String rest = host.substring(at + e.length() + 1);
                    if (!rest.isEmpty() && rest.indexOf('.') == rest.lastIndexOf('.')) return true;
                }
                int dot = host.indexOf('.', at);
                if (dot < 0) return false;
                at = dot + 1;
            }
        }
        return host.equals(d) || host.endsWith(d) && host.length() > d.length() && host.charAt(host.length() - d.length() - 1) == '.';
    }

    public static String base(String host) {
        String h = host.toLowerCase(java.util.Locale.ROOT);
        String[] p = h.split("\\.");
        int n = p.length;
        if (n <= 2) return h;
        boolean second = p[n - 1].length() == 2 && p[n - 2].matches("co|com|net|org|gov|edu|ac|gen|web|bel|biz|info|tv|or|ne|go");
        int keep = second ? 3 : 2;
        StringBuilder sb = new StringBuilder();
        for (int i = n - keep; i < n; i++) {
            if (sb.length() > 0) sb.append('.');
            sb.append(p[i]);
        }
        return sb.toString();
    }

    private final java.util.concurrent.ConcurrentHashMap<String, List<String>> keyCache = new java.util.concurrent.ConcurrentHashMap<>();

    private List<String> cachedKeys(String host) {
        List<String> k = keyCache.get(host);
        if (k == null) {
            if (keyCache.size() > 1024) keyCache.clear();
            k = keys(host);
            keyCache.put(host, k);
        }
        return k;
    }

    private static List<String> keys(String host) {
        List<String> out = new ArrayList<>();
        String h = host.toLowerCase(java.util.Locale.ROOT);
        String d = h;
        while (true) {
            out.add(d);
            int last = d.lastIndexOf('.');
            if (last > 0) out.add(d.substring(0, last) + ".*");
            int dot = d.indexOf('.');
            if (dot < 0) break;
            d = d.substring(dot + 1);
        }
        return out;
    }

    public String css(String host, boolean generic) {
        if (host == null) return "";
        List<String> ks = keys(host);
        Set<String> off = new HashSet<>(globalOff);
        for (String k : ks) {
            Set<String> o = specificOff.get(k);
            if (o != null) off.addAll(o);
        }
        StringBuilder sb = new StringBuilder();
        Set<String> done = new HashSet<>();
        for (String k : ks) {
            List<String> list = specific.get(k);
            if (list == null) continue;
            for (String s : list) if (!off.contains(s) && done.add(s)) rule(sb, s);
        }
        if (generic) {
            String h = host.toLowerCase(java.util.Locale.ROOT);
            for (String s : genericComplex) {
                if (off.contains(s)) continue;
                String[] ex = genericExcluded.get(s);
                if (ex != null && anyDomain(h, ex)) continue;
                if (done.add(s)) rule(sb, s);
            }
        }
        return sb.toString();
    }

    public String generic(String host, String names) {
        if (host == null || names == null || names.isEmpty()) return "";
        String h = host.toLowerCase(java.util.Locale.ROOT);
        Set<String> off = null;
        StringBuilder sb = new StringBuilder();
        for (String n : names.split(" ")) {
            if (n.length() < 2) continue;
            String s = genericSimple.get(n);
            if (s == null) continue;
            if (off == null) {
                off = new HashSet<>(globalOff);
                for (String k : keys(h)) {
                    Set<String> o = specificOff.get(k);
                    if (o != null) off.addAll(o);
                }
            }
            if (off.contains(s)) continue;
            String[] ex = genericExcluded.get(s);
            if (ex != null && anyDomain(h, ex)) continue;
            rule(sb, s);
        }
        return sb.toString();
    }

    private static void rule(StringBuilder sb, String sel) {
        int brace = sel.indexOf('{');
        if (brace > 0 && sel.endsWith("}")) sb.append(sel).append('\n');
        else sb.append(sel).append("{display:none!important}\n");
    }

    public String scriptlets(String host) {
        if (host == null) return "[]";
        List<String> ks = keys(host);
        Set<String> off = new HashSet<>();
        for (String k : ks) {
            Set<String> o = scriptletsOff.get(k);
            if (o != null) off.addAll(o);
        }
        if (off.contains("")) return "[]";
        StringBuilder sb = new StringBuilder("[");
        Set<String> done = new HashSet<>();
        for (String k : ks) {
            List<String> list = scriptlets.get(k);
            if (list == null) continue;
            for (String s : list) {
                if (off.contains(s) || !done.add(s)) continue;
                if (sb.length() > 1) sb.append(',');
                sb.append(s);
            }
        }
        return sb.append(']').toString();
    }

    public static int guessType(String path, String accept, boolean range) {
        String a = accept == null ? "" : accept.toLowerCase(java.util.Locale.ROOT);
        if (a.startsWith("text/html")) return FRAME;
        if (a.startsWith("text/css")) return STYLESHEET;
        if (a.startsWith("image/")) return IMAGE;
        if (range) return MEDIA;
        String p = path == null ? "" : path.toLowerCase(java.util.Locale.ROOT);
        int dot = p.lastIndexOf('.');
        int slash = p.lastIndexOf('/');
        if (dot > slash && dot >= 0) {
            switch (p.substring(dot + 1)) {
                case "js": case "mjs": return SCRIPT;
                case "css": return STYLESHEET;
                case "png": case "jpg": case "jpeg": case "gif": case "webp": case "svg": case "ico": case "avif": case "bmp": return IMAGE;
                case "woff": case "woff2": case "ttf": case "otf": case "eot": return FONT;
                case "mp4": case "webm": case "m3u8": case "ts": case "mp3": case "m4a": case "ogg": case "mpd": case "m4s": return MEDIA;
                default: break;
            }
        }
        return UNKNOWN;
    }

    public List<String> sizes() {
        int big = 0;
        String bigKey = "";
        for (Map.Entry<String, List<Rule>> e : byToken.entrySet()) if (e.getValue().size() > big) {
            big = e.getValue().size();
            bigKey = e.getKey();
        }
        int re = 0;
        for (Rule r : loose) if (r.regex != null) re++;
        return Collections.singletonList("biggest token " + bigKey + "=" + big + " regex=" + re + " grams=" + grams.size() + " " +"hosts=" + (adHosts.size() + trackerHosts.size()) + " byHost=" + byHost.size()
                + " tokens=" + byToken.size() + " loose=" + loose.size() + " generic=" + genericSimple.size() + "+" + genericComplex.size()
                + " specific=" + specific.size() + " scriptletHosts=" + scriptlets.size());
    }
}
