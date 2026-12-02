package com.mojinga.engine;

import com.grack.nanojson.JsonArray;
import com.grack.nanojson.JsonObject;
import com.grack.nanojson.JsonParser;
import com.grack.nanojson.JsonParserException;
import com.mojinga.search.Hit;
import com.mojinga.search.Http;
import com.mojinga.search.Query;

import java.io.IOException;
import java.util.List;

final class Sepia extends Engine {
    Sepia() {
        super("sepia", "PeerTube", 0.5, true);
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
        String body = http.get("https://sepiasearch.org/api/v1/search/videos?search="
                + q.encoded().replace("+", "%20") + "&count=20&start=" + q.offset(20) + "&nsfw=" + safeOff
                + (q.turkish() ? "&languageOneOf=tr" : ""), null);
        List<Hit> out = list();
        try {
            JsonArray arr = JsonParser.object().from(body).getArray("data");
            for (int i = 0; i < arr.size(); i++) {
                JsonObject r = arr.getObject(i);
                String date = r.getString("publishedAt");
                addMedia(out, r.getString("url"), r.getString("name", ""), r.getString("thumbnailUrl"), null,
                        clock(r.getInt("duration", 0)), date == null || date.length() < 10 ? null : date.substring(0, 10));
            }
        } catch (JsonParserException | NullPointerException e) {
            throw new IOException("bad PeerTube response");
        }
        return out;
    }

    private static String clock(int s) {
        if (s <= 0) return null;
        int h = s / 3600, m = s / 60 % 60, sec = s % 60;
        return h > 0 ? String.format("%d:%02d:%02d", h, m, sec) : String.format("%d:%02d", m, sec);
    }
}
