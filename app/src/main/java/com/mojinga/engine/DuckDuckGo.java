package com.mojinga.engine;

import com.mojinga.search.Hit;
import com.mojinga.search.Http;
import com.mojinga.search.Query;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.List;

final class DuckDuckGo extends Engine {
    DuckDuckGo() {
        super("ddg", "DuckDuckGo", 0.7, false);
    }

    @Override
    public String verifyUrl(Query q) {
        return "https://html.duckduckgo.com/html/?q=" + q.encoded() + "&kl=" + q.region()
                + (safeOff ? "&kp=-2" : "") + (q.page > 1 ? "&s=" + q.offset(10) + "&dc=" + (q.offset(10) + 1) : "");
    }

    @Override
    public String home(boolean turkish) {
        return "https://html.duckduckgo.com/html/";
    }

    @Override
    public String ready() {
        return ".result, .no-results, form#challenge-form, .anomaly-modal";
    }

    @Override
    public boolean paged() {
        return true;
    }

    @Override
    public List<Hit> search(Query q, Http http) throws IOException {
        String body = http.page(verifyUrl(q), ready());
        Document doc = Jsoup.parse(body);
        List<Hit> out = list();
        if (doc.selectFirst("form#challenge-form, .anomaly-modal") != null) {
            throw new Http.Blocked(202, "DuckDuckGo asked for a challenge");
        }
        for (Element r : doc.select(".result:not(.result--ad)")) {
            Element a = r.selectFirst("a.result__a");
            if (a == null) continue;
            Element s = r.selectFirst(".result__snippet");
            add(out, unwrap(a.attr("href")), a.text(), s == null ? "" : s.text(), null);
        }
        return out;
    }

    private static String unwrap(String href) {
        int i = href.indexOf("uddg=");
        if (i < 0) return href.startsWith("//") ? "https:" + href : href;
        int end = href.indexOf('&', i);
        String enc = href.substring(i + 5, end < 0 ? href.length() : end);
        try {
            return URLDecoder.decode(enc, StandardCharsets.UTF_8.name());
        } catch (java.io.UnsupportedEncodingException e) {
            return null;
        }
    }
}
