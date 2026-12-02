package com.mojinga.engine;

import com.mojinga.search.Hit;
import com.mojinga.search.Http;
import com.mojinga.search.Query;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class GoogleVideos extends Engine {
    private static final Pattern YT = Pattern.compile(
            "(?:youtube\\.com/(?:watch\\?v=|embed/|shorts/)|youtu\\.be/|i\\.ytimg\\.com/vi/)([A-Za-z0-9_-]{11})");
    private static final Pattern DUR = Pattern.compile("^\\d{1,2}:\\d{2}(:\\d{2})?$");
    private static final Pattern SET_IMG = Pattern.compile("var s\\s*=\\s*'(data:image/[^']+)';\\s*var ii\\s*=\\s*\\[([^\\]]+)\\]");

    GoogleVideos() {
        super("googlevid", "Google", 0.8, false);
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
    public String verifyUrl(Query q) {
        return "https://www.google.com/search?q=" + q.encoded() + "&udm=7&hl=" + (q.turkish() ? "tr" : "en") + "&pws=0" + (safeOff ? "&safe=off" : "") + (q.page > 1 ? "&start=" + q.offset(10) : "");
    }

    @Override
    public String ready() {
        return "#search a h3, #rso a h3, #captcha-form, form[action*=sorry]";
    }

    @Override
    public List<Hit> search(Query q, Http http) throws IOException {
        String url = verifyUrl(q);
        String body = http.page(url, ready());
        Document doc = org.jsoup.Jsoup.parse(body, url);
        if (doc.selectFirst("#captcha-form, form[action*=sorry]") != null || doc.location().contains("/sorry/")) {
            throw new Http.Blocked(202, "Google asked for a captcha");
        }
        Map<String, String> inline = new HashMap<>();
        Matcher sm = SET_IMG.matcher(body);
        while (sm.find()) {
            String data = sm.group(1).replace("\\x3d", "=").replace("\\/", "/");
            for (String part : sm.group(2).split(",")) inline.put(part.replaceAll("['\"\\s]", ""), data);
        }
        List<Hit> out = list();
        Set<String> seen = new HashSet<>();
        int rows = 0;
        int covered = 0;
        for (Element h3 : doc.select("#search a h3, #rso a h3")) {
            Element a = h3.closest("a");
            if (a == null) continue;
            String raw = a.absUrl("href");
            if (raw.isEmpty() || !seen.add(raw)) continue;
            rows++;
            Element block = a.closest("div.MjjYud, div.g, div[data-hveid]");
            if (block == null) block = a.parent() == null ? a : a.parent();
            String href = Google.unwrap(raw);
            String page;
            String thumb = null;
            String go = null;
            Matcher y = YT.matcher((href == null ? "" : href) + " " + block.outerHtml());
            if (y.find()) {
                String vid = y.group(1);
                page = "https://www.youtube.com/watch?v=" + vid;
                thumb = "https://i.ytimg.com/vi/" + vid + "/hqdefault.jpg";
            } else if (href != null) {
                page = href;
            } else {
                String shown = Google.shownUrl(a);
                if (shown == null) continue;
                page = shown + "#mjg-" + Integer.toHexString(h3.text().hashCode());
                go = raw;
            }
            if (thumb == null) thumb = cover(block, inline);
            if (thumb == null) continue;
            covered++;
            String dur = null;
            for (Element e : block.select("span, div")) {
                String t = e.ownText().trim();
                if (DUR.matcher(t).matches()) {
                    dur = t;
                    break;
                }
            }
            out.add(new Hit(id, out.size(), page, h3.text(), null, null, thumb, page, dur, go));
        }
        note(id, "rows " + rows + ", with thumbnail " + covered + ", inline thumbnails " + inline.size());
        return out;
    }

    private static String cover(Element block, Map<String, String> inline) {
        for (Element img : block.select("img")) {
            String own = img.id();
            if (!own.isEmpty() && inline.containsKey(own)) return inline.get(own);
            String src = img.attr("src");
            if (src.startsWith("data:image") && src.length() > 400) return src;
            if (src.startsWith("https://")) return src;
            String lazy = img.attr("data-src");
            if (lazy.startsWith("https://")) return lazy;
        }
        return null;
    }
}
