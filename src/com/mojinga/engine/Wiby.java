package com.mojinga.engine;

import com.grack.nanojson.JsonArray;
import com.grack.nanojson.JsonObject;
import com.grack.nanojson.JsonParser;
import com.grack.nanojson.JsonParserException;
import com.mojinga.search.Hit;
import com.mojinga.search.Http;
import com.mojinga.search.Query;

import org.jsoup.parser.Parser;

import java.io.IOException;
import java.util.List;

final class Wiby extends Engine {
    Wiby() {
        super("wiby", "Wiby", 0.9, true);
    }

    @Override
    public boolean paged() {
        return true;
    }

    @Override
    public List<Hit> search(Query q, Http http) throws IOException {
        String body = http.get("https://wiby.me/json/?q=" + q.encoded() + (q.page > 1 ? "&p=" + q.page : ""), null);
        List<Hit> out = list();
        try {
            JsonArray arr = JsonParser.array().from(body);
            for (int i = 0; i < arr.size(); i++) {
                JsonObject r = arr.getObject(i);
                String snippet = r.getString("Description", "");
                if (snippet.isEmpty()) snippet = r.getString("Snippet", "");
                add(out, r.getString("URL"), Parser.unescapeEntities(r.getString("Title", ""), false),
                        Parser.unescapeEntities(snippet, false), null);
            }
        } catch (JsonParserException e) {
            throw new IOException("Wiby sent bad JSON", e);
        }
        return out;
    }
}
