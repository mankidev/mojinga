package com.mojinga.search;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class Ops {
    private static final Pattern TOKEN = Pattern.compile("([+-]?)\"([^\"]*)\"?|(\\S+)");

    public final List<String> terms = new ArrayList<>();
    public final List<String> phrases = new ArrayList<>();
    public final List<String> required = new ArrayList<>();
    public final List<String> excluded = new ArrayList<>();
    public final List<String> sites = new ArrayList<>();
    public final List<String> notSites = new ArrayList<>();
    public String url;

    private static final Pattern LINK = Pattern.compile("(?i)https?://([^\\s/?#]+\\.[^\\s/?#]+)([^\\s?#]*)\\S*");

    public static String link(String text) {
        if (text == null) return null;
        String t = text.trim();
        return LINK.matcher(t).matches() ? t : null;
    }

    public static Ops parse(String text) {
        Ops o = new Ops();
        Matcher u = LINK.matcher(text == null ? "" : text.trim());
        if (u.matches()) {
            o.url = text.trim();
            List<String> words = Ranker.terms(u.group(2).replaceAll("\\.[a-z0-9]{1,5}$", ""));
            if (words.isEmpty()) {
                String host = u.group(1).toLowerCase(Locale.ROOT).replaceFirst("^(www|m)\\.", "").replaceFirst(":\\d+$", "");
                int dot = host.lastIndexOf('.');
                words = Ranker.terms(dot > 0 ? host.substring(0, dot) : host);
            }
            for (String w : words) if (!o.terms.contains(w)) o.terms.add(w);
            return o;
        }
        StringBuilder plain = new StringBuilder();
        Matcher m = TOKEN.matcher(text == null ? "" : text);
        while (m.find()) {
            if (m.group(2) != null) {
                String p = flat(m.group(2));
                if (p.isEmpty()) continue;
                if ("-".equals(m.group(1))) {
                    o.excluded.add(p);
                } else {
                    o.phrases.add(p);
                    plain.append(' ').append(m.group(2));
                }
                continue;
            }
            String t = m.group(3);
            String lower = t.toLowerCase(Locale.ROOT);
            if (lower.startsWith("site:") || lower.startsWith("-site:")) {
                boolean not = lower.startsWith("-");
                String host = lower.substring(not ? 6 : 5).replaceFirst("^https?://", "").replaceFirst("/.*$", "")
                        .replaceFirst("^www\\.", "");
                if (!host.isEmpty()) (not ? o.notSites : o.sites).add(host);
                continue;
            }
            if (t.length() > 1 && t.charAt(0) == '-') {
                String x = flat(t.substring(1));
                if (!x.isEmpty()) o.excluded.add(x);
                continue;
            }
            if (t.length() > 1 && t.charAt(0) == '+') {
                String x = flat(t.substring(1));
                if (!x.isEmpty()) o.required.add(x);
                plain.append(' ').append(t.substring(1));
                continue;
            }
            plain.append(' ').append(t);
        }
        for (String t : Ranker.terms(plain.toString())) if (!o.terms.contains(t)) o.terms.add(t);
        return o;
    }

    public boolean any() {
        return !phrases.isEmpty() || !required.isEmpty() || !excluded.isEmpty() || !sites.isEmpty() || !notSites.isEmpty();
    }

    public boolean accepts(String title, String snippet, String url, String host) {
        if (!any()) return true;
        String h = host == null ? "" : host.toLowerCase(Locale.ROOT);
        if (!sites.isEmpty()) {
            boolean ok = false;
            for (String s : sites) if (h.equals(s) || h.endsWith("." + s)) ok = true;
            if (!ok) return false;
        }
        for (String s : notSites) if (h.equals(s) || h.endsWith("." + s)) return false;
        String hay = " " + flat(title + " " + snippet + " " + url) + " ";
        for (String p : phrases) if (!hay.contains(" " + p + " ")) return false;
        for (String p : required) if (!hay.contains(" " + p + " ")) return false;
        for (String p : excluded) if (hay.contains(" " + p + " ")) return false;
        return true;
    }

    static String flat(String s) {
        return Ranker.fold(s).replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
    }
}
