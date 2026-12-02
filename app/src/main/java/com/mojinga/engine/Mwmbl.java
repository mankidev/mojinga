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

final class Mwmbl extends Engine {
    Mwmbl() {
        super("mwmbl", "Mwmbl", 0.5, true);
    }

    @Override
    public List<Hit> search(Query q, Http http) throws IOException {
        String body = http.get("https://api.mwmbl.org/api/v1/search/?s=" + q.encoded(), null);
        List<Hit> out = list();
        try {
            JsonArray arr = JsonParser.array().from(body);
            for (int i = 0; i < arr.size(); i++) {
                JsonObject r = arr.getObject(i);
                add(out, r.getString("url"), join(r.getArray("title")), join(r.getArray("extract")), null);
            }
        } catch (JsonParserException e) {
            throw new IOException("Mwmbl sent bad JSON", e);
        }
        return out;
    }

    private static String join(JsonArray parts) {
        if (parts == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.size(); i++) {
            JsonObject p = parts.getObject(i);
            if (p != null) sb.append(p.getString("value", ""));
        }
        return sb.toString();
    }
}
