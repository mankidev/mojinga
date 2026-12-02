package com.mojinga.search;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

public final class Query {
    public final String text;
    public final String lang;
    public final int page;

    public Query(String text) {
        this(text, 1);
    }

    public Query(String text, int page) {
        this.text = text.trim();
        this.lang = Lang.detectQuery(this.text);
        this.page = Math.max(1, page);
    }

    public Query page(int n) {
        return new Query(text, n);
    }

    public int offset(int perPage) {
        return (page - 1) * perPage;
    }

    public String encoded() {
        try {
            return URLEncoder.encode(text, StandardCharsets.UTF_8.name());
        } catch (java.io.UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    public boolean turkish() {
        return "tr".equals(lang);
    }

    public String region() {
        return turkish() ? "tr-tr" : "us-en";
    }

    public String lower() {
        return text.toLowerCase(turkish() ? new Locale("tr") : Locale.ROOT);
    }
}
