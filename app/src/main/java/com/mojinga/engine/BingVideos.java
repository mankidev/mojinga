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

final class BingVideos extends Engine {
    BingVideos() {
        super("bingvid", "Bing", 0.6, false);
    }

    @Override
    public Vertical vertical() {
        return Vertical.VIDEOS;
    }

    @Override
    public boolean paged() {
        return true;
    }

    @Override
    public List<Hit> search(Query q, Http http) throws IOException {
        Map<String, String> h = new HashMap<>();
        h.put("Accept-Language", q.turkish() ? "tr-TR,tr;q=0.9" : "en-US,en;q=0.9");
        String body = http.get("https://www.bing.com/videos/asyncv2?q=" + q.encoded()
                + "&async=content&first=" + q.offset(35) + "&count=35&adlt=" + (safeOff ? "off" : "moderate")
                + (q.turkish() ? "&mkt=tr-TR" : "&setlang=en"), h);
        List<Hit> out = list();
        for (Element d : Jsoup.parse(body).select("[vrhm]")) {
            try {
                JsonObject m = JsonParser.object().from(d.attr("vrhm"));
                String page = m.getString("pgurl", m.getString("murl"));
                String thid = m.getString("thid");
                String thumb = thid == null || thid.isEmpty() ? null
                        : "https://tse1.mm.bing.net/th?id=" + thid.replace("+", "%2B").replace("/", "%2F") + "&w=336&h=188&c=7&rs=1&pid=Api";
                addMedia(out, page, m.getString("vt", ""), thumb, null, m.getString("du"), null);
            } catch (JsonParserException ignored) {
            }
        }
        return out;
    }
}
