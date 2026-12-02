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

final class Marginalia extends Engine {
    Marginalia() {
        super("marginalia", "Marginalia", 1.0, true);
    }

    @Override
    public List<Hit> search(Query q, Http http) throws IOException {
        String body = http.get("https://api.marginalia.nu/public/search/"
                + q.encoded().replace("+", "%20") + "?count=20", null);
        List<Hit> out = list();
        try {
            JsonObject root = JsonParser.object().from(body);
            JsonArray arr = root.getArray("results");
            if (arr == null) return out;
            for (int i = 0; i < arr.size(); i++) {
                JsonObject r = arr.getObject(i);
                add(out, r.getString("url"), r.getString("title"), r.getString("description", ""), null);
            }
        } catch (JsonParserException e) {
            throw new IOException("Marginalia sent bad JSON", e);
        }
        return out;
    }
}
