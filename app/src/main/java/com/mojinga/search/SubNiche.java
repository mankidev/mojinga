package com.mojinga.search;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class SubNiche {
    private static final int MAX = 6;
    private static final Set<String> SHELL = Set.of("nav", "navbar", "menu", "header", "footer", "breadcrumb", "breadcrumbs",
            "pagination", "pager", "site-header", "site-footer", "main-menu", "top-menu");
    private static final java.util.regex.Pattern JSON_TAG = java.util.regex.Pattern.compile(
            "\\{[^{}]{0,700}?\"url\":\"https?:[^\"]*?(tags|categories|niches)\\\\?/[^{}]{0,700}?\\}");
    private static final java.util.regex.Pattern JSON_NAME = java.util.regex.Pattern.compile("\"(nameEn|name|title)\":\"([^\"]{3,40})\"");
    private static final java.util.regex.Pattern JSON_URL = java.util.regex.Pattern.compile("\"url\":\"(https?:[^\"]+)\"");
    private static final java.util.regex.Pattern MIXED = java.util.regex.Pattern.compile("\\p{L}\\d|\\d{2,}\\p{L}");
    private static final java.util.regex.Pattern TAG_BOX = java.util.regex.Pattern.compile("(?i)tag|categor|genre|keyword");

    private SubNiche() {
    }

    public static List<String> tags(org.jsoup.nodes.Document doc, String url, String query, Collection<String> common) {
        List<String> terms = Ranker.terms(Outlinks.plain(query));
        Set<String> skip = new HashSet<>();
        if (common != null) for (String c : common) skip.add(Ranker.fold(c).trim());
        String home = Job.bare(Sites.host(url));
        List<String[]> found = new ArrayList<>();
        for (org.jsoup.nodes.Element a : doc.select("a[href]")) {
            String href = a.attr("href");
            if (!Job.TAG_HREF.matcher(href).find() || inShell(a)) continue;
            found.add(new String[] {a.absUrl("href"), a.text()});
        }
        for (org.jsoup.nodes.Element sc : doc.select("script")) {
            String data = sc.data();
            if (data.length() < 40) continue;
            java.util.regex.Matcher m = JSON_TAG.matcher(data);
            while (m.find() && found.size() < 400) {
                java.util.regex.Matcher n = JSON_NAME.matcher(m.group());
                java.util.regex.Matcher u = JSON_URL.matcher(m.group());
                if (n.find() && u.find()) found.add(new String[] {u.group(1).replace("\\/", "/"), unescape(n.group(2))});
            }
        }
        Map<String, String> out = new LinkedHashMap<>();
        for (String[] link : found) {
            String abs = link[0];
            if (!Job.TAG_HREF.matcher(abs).find()) continue;
            String target = Job.bare(Sites.host(abs));
            if (target.isEmpty() || !target.equals(home) && !target.endsWith("." + home) && !home.endsWith("." + target)) continue;
            String t = link[1].replace('_', ' ').replace('-', ' ').toLowerCase(java.util.Locale.ROOT).replaceAll("\\(.*?\\)", " ")
                    .replaceAll("^[#?]+", "").replaceAll("\\s+\\d[\\d.,kKmM]*$", "").replaceAll("\\s+", " ").trim();
            if (t.length() < 3 || t.length() > 32 || !t.matches("[\\p{L}\\p{N}][\\p{L}\\p{N} '&.-]*[\\p{L}\\p{N}]")) continue;
            if (!t.matches(".*\\p{L}.*") || t.split(" ").length > 4) continue;
            String f = Ranker.fold(t);
            if (Job.tagUi(f) || Job.TAG_SORT.contains(f) || Job.plainWord(f) || LexData.GENERIC.has(f)) continue;
            if (Job.TAG_UI_START.matcher(f).find() || Job.noTag(f) || skip.contains(f)) continue;
            List<String> words = Ranker.terms(f);
            if (words.isEmpty() || LexData.NO_SUB.find(f) || MIXED.matcher(f).find()) continue;
            boolean fresh = false;
            for (String w : words) {
                if (!terms.contains(w) && !LexData.GENERIC.has(w) && !Job.plainWord(w) && !Ranker.adultQueryWord(w)) fresh = true;
            }
            if (!fresh) continue;
            if (home != null && Ranker.fold(home).contains(f.replace(" ", ""))) continue;
            out.putIfAbsent(f, t);
            if (out.size() >= MAX) break;
        }
        return new ArrayList<>(out.values());
    }

    public static String query(String query, String tag) {
        String base = Outlinks.plain(query).trim();
        List<String> have = Ranker.terms(base);
        StringBuilder b = new StringBuilder(base);
        for (String w : tag.split("\\s+")) {
            if (w.isEmpty() || have.contains(Ranker.fold(w))) continue;
            b.append(' ').append(w);
        }
        return b.toString().trim();
    }

    private static String unescape(String s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 5 < s.length() && s.charAt(i + 1) == 'u') {
                try {
                    b.append((char) Integer.parseInt(s.substring(i + 2, i + 6), 16));
                    i += 5;
                    continue;
                } catch (NumberFormatException e) {
                    b.append(c);
                    continue;
                }
            }
            if (c != '\\') b.append(c);
        }
        return b.toString();
    }

    private static boolean inShell(org.jsoup.nodes.Element a) {
        for (org.jsoup.nodes.Element p = a.parent(); p != null && p != a.ownerDocument().body(); p = p.parent()) {
            if (TAG_BOX.matcher(p.className() + " " + p.id()).find()) return false;
        }
        org.jsoup.nodes.Element e = a.parent();
        for (int i = 0; i < 6 && e != null; i++, e = e.parent()) {
            String tag = e.tagName();
            if (tag.equals("nav") || tag.equals("header") || tag.equals("footer")) return true;
            if (SHELL.contains(e.id().toLowerCase(java.util.Locale.ROOT))) return true;
            for (String c : e.classNames()) if (SHELL.contains(c.toLowerCase(java.util.Locale.ROOT))) return true;
        }
        return false;
    }
}
