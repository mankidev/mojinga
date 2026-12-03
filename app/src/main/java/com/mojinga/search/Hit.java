package com.mojinga.search;

public final class Hit {
    public final String engine;
    public final int position;
    public final String url;
    public final String title;
    public final String snippet;
    public final String date;
    public final String thumb;
    public final String media;
    public final String duration;
    public final String go;
    public final double ratio;

    public Hit(String engine, int position, String url, String title, String snippet, String date) {
        this(engine, position, url, title, snippet, date, null, null, null);
    }

    public Hit(String engine, int position, String url, String title, String snippet, String date,
            String thumb, String media, String duration) {
        this(engine, position, url, title, snippet, date, thumb, media, duration, null);
    }

    public Hit(String engine, int position, String url, String title, String snippet, String date,
            String thumb, String media, String duration, String go) {
        this(engine, position, url, title, snippet, date, thumb, media, duration, go, 0);
    }

    public Hit(String engine, int position, String url, String title, String snippet, String date,
            String thumb, String media, String duration, String go, double ratio) {
        this.engine = engine;
        this.position = position;
        this.url = url;
        this.title = title == null ? "" : title.trim();
        this.snippet = snippet == null ? "" : snippet.trim();
        this.date = date;
        this.thumb = thumb;
        this.media = media;
        this.duration = duration;
        this.go = go;
        this.ratio = ratio;
    }

    public Hit at(int position) {
        return new Hit(engine, position, url, title, snippet, date, thumb, media, duration, go, ratio);
    }
}
