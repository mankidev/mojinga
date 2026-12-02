package com.mojinga.engine;

import com.mojinga.search.Hit;
import com.mojinga.search.Http;
import com.mojinga.search.Query;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import java.io.IOException;
import java.util.List;

final class Brave extends Engine {
    Brave() {
        super("brave", "Brave", 0.8, true);
    }

    @Override
    public String verifyUrl(Query q) {
        return "https://search.brave.com/search?q=" + q.encoded() + "&source=web" + (safeOff ? "&safesearch=off" : "")
                + (q.turkish() ? "&country=tr&lang=tr" : "")
                + (q.page > 1 ? "&offset=" + (q.page - 1) : "");
    }

    @Override
    public String home(boolean turkish) {
        return "https://search.brave.com/";
    }

    @Override
    public String ready() {
        return "#results .snippet";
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
        for (Element r : doc.select("#results .snippet[data-type=web]")) {
            Element a = r.selectFirst("a[href^=http]");
            if (a == null) continue;
            Element t = r.selectFirst(".title, .search-snippet-title");
            Element s = r.selectFirst(".snippet-description, .generic-snippet .content");
            String text = s == null ? "" : s.text();
            String date = null;
            int dash = text.indexOf(" - ");
            if (dash > 0 && dash < 16 && text.substring(0, dash).matches(".*\\d{4}.*")) {
                date = text.substring(0, dash);
                text = text.substring(dash + 3);
            }
            add(out, a.attr("href"), t == null ? a.text() : t.text(), text, date);
        }
        return out;
    }
}
