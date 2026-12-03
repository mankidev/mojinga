package com.mojinga.search;

import java.util.LinkedHashMap;
import java.util.Map;

public final class Result {
    public final String key;
    public final String host;
    public String url;
    public String title;
    public String snippet;
    public String date;
    public Sites.Kind kind;
    public final Map<String, Integer> found = new LinkedHashMap<>();
    public double score;
    public String thumb;
    public String media;
    public String duration;
    public String go;
    public double ratio;

    Result(Hit first) {
        key = Sites.key(first.url);
        host = Sites.host(first.url);
        url = first.url;
        title = first.title;
        snippet = first.snippet;
        date = first.date;
        thumb = first.thumb;
        media = first.media;
        duration = first.duration;
        go = first.go;
        ratio = first.ratio;
    }

    void absorb(Hit h) {
        found.putIfAbsent(h.engine, h.position);
        if (go != null && h.go == null && Sites.key(h.url).equals(key)) {
            go = null;
            url = h.url;
        }
        if (url.startsWith("http://") && h.url.startsWith("https://")) url = h.url;
        if (title.isEmpty() || title.length() < 8 && h.title.length() > title.length()) title = h.title;
        if (h.snippet.length() > snippet.length() && snippet.length() < 60) snippet = h.snippet;
        if (date == null) date = h.date;
    }
}
