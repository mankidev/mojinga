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
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class BingImages extends Engine {
    private static final int PER = 35;
    private static final int BATCHES = 3;
    private static final Pattern MM_THUMB = Pattern.compile("https://tse?\\d\\.mm\\.bing\\.net/th\\?id=([A-Za-z0-9._-]+)&pid=[0-9.]+");
    private static final Pattern EXP_H = Pattern.compile("[?&]exph=(\\d+)");
    private static final Pattern EXP_W = Pattern.compile("[?&]expw=(\\d+)");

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
        String url = "https://www.bing.com/images/async?q=" + q.encoded() + "&first=" + q.offset(PER * BATCHES)
                + "&count=" + PER * BATCHES + "&adlt=" + (safeOff ? "off" : "moderate") + (q.turkish() ? "&mkt=tr-TR" : "&setlang=en");
        String[] bodies = {http.page(url, "a.iusc[m]")};
        List<Hit> out = list();
        for (String body : bodies) {
            if (body == null) continue;
            for (Element a : Jsoup.parse(body).select("a.iusc[m]")) {
                try {
                    JsonObject m = JsonParser.object().from(a.attr("m"));
                    addMedia(out, m.getString("purl"), m.getString("t", ""), thumb(m.getString("turl")), m.getString("murl"),
                            null, null, ratio(a.attr("href")));
                } catch (JsonParserException ignored) {
                }
            }
        }
        return out;
    }

    private static String thumb(String turl) {
        if (turl == null) return null;
        Matcher m = MM_THUMB.matcher(turl);
        return m.matches() ? "https://th.bing.com/th/id/" + m.group(1) + "?pid=1.7" : turl;
    }

    private static double ratio(String href) {
        Matcher h = EXP_H.matcher(href), w = EXP_W.matcher(href);
        if (!h.find() || !w.find()) return 0;
        double hh = Double.parseDouble(h.group(1));
        return hh > 0 ? Double.parseDouble(w.group(1)) / hh : 0;
    }
}
