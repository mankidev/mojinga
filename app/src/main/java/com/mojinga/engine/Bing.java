package com.mojinga.engine;

import com.mojinga.search.Hit;
import com.mojinga.search.Http;
import com.mojinga.search.Query;
import com.mojinga.search.Ranker;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class Bing extends Engine {
    Bing() {
        super("bing", "Bing", 0.8, false);
    }

    @Override
    public boolean paged() {
        return false;
    }

    @Override
    public String verifyUrl(Query q) {
        return "https://www.bing.com/search?q=" + q.encoded() + (q.turkish() ? "&mkt=tr-TR" : "&setlang=en")
                + (safeOff ? "&adlt=off" : "") + (q.page > 1 ? "&first=" + (q.offset(10) + 1) : "");
    }

    @Override
    public String home(boolean turkish) {
        return "https://www.bing.com/";
    }

    @Override
    public String ready() {
        return "#b_results li.b_algo, #b_results .b_no";
    }

    @Override
    public List<Hit> search(Query q, Http http) throws IOException {
        String body = http.page(verifyUrl(q), ready(), LEAN);
        Document doc = Jsoup.parse(body);
        List<Hit> out = list();
        List<String> terms = q.text.matches(".*[:\"].*|(^|.*\\s)-.*") ? List.of() : Ranker.terms(q.text);
        for (Element r : doc.select("li.b_algo")) {
            Element a = r.selectFirst("h2 a[href], .b_algoheader a[href]:has(h2), a[href]:has(> h2)");
            if (a == null) continue;
            Element h = a.selectFirst("h2");
            if (h == null) h = r.selectFirst("h2");
            Element s = r.selectFirst(".b_caption p, p.b_lineclamp2, p.b_lineclamp3, p.b_lineclamp4, p[class*=b_lineclamp]");
            String link = unwrap(a.attr("href"));
            String title = h == null ? a.text() : h.text();
            String snippet = s == null ? "" : s.text();
            if (terms.size() >= 2 && !about(title + " " + snippet + " " + link, terms)) continue;
            add(out, link, title, snippet, null);
        }
        return out;
    }

    private static boolean about(String text, List<String> terms) {
        String folded = Ranker.fold(text);
        String squashed = folded.replaceAll("[^\\p{L}\\p{N}]+", "");
        String[] words = folded.split("[^\\p{L}\\p{N}]+");
        for (String t : terms) {
            if (squashed.contains(t)) continue;
            String stem = t.length() > 5 ? t.substring(0, 5) : t;
            boolean hit = false;
            for (String w : words) {
                if (w.startsWith(stem)) {
                    hit = true;
                    break;
                }
            }
            if (!hit) return false;
        }
        return true;
    }

    private static String unwrap(String href) {
        if (!href.contains("bing.com/ck/a")) return href;
        int i = href.indexOf("&u=a1");
        if (i < 0) return null;
        int end = href.indexOf('&', i + 5);
        String enc = href.substring(i + 5, end < 0 ? href.length() : end);
        try {
            return new String(Base64.getUrlDecoder().decode(pad(enc)), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static String pad(String s) {
        int r = s.length() % 4;
        return r == 0 ? s : s + "====".substring(r);
    }
}
