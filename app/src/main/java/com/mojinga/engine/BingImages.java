package com.mojinga.engine;

import com.grack.nanojson.JsonObject;
import com.grack.nanojson.JsonParser;
import com.grack.nanojson.JsonParserException;
import com.mojinga.search.Hit;
import com.mojinga.search.Http;
import com.mojinga.search.Query;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class BingImages extends Engine {
    private static final int PER = 35;
    private static final int BATCHES = 3;

    BingImages() {
        super("bingimg", "Bing", 0.6, false);
    }

    @Override
    public Vertical vertical() {
        return Vertical.IMAGES;
    }

    @Override
    public boolean paged() {
        return true;
    }

    @Override
    public List<Hit> search(Query q, Http http) throws IOException {
        Map<String, String> h = new HashMap<>();
        h.put("Accept-Language", q.turkish() ? "tr-TR,tr;q=0.9" : "en-US,en;q=0.9");
        String[] bodies = new String[BATCHES];
        IOException[] errors = new IOException[BATCHES];
        Thread[] threads = new Thread[BATCHES];
        for (int i = 0; i < BATCHES; i++) {
            int at = i;
            int first = q.offset(PER * BATCHES) + PER * i;
            threads[i] = new Thread(() -> {
                try {
                    bodies[at] = http.get("https://www.bing.com/images/async?q=" + q.encoded() + "&first=" + first
                            + "&count=" + PER + "&adlt=" + (safeOff ? "off" : "moderate") + (q.turkish() ? "&mkt=tr-TR" : "&setlang=en"), h);
                } catch (IOException e) {
                    errors[at] = e;
                }
            });
            threads[i].setDaemon(true);
            threads[i].start();
        }
        for (Thread t : threads) {
            try {
                t.join(12000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        if (bodies[0] == null && errors[0] != null) throw errors[0];
        List<Hit> out = list();
        for (String body : bodies) {
            if (body == null) continue;
            for (Element a : Jsoup.parse(body).select("a.iusc[m]")) {
                try {
                    JsonObject m = JsonParser.object().from(a.attr("m"));
                    addMedia(out, m.getString("purl"), m.getString("t", ""), m.getString("turl"), m.getString("murl"),
                            null, null);
                } catch (JsonParserException ignored) {
                }
            }
        }
        return out;
    }
}
