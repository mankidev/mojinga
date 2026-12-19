package com.mojinga.engine;

import com.mojinga.search.Hit;
import com.mojinga.search.Http;
import com.mojinga.search.Query;

import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;

public abstract class Engine {
    public enum Vertical { WEB, IMAGES, VIDEOS, SIMILAR }

    public static volatile boolean safeOff;

    private static final java.util.Map<String, String> NOTES = new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.Map<String, List<String>> RELATED = java.util.Collections.synchronizedMap(
            new java.util.LinkedHashMap<String, List<String>>(16, 0.75f, false) {
                @Override
                protected boolean removeEldestEntry(java.util.Map.Entry<String, List<String>> eldest) {
                    return size() > 50;
                }
            });

    protected static final String LEAN = "(function(){var d=document.documentElement.cloneNode(true);"
            + "d.querySelectorAll('script,style,svg,noscript,link,template,img').forEach(function(e){e.remove()});"
            + "return d.outerHTML})()";

    public final String id;
    public final String name;
    public final double weight;
    public final boolean ownIndex;

    protected Engine(String id, String name, double weight, boolean ownIndex) {
        this.id = id;
        this.name = name;
        this.weight = weight;
        this.ownIndex = ownIndex;
    }

    public abstract List<Hit> search(Query q, Http http) throws IOException;

    public String verifyUrl(Query q) {
        return null;
    }

    public String ready() {
        return null;
    }

    public String home(boolean turkish) {
        return null;
    }

    public boolean hidden() {
        return false;
    }

    public boolean paged() {
        return false;
    }

    public boolean passive() {
        return false;
    }

    public Vertical vertical() {
        return Vertical.WEB;
    }

    protected final void addMedia(List<Hit> out, String page, String title, String thumb, String media,
            String duration, String date) {
        addMedia(out, page, title, thumb, media, duration, date, 0);
    }

    protected final void addMedia(List<Hit> out, String page, String title, String thumb, String media,
            String duration, String date, double ratio) {
        if (page == null || thumb == null || !thumb.startsWith("https://")) return;
        if (!page.startsWith("http://") && !page.startsWith("https://")) return;
        out.add(new Hit(id, out.size(), page, title, null, date, thumb, media, duration, null, ratio));
    }

    protected static void note(String id, String text) {
        NOTES.put(id, text);
    }

    public static String note(String id) {
        return NOTES.get(id);
    }

    protected static void related(Query q, List<String> searches) {
        if (q.page == 1 && !searches.isEmpty()) RELATED.put(q.text.toLowerCase(java.util.Locale.ROOT), searches);
    }

    public static List<String> related(String text) {
        List<String> got = RELATED.get(text.trim().toLowerCase(java.util.Locale.ROOT));
        return got == null ? new ArrayList<>() : new ArrayList<>(got);
    }

    public static Engine byId(String id) {
        for (Engine e : all()) if (e.id.equals(id)) return e;
        return null;
    }

    protected final List<Hit> list() {
        return new ArrayList<>();
    }

    protected final void add(List<Hit> out, String url, String title, String snippet, String date, String go) {
        int before = out.size();
        add(out, url, title, snippet, date);
        if (out.size() > before && go != null) {
            Hit h = out.remove(out.size() - 1);
            out.add(new Hit(h.engine, h.position, h.url, h.title, h.snippet, h.date, null, null, null, go));
        }
    }

    protected final void add(List<Hit> out, String url, String title, String snippet, String date) {
        if (url == null || title == null) return;
        if (!url.startsWith("http://") && !url.startsWith("https://")) return;
        try {
            if (URI.create(url).getHost() == null) return;
        } catch (IllegalArgumentException e) {
            return;
        }
        out.add(new Hit(id, out.size(), url, title, snippet, date));
    }

    public static List<Engine> all() {
        List<Engine> e = new ArrayList<>();
        e.add(new Direct());
        e.add(new SmallWeb());
        e.add(new Found("links", "Linked pages", 0.8, true));
        e.add(new Found("insite", "Site search", 0.5, false));
        e.add(new Yandex());
        e.add(new Yep());
        e.add(new Mwmbl());
        e.add(new Awesome());
        e.add(new DuckDuckGo());
        e.add(new Bing());
        e.add(new Google());
        e.add(new GoogleImages());
        e.add(new GoogleLens());
        e.add(new BingImages());
        e.add(new Openverse());
        e.add(new GoogleVideos());
        e.add(new BingVideos());
        e.add(new Sepia());
        return e;
    }
}
