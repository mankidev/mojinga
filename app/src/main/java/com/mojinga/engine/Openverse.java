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

final class Openverse extends Engine {
    Openverse() {
        super("openverse", "Openverse", 0.4, true);
    }

    @Override
    public Vertical vertical() {
        return Vertical.IMAGES;
    }

    @Override
    public boolean paged() {
        return true;
    }

    static String small(String media) {
        if (media == null) return null;
        String url = media.replaceFirst("\\?.*$", "");
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("^https://upload\\.wikimedia\\.org/wikipedia/([a-z]+)/([0-9a-f])/([0-9a-f]{2})/([^/]+)$").matcher(url);
        if (m.find()) {
            String file = m.group(4);
            String suffix = file.toLowerCase().endsWith(".svg") || file.toLowerCase().endsWith(".tif")
                    || file.toLowerCase().endsWith(".tiff") ? ".png" : "";
            return "https://upload.wikimedia.org/wikipedia/" + m.group(1) + "/thumb/" + m.group(2) + "/" + m.group(3)
                    + "/" + file + "/330px-" + file + suffix;
        }
        if (url.matches("^https://live\\.staticflickr\\.com/.+_[a-z]\\.jpg$")) {
            return url.replaceFirst("_[a-z]\\.jpg$", "_n.jpg");
        }
        return null;
    }

    @Override
    public List<Hit> search(Query q, Http http) throws IOException {
        String body = http.get("https://api.openverse.org/v1/images/?q=" + q.encoded().replace("+", "%20")
                + "&page_size=20&page=" + q.page + "&mature=" + safeOff, null);
        List<Hit> out = list();
        try {
            JsonArray arr = JsonParser.object().from(body).getArray("results");
            for (int i = 0; i < arr.size(); i++) {
                JsonObject r = arr.getObject(i);
                String media = r.getString("url");
                String thumb = small(media);
                if (thumb == null) thumb = r.getString("thumbnail");
                if (thumb == null || !thumb.startsWith("https://")) thumb = media;
                addMedia(out, r.getString("foreign_landing_url"), r.getString("title", ""), thumb, media, null, null,
                        r.getInt("height", 0) > 0 ? (double) r.getInt("width", 0) / r.getInt("height", 0) : 0);
            }
        } catch (JsonParserException | NullPointerException e) {
            throw new IOException("bad Openverse response");
        }
        return out;
    }
}
