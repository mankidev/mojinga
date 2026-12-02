package com.mojinga.engine;

import com.grack.nanojson.JsonArray;
import com.grack.nanojson.JsonObject;
import com.grack.nanojson.JsonParser;
import com.grack.nanojson.JsonParserException;
import com.mojinga.search.Hit;
import com.mojinga.search.Http;
import com.mojinga.search.Query;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;

import java.io.IOException;
import java.util.List;

final class Yep extends Engine {
    Yep() {
        super("yep", "Yep", 0.9, true);
    }

    @Override
    public String verifyUrl(Query q) {
        return "https://yep.com/web?q=" + q.encoded() + "&no_correct=true";
    }

    @Override
    public String home(boolean turkish) {
        return "https://yep.com/";
    }

    @Override
    public String ready() {
        return "article.result h2 a[href], main.results [class*=empty], main.results [class*=no-result], pre, #cf-error-details, #challenge-error-text";
    }

    @Override
    public List<Hit> search(Query q, Http http) throws IOException {
        String body = http.page(verifyUrl(q), ready());
        String text = body.trim();
        if (!text.startsWith("[") && !text.startsWith("{")) {
            Document doc = Jsoup.parse(body);
            String title = doc.title().toLowerCase();
            if (doc.selectFirst("#cf-error-details, .cf-error-details, #challenge-form, .cf-turnstile, #challenge-error-text") != null
                    || title.contains("just a moment") || title.contains("attention required")) {
                throw new Http.Blocked(202, "Yep asked for a check");
            }
            if (doc.selectFirst("pre") == null) return fromPage(doc);
            text = doc.body() == null ? "" : doc.body().text().trim();
        }
        Object root;
        try {
            root = JsonParser.any().from(text);
        } catch (JsonParserException e) {
            throw new IOException("Yep returned no data");
        }
        JsonArray results = find(root);
        List<Hit> out = list();
        if (results == null) return out;
        for (Object o : results) {
            if (!(o instanceof JsonObject)) continue;
            JsonObject r = (JsonObject) o;
            String type = r.getString("type", "Organic");
            if (!"Organic".equalsIgnoreCase(type)) continue;
            String snippet = r.getString("snippet", "");
            add(out, r.getString("url"), Jsoup.parse(r.getString("title", "")).text(),
                    snippet.isEmpty() ? "" : Jsoup.parse(snippet).text(), null);
        }
        return out;
    }

    private List<Hit> fromPage(Document doc) {
        List<Hit> out = list();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (org.jsoup.nodes.Element r : doc.select("article.result")) {
            org.jsoup.nodes.Element a = r.selectFirst("h2 a[href]");
            if (a == null) continue;
            String href = a.attr("href");
            if (!seen.add(href)) continue;
            org.jsoup.nodes.Element p = r.selectFirst("p");
            add(out, href, a.text(), p == null ? "" : p.text(), null);
        }
        return out;
    }

    private static JsonArray find(Object node) {
        if (node instanceof JsonObject) {
            Object r = ((JsonObject) node).get("results");
            if (r instanceof JsonArray) return (JsonArray) r;
            for (Object v : ((JsonObject) node).values()) {
                JsonArray f = find(v);
                if (f != null) return f;
            }
        } else if (node instanceof JsonArray) {
            for (Object v : (JsonArray) node) {
                JsonArray f = find(v);
                if (f != null) return f;
            }
        }
        return null;
    }
}
