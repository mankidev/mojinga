package com.mojinga.engine;

import com.mojinga.search.Hit;
import com.mojinga.search.Http;
import com.mojinga.search.Query;

import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

class GoogleImages extends Engine {
    private static final Pattern PAIR = Pattern.compile(
            "\\[\"(https://encrypted-tbn\\d\\.gstatic\\.com/images\\?q[^\"]+)\",(\\d+),(\\d+)\\],\\[\"(https?://[^\"]+)\",(\\d+),(\\d+)\\]");
    private static final Pattern PAGE = Pattern.compile(
            "\"2003\":\\[null,\"[^\"]*\",\"(https?://[^\"]+)\",\"((?:[^\"\\\\]|\\\\.)*)\"");
    private static final String EXTRACT = "(function(){var h=document.documentElement.outerHTML,P=/\\[\"https:\\/\\/encrypted-tbn\\d\\.gstatic\\.com\\/images\\?q[^\"]+\",\\d+,\\d+\\],\\[\"https?:\\/\\/[^\"]+\",\\d+,\\d+\\]/g,Q=/\"2003\":\\[null,\"[^\"]*\",\"https?:\\/\\/[^\"]+\",\"(?:[^\"\\\\]|\\\\.)*\"/g,o=[],m,n;while((m=P.exec(h))){Q.lastIndex=P.lastIndex;n=Q.exec(h);if(n&&n.index+n[0].length<=P.lastIndex+4000)o.push(m[0]+' '+n[0]);}return o.length?o.join('\\n'):h})()";
    private static final Pattern UNI = Pattern.compile("\\\\u([0-9a-fA-F]{4})");

    GoogleImages() {
        super("googleimg", "Google", 0.8, false);
    }

    GoogleImages(String id, String name) {
        super(id, name, 0.8, false);
    }

    @Override
    public Vertical vertical() {
        return Vertical.IMAGES;
    }

    @Override
    public String verifyUrl(Query q) {
        return "https://www.google.com/search?q=" + q.encoded() + "&udm=2&hl=" + (q.turkish() ? "tr" : "en") + "&pws=0" + (safeOff ? "&safe=off" : "");
    }

    @Override
    public String ready() {
        return "#rso img[data-src], #rso img, #search img, #islrg img";
    }

    @Override
    public List<Hit> search(Query q, Http http) throws IOException {
        String body = http.page(verifyUrl(q), ready(), EXTRACT);
        if (org.jsoup.Jsoup.parse(body).selectFirst("#captcha-form, form[action*=sorry]") != null) {
            throw new Http.Blocked(202, "Google asked for a captcha");
        }
        List<Hit> out = list();
        Set<String> seen = new HashSet<>();
        Matcher m = PAIR.matcher(body);
        while (m.find()) {
            String thumb = unescape(m.group(1));
            String media = unescape(m.group(4));
            if (seen.contains(media)) continue;
            int end = Math.min(body.length(), m.end() + 4000);
            Matcher p = PAGE.matcher(body).region(m.end(), end);
            if (!p.find()) continue;
            seen.add(media);
            double h = Double.parseDouble(m.group(2)), w = Double.parseDouble(m.group(3));
            addMedia(out, unescape(p.group(1)), unescape(p.group(2)), thumb, media, null, null, h > 0 ? w / h : 0);
        }
        return out;
    }

    private static String unescape(String s) {
        Matcher m = UNI.matcher(s);
        StringBuffer b = new StringBuffer();
        while (m.find()) m.appendReplacement(b, Matcher.quoteReplacement(String.valueOf((char) Integer.parseInt(m.group(1), 16))));
        m.appendTail(b);
        return b.toString().replace("\\/", "/").replace("\\\"", "\"").replace("\\\\", "\\");
    }
}
