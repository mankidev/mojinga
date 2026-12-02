package com.mojinga.engine;

import com.mojinga.search.Hit;
import com.mojinga.search.Http;
import com.mojinga.search.Query;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import java.io.IOException;
import java.util.List;

final class Mojeek extends Engine {
    Mojeek() {
        super("mojeek", "Mojeek", 0.6, true);
    }

    @Override
    public String verifyUrl(Query q) {
        return "https://www.mojeek.com/search?q=" + q.encoded() + (q.turkish() ? "&lb=tr" : "&lb=en")
                + (q.page > 1 ? "&s=" + (q.offset(10) + 1) : "");
    }

    @Override
    public String home(boolean turkish) {
        return "https://www.mojeek.com/";
    }

    @Override
    public String ready() {
        return "ul.results-standard, .no-results, .noresults";
    }

    @Override
    public boolean paged() {
        return true;
    }

    @Override
    public List<Hit> search(Query q, Http http) throws IOException {
        String body = http.page(verifyUrl(q), ready());
        Document doc = Jsoup.parse(body);
        if (doc.title().toLowerCase().contains("captcha")) {
            throw new Http.Blocked(202, "Mojeek asked for a captcha");
        }
        List<Hit> out = list();
        for (Element r : doc.select("ul.results-standard > li")) {
            Element a = r.selectFirst("h2 a, a.title");
            if (a == null) continue;
            Element s = r.selectFirst("p.s");
            Element d = r.selectFirst(".mdate, .date");
            add(out, a.absUrl("href").isEmpty() ? a.attr("href") : a.absUrl("href"), a.text(),
                    s == null ? "" : s.text(), d == null ? null : d.text());
        }
        return out;
    }
}
